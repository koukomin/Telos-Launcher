using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;

namespace Telos.AndroidVm;

/// <summary>File and loopback guards shared by the VM and offline vault maintenance.</summary>
internal static class VmHostSafety
{
    internal static string NewVncPassword()
    {
        const string alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        while (true)
        {
            string password = string.Concat(Enumerable.Range(0, 8).Select(_ => alphabet[RandomNumberGenerator.GetInt32(alphabet.Length)]));
            byte[] key = RfbDesKey(password);
            try { if (!DES.IsWeakKey(key) && !DES.IsSemiWeakKey(key)) return password; }
            finally { CryptographicOperations.ZeroMemory(key); }
        }
    }

    private static byte[] RfbDesKey(string password)
    {
        if (password.Length != 8 || password.Any(c => c < 33 || c > 126))
            throw new InvalidDataException("A fresh eight-character VNC password is required.");
        return password.Select(c =>
        {
            int value = c, reversed = 0;
            for (int bit = 0; bit < 8; bit++) { reversed = (reversed << 1) | (value & 1); value >>= 1; }
            return (byte)reversed;
        }).ToArray();
    }

    internal static async Task AuthenticateVncAsync(Stream stream, IReadOnlyCollection<byte> securityTypes,
        string password, CancellationToken ct)
    {
        // RFB SecurityType=2 authenticates the client to QEMU. Never select
        // None, even if a different local service offers it. Not encryption
        // or server authentication; keep VNC bound to loopback.
        if (!securityTypes.Contains((byte)2)) throw new IOException("VNC server did not offer password authentication.");
        byte[] key = RfbDesKey(password);
        byte[] challenge = new byte[16];
        try
        {
            await stream.WriteAsync(new byte[] { 2 }, ct);
            await stream.ReadExactlyAsync(challenge, ct);
            using var des = DES.Create();
            des.Key = key;
            byte[] response = des.EncryptEcb(challenge, PaddingMode.None);
            try { await stream.WriteAsync(response, ct); }
            finally { CryptographicOperations.ZeroMemory(response); }
        }
        finally { CryptographicOperations.ZeroMemory(key); CryptographicOperations.ZeroMemory(challenge); }
    }

    internal static string? ReadPublishedAddonDigest(System.Text.Json.JsonElement asset)
    {
        if (!asset.TryGetProperty("digest", out var digest) || digest.ValueKind == System.Text.Json.JsonValueKind.Null)
            return null; // upstream did not publish a digest; never call this verified
        if (digest.ValueKind == System.Text.Json.JsonValueKind.String &&
            digest.GetString() is string value &&
            value.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase) &&
            TelosReleaseVersion.IsSha256(value[7..]))
            return value[7..].ToLowerInvariant();
        throw new InvalidDataException("The addon release publishes an invalid SHA-256 digest.");
    }

    internal static bool ApkInstallConfirmed(int exitCode, string stdout) =>
        exitCode == 0 && stdout.Split('\n', StringSplitOptions.TrimEntries).Contains("Success");

    internal static string CreateSecretFile(string passphrase, string? tempDirectory = null)
    {
        if (string.IsNullOrEmpty(passphrase))
            throw new InvalidOperationException("Enter a vault password before creating or unlocking an encrypted vault.");
        string directory = tempDirectory ?? Path.GetTempPath();
        Directory.CreateDirectory(directory);
        string path = Path.Combine(directory, $"telos-key-{Guid.NewGuid():N}.sec");
        byte[] bytes = Encoding.UTF8.GetBytes(passphrase);
        bool created = false;
        try
        {
            // CreateNew avoids overwriting a pre-existing path. On Unix, set the permissions
            // as part of open(2), BEFORE the password is written, not via a later chmod.
            if (OperatingSystem.IsWindows())
            {
                using var owner = System.Security.Principal.WindowsIdentity.GetCurrent();
                var sid = owner.User
                    ?? throw new InvalidOperationException("Could not identify the Windows vault owner.");
                var security = new System.Security.AccessControl.FileSecurity();
                security.SetAccessRuleProtection(true, false);
                security.SetOwner(sid);
                security.AddAccessRule(new System.Security.AccessControl.FileSystemAccessRule(
                    sid, System.Security.AccessControl.FileSystemRights.FullControl,
                    System.Security.AccessControl.AccessControlType.Allow));
                using var stream = System.IO.FileSystemAclExtensions.Create(new FileInfo(path),
                    FileMode.CreateNew, System.Security.AccessControl.FileSystemRights.FullControl,
                    FileShare.None, 4096, FileOptions.None, security);
                created = true;
                stream.Write(bytes);
                stream.Flush(true);
            }
            else
            {
                using var stream = new FileStream(path, new FileStreamOptions
                {
                    Mode = FileMode.CreateNew, Access = FileAccess.Write, Share = FileShare.None,
                    UnixCreateMode = UnixFileMode.UserRead | UnixFileMode.UserWrite,
                });
                created = true;
                stream.Write(bytes);
                stream.Flush(true);
            }
            return path;
        }
        catch
        {
            // If file creation succeeded but writing failed, remove the private partial.
            if (created) WipeSecretFile(path);
            throw;
        }
        finally { CryptographicOperations.ZeroMemory(bytes); }
    }

    internal static void WipeSecretFile(string? path)
    {
        if (string.IsNullOrEmpty(path) || !File.Exists(path)) return;
        try
        {
            using (var stream = new FileStream(path, FileMode.Open, FileAccess.Write, FileShare.None))
            {
                var zeros = new byte[4096];
                long remaining = stream.Length;
                while (remaining > 0)
                {
                    int count = (int)Math.Min(remaining, zeros.Length);
                    stream.Write(zeros, 0, count);
                    remaining -= count;
                }
                stream.Flush(true);
            }
        }
        catch { /* Best effort; private creation remains the security boundary. */ }
        finally { TryDelete(path); }
    }

    internal static void RequireEncryptionPassword(bool encrypted, string passphrase)
    {
        if (encrypted && string.IsNullOrEmpty(passphrase))
            throw new InvalidOperationException("An encrypted vault requires a password; no unencrypted image was created.");
    }

    internal static string TemporarySibling(string destination, string suffix = "partial") =>
        Path.Combine(Path.GetDirectoryName(Path.GetFullPath(destination))!,
            $".{Path.GetFileName(destination)}-{Guid.NewGuid():N}.{suffix}");

    internal static async Task AtomicCopyAsync(string source, string destination, bool overwrite,
        CancellationToken ct = default, Action<string>? validateCandidate = null)
    {
        if (Path.GetFullPath(source).Equals(Path.GetFullPath(destination),
                OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal))
            throw new IOException("Cannot copy a vault onto itself.");
        Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(destination))!);
        if (!overwrite && File.Exists(destination))
            throw new IOException("A vault already exists. Back it up and move it explicitly before importing another image.");
        string temporary = TemporarySibling(destination);
        try
        {
            await using (var input = new FileStream(source, FileMode.Open, FileAccess.Read, FileShare.Read,
                128 * 1024, FileOptions.Asynchronous | FileOptions.SequentialScan))
            await using (var output = new FileStream(temporary, FileMode.CreateNew, FileAccess.Write, FileShare.None,
                128 * 1024, FileOptions.Asynchronous | FileOptions.SequentialScan))
            {
                await input.CopyToAsync(output, ct);
                ct.ThrowIfCancellationRequested();
                output.Flush(true);
            }
            ct.ThrowIfCancellationRequested();
            validateCandidate?.Invoke(temporary);
            ct.ThrowIfCancellationRequested();
            File.Move(temporary, destination, overwrite);
        }
        finally { TryDelete(temporary); }
    }

    internal static void ReplaceWithBackup(string active, string candidate, string backup)
    {
        // Unlike move(active, backup) followed by move(candidate, active), File.Replace
        // does not expose a gap where the original active image is missing on failure.
        if (Path.GetDirectoryName(Path.GetFullPath(active)) != Path.GetDirectoryName(Path.GetFullPath(candidate)) ||
            Path.GetDirectoryName(Path.GetFullPath(active)) != Path.GetDirectoryName(Path.GetFullPath(backup)))
            throw new IOException("Image replacement must remain on the same filesystem.");
        if (!File.Exists(active) || !File.Exists(candidate))
            throw new IOException("The existing image or verified replacement is missing.");
        File.Replace(candidate, active, backup, ignoreMetadataErrors: true);
    }

    /// <summary>A primary vault may only be changed when no instance is reading or writing it.</summary>
    internal static IDisposable AcquireVaultLease(string dataRoot, string? cloneDisk = null)
    {
        var images = Path.Combine(dataRoot, "images");
        Directory.CreateDirectory(images);
        string baseLock = Path.Combine(dataRoot, ".telos-vault.lock");
        FileStream? first = null;
        FileStream? second = null;
        try
        {
            // A thin clone reads the primary backing disk. Multiple distinct clones may
            // share it read-only; the primary VM and any maintenance need an exclusive lock.
            first = OpenLease(baseLock, shared: cloneDisk != null);
            if (cloneDisk != null)
                second = OpenLease(Path.GetFullPath(cloneDisk) + ".telos.lock", shared: false);
            VmRuntimeReservation.CheckBeforeUse(dataRoot, cloneDisk);
            return new VaultLease(first, second);
        }
        catch (IOException)
        {
            second?.Dispose();
            first?.Dispose();
            throw new IOException("The Android vault or backing image is already in use. Stop the VM or other instances first.");
        }
        catch
        {
            second?.Dispose();
            first?.Dispose();
            throw;
        }
    }

    /// <summary>Acquire the same exclusive lease used by clone creation before checking
    /// for existing thin clones. Keep it until primary mutation finishes.</summary>
    internal static IDisposable AcquirePrimaryMutationLease(string dataRoot)
    {
        var lease = AcquireVaultLease(dataRoot);
        try
        {
            var instances = Path.Combine(dataRoot, "instances");
            if (Directory.Exists(instances) && Directory.EnumerateFiles(instances, "*.qcow2").Any())
                throw new InvalidOperationException(
                    "Thin-clone instances depend on the primary backing disk. Delete clones before creating, compacting, resizing or replacing the primary vault.");
            return lease;
        }
        catch { lease.Dispose(); throw; }
    }

    internal static (int Adb, int Vnc, int Monitor) NormalizeLoopbackPorts(int adb, int vnc, int monitor)
    {
        if (adb is < 1024 or > 65535) adb = 5557;
        if (vnc is < 5900 or > 5999) vnc = 5907;
        if (adb == vnc) adb = 5557; // default ADB is outside VNC range
        if (monitor is < 1024 or > 65535 || monitor == adb || monitor == vnc)
        {
            monitor = 4447;
            if (monitor == adb || monitor == vnc) monitor = 4448;
        }
        ValidateLoopbackPorts(adb, vnc, monitor, checkAvailability: false);
        return (adb, vnc, monitor);
    }

    /// <summary>One bounded RFB write, including lock acquisition. An unsuccessful write
    /// is an error (the caller must close the affected stream), not silently dropped.</summary>
    internal static async Task WriteVncMessageAsync(Stream stream, SemaphoreSlim writer,
        ReadOnlyMemory<byte> data, TimeSpan timeout, CancellationToken ct = default)
    {
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(timeout);
        bool held = false;
        try
        {
            await writer.WaitAsync(deadline.Token).ConfigureAwait(false);
            held = true;
            await stream.WriteAsync(data, deadline.Token).ConfigureAwait(false);
        }
        catch (OperationCanceledException ex) when (!ct.IsCancellationRequested)
        {
            throw new IOException("VNC write timed out; reconnect the display before sending more input.", ex);
        }
        finally { if (held) writer.Release(); }
    }

    private static FileStream OpenLease(string path, bool shared)
    {
        if (!File.Exists(path))
        {
            try { using var created = new FileStream(path, FileMode.CreateNew, FileAccess.Write, FileShare.ReadWrite); }
            catch (IOException) when (File.Exists(path)) { } // Another owner created the lock file.
        }
        return new FileStream(path, FileMode.Open, shared ? FileAccess.Read : FileAccess.ReadWrite,
            shared ? FileShare.Read : FileShare.None);
    }

    private sealed class VaultLease(FileStream first, FileStream? second) : IDisposable
    {
        public void Dispose()
        {
            second?.Dispose();
            first.Dispose();
        }
    }

    /// <summary>Fail safely before QEMU starts or any command selects an occupied guest port.</summary>
    internal static void ValidateLoopbackPorts(int adb, int vnc, int monitor, bool checkAvailability, bool checkAdbAvailability = true)
    {
        if (adb is < 1024 or > 65535 || vnc is < 5900 or > 5999 || monitor is < 1024 or > 65535 ||
            adb == vnc || adb == monitor || vnc == monitor)
            throw new InvalidOperationException("VM ADB, display and monitor ports must be valid and distinct.");
        if (!checkAvailability) return;
        var listeners = new List<TcpListener>();
        try
        {
            // Monitor uses private inherited pipes; no monitor TCP socket is opened.
            foreach (int port in checkAdbAvailability ? new[] { adb, vnc } : new[] { vnc })
            {
                var listener = new TcpListener(IPAddress.Loopback, port);
                listeners.Add(listener);
                listener.Server.ExclusiveAddressUse = true;
                listener.Start();
            }
        }
        catch (SocketException)
        {
            throw new InvalidOperationException("A VM port is already in use. Stop the other VM or select different ports.");
        }
        finally { foreach (var listener in listeners) listener.Stop(); }
    }

    // QEMU's comma-delimited option parser doubles literal commas. Quotes,
    // newlines and a trailing backslash would escape the existing quoted
    // ProcessStartInfo argument, so refuse them instead of changing the path.
    internal static string QemuQuotedPath(string path, bool commaDelimited = true)
    {
        if (string.IsNullOrWhiteSpace(path) || path.Any(c => char.IsControl(c) || c == '"') ||
            path.EndsWith('\\'))
            throw new InvalidDataException("A VM path contains characters unsafe for QEMU arguments.");
        return commaDelimited ? path.Replace(",", ",,") : path;
    }

    internal static bool BackingMatches(string? declaredBacking, string clonePath, string primaryPath)
    {
        if (string.IsNullOrWhiteSpace(declaredBacking) || declaredBacking.Contains("://") ||
            declaredBacking.StartsWith("json:", StringComparison.OrdinalIgnoreCase)) return false;
        try
        {
            string resolved = Path.GetFullPath(declaredBacking, Path.GetDirectoryName(Path.GetFullPath(clonePath))!);
            return resolved.Equals(Path.GetFullPath(primaryPath),
                OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal);
        }
        catch (Exception ex) when (ex is IOException or ArgumentException or NotSupportedException) { return false; }
    }

    internal static bool AcceleratorListed(string output, string candidate)
    {
        // Candidates may carry QEMU options ("whpx,kernel-irqchip=off") while
        // `-accel help` lists only the bare accelerator name ("whpx").
        string name = candidate.Split(',', 2)[0].Trim();
        return name.Length > 0 && output.Split('\n').Any(line =>
            line.Trim().TrimEnd('\r').Equals(name, StringComparison.OrdinalIgnoreCase));
    }

    /// <summary>
    /// Quotes one argument for the guest shell. `adb shell a b` rejoins its
    /// arguments with spaces and the guest shell re-parses them, so unquoted
    /// user text containing ';', '$()' or quotes would run as guest commands.
    /// </summary>
    internal static string AdbShellQuote(string value) =>
        "'" + value.Replace("'", "'\\''") + "'";

    /// <summary>Tokens are opaque, case-sensitive values. Reject query smuggling,
    /// substrings and duplicate token parameters before any LAN action.</summary>
    internal static bool QueryTokenMatches(string rawTarget, string key, string expected)
    {
        if (string.IsNullOrEmpty(expected) || !rawTarget.StartsWith('/') || rawTarget.Contains('#')) return false;
        int queryStart = rawTarget.IndexOf('?');
        if (queryStart < 0) return false;
        string? provided = null;
        foreach (var pair in rawTarget[(queryStart + 1)..].Split('&', StringSplitOptions.RemoveEmptyEntries))
        {
            int equals = pair.IndexOf('=');
            string name = equals < 0 ? pair : pair[..equals];
            if (!name.Equals(key, StringComparison.OrdinalIgnoreCase)) continue;
            if (equals <= 0 || !name.Equals(key, StringComparison.Ordinal) || provided != null) return false;
            provided = pair[(equals + 1)..];
        }
        if (provided == null || provided.Length != expected.Length) return false;
        return CryptographicOperations.FixedTimeEquals(Encoding.UTF8.GetBytes(provided), Encoding.UTF8.GetBytes(expected));
    }

    /// <summary>Publish only a complete bounded LAN upload, without overwriting an existing file.</summary>
    internal static async Task ReceiveHandoffFileAsync(Stream body, ReadOnlyMemory<byte> prefix,
        long length, long limit, string destination, CancellationToken ct)
    {
        if (length <= 0 || length > limit || prefix.Length > length)
            throw new InvalidDataException("Invalid handoff upload length.");
        if (!IsSafeSharedName(Path.GetFileName(destination)))
            throw new InvalidDataException("Unsafe handoff filename.");
        string temporary = TemporarySibling(destination);
        try
        {
            await using (var output = new FileStream(temporary, FileMode.CreateNew, FileAccess.Write,
                FileShare.None, 64 * 1024, FileOptions.Asynchronous | FileOptions.SequentialScan))
            {
                await output.WriteAsync(prefix, ct).ConfigureAwait(false);
                long remaining = length - prefix.Length;
                var buffer = new byte[64 * 1024];
                while (remaining > 0)
                {
                    int n = await body.ReadAsync(buffer.AsMemory(0, (int)Math.Min(buffer.Length, remaining)), ct).ConfigureAwait(false);
                    if (n == 0) throw new EndOfStreamException("The handoff upload was incomplete.");
                    await output.WriteAsync(buffer.AsMemory(0, n), ct).ConfigureAwait(false);
                    remaining -= n;
                }
                await output.FlushAsync(ct).ConfigureAwait(false);
            }
            ct.ThrowIfCancellationRequested();
            File.Move(temporary, destination, overwrite: false);
        }
        finally { TryDelete(temporary); }
    }

    internal static bool IsSafeSharedName(string name)
    {
        if (string.IsNullOrWhiteSpace(name) || name is "." or ".." || name.Length > 255 ||
            name.EndsWith(' ') || name.EndsWith('.') || name.Any(ch => char.IsControl(ch) || "\\/:*?\"<>|".Contains(ch)))
            return false;
        string stem = Path.GetFileNameWithoutExtension(name).Split('.')[0].ToUpperInvariant();
        if (stem is "CON" or "PRN" or "AUX" or "NUL" ||
            (stem.Length == 4 && (stem.StartsWith("COM") || stem.StartsWith("LPT")) && stem[3] is >= '1' and <= '9'))
            return false;
        return Path.GetFileName(name) == name;
    }

    internal static async Task<bool> WaitForStableFileAsync(string path, CancellationToken ct)
    {
        (long Size, DateTime Write)? previous = null;
        int unchanged = 0;
        for (int attempt = 0; attempt < 20; attempt++)
        {
            ct.ThrowIfCancellationRequested();
            try
            {
                var info = new FileInfo(path);
                if (!info.Exists) return false;
                using var input = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
                var state = (input.Length, info.LastWriteTimeUtc);
                if (previous is { } p && p.Size == state.Item1 && p.Write == state.Item2) unchanged++; else unchanged = 0;
                previous = state;
                if (unchanged >= 2) return true;
            }
            catch (IOException) { previous = null; unchanged = 0; }
            await Task.Delay(750, ct);
        }
        return false;
    }

    internal static int FramebufferByteCount(int width, int height)
    {
        if (width <= 0 || height <= 0 || width > 8192 || height > 8192 ||
            (long)width * height > 8192L * 4320L)
            throw new InvalidDataException("VNC framebuffer dimensions exceed the safe limit.");
        return checked(width * height * 4);
    }

    internal static bool RectangleFits(int x, int y, int width, int height, int frameWidth, int frameHeight) =>
        x >= 0 && y >= 0 && width > 0 && height > 0 &&
        (long)x + width <= frameWidth && (long)y + height <= frameHeight;

    internal static void TryDelete(string path)
    {
        try { File.Delete(path); } catch { }
    }
}
