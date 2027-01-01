using System.Buffers.Binary;
using System.Security.Cryptography;

namespace Telos.AndroidVm;

internal static class VmImagePolicy
{
    internal const string ArchiveId = "Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011";
    internal const string ArchiveVersion = "16.9.7";
    internal const string ArchiveSha256 = "735cb962ec6bd92b62eb82a812831a38d79a0dfdf12b7973d2d0f7ab001ba68e";
    internal const string ArchiveUrl = "https://sourceforge.net/projects/blissos-x86/files/Official/BlissOS16/FOSS/Generic/" + ArchiveId + ".iso/download";
    internal const long MaxImageBytes = 64L * 1024 * 1024 * 1024;
    internal static bool IsArchivePin(string id, string url, string? sha) =>
        id == ArchiveId && url == ArchiveUrl && string.Equals(sha, ArchiveSha256, StringComparison.OrdinalIgnoreCase);
    internal static bool IsArchiveChannel(string arch, string channel, string variant) =>
        arch == "x86_64" && channel == "stable" && variant is "foss" or "microg"; // microG is an explicit add-on to the FOSS archive
    internal static bool IsSha256(string? s) => s is { Length: 64 } && s.All(Uri.IsHexDigit);
    internal sealed class ImagePolicyException(string key) : IOException(Localization.T(key))
    {
        internal string Key { get; } = key;
    }
    internal static ImagePolicyException Error(string key) => new(key);
    static StringComparison PathComparison => OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal;

    internal static void ClearCustom(VmConfig cfg)
    {
        cfg.CustomAndroidImagePath = null;
        cfg.CustomAndroidImageSha256 = null;
        cfg.CustomAndroidExpectedSha256 = null;
        cfg.CustomAndroidImageConsent = false;
    }

    // Old selections never implicitly authorize their content. Keep a legacy
    // path visible for re-selection, but invalidate any incomplete receipt.
    internal static void NormalizeCustom(VmConfig cfg)
    {
        if (string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath)) { ClearCustom(cfg); return; }
        if (!IsSha256(cfg.CustomAndroidImageSha256) ||
            (cfg.CustomAndroidExpectedSha256 != null &&
             (!IsSha256(cfg.CustomAndroidExpectedSha256) ||
              !string.Equals(cfg.CustomAndroidExpectedSha256, cfg.CustomAndroidImageSha256, StringComparison.OrdinalIgnoreCase))))
            cfg.CustomAndroidImageConsent = false;
    }

    internal static bool HasCustomReceipt(VmConfig cfg) =>
        !string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath) && cfg.CustomAndroidImageConsent &&
        IsSha256(cfg.CustomAndroidImageSha256) &&
        (cfg.CustomAndroidExpectedSha256 == null ||
         string.Equals(cfg.CustomAndroidExpectedSha256, cfg.CustomAndroidImageSha256, StringComparison.OrdinalIgnoreCase));

    // The local digest detects replacement. A matching caller-supplied digest
    // is external integrity evidence, not proof of the publisher's identity.
    internal static async Task SelectCustomAsync(VmConfig cfg, string path, string? expected,
        bool consent, CancellationToken ct = default)
    {
        if (!consent) throw Error("image_error_consent");
        expected = string.IsNullOrWhiteSpace(expected) ? null : expected.Trim();
        if (expected != null && !IsSha256(expected)) throw Error("image_error_expected");
        using var inspected = await OpenInspectedAsync(path, ct);
        if (expected != null && !string.Equals(expected, inspected.Sha256, StringComparison.OrdinalIgnoreCase))
            throw Error("image_error_checksum");
        inspected.ConfirmUnchanged();
        ct.ThrowIfCancellationRequested();
        cfg.CustomAndroidImagePath = inspected.Path;
        cfg.CustomAndroidExpectedSha256 = expected?.ToLowerInvariant();
        cfg.CustomAndroidImageSha256 = inspected.Sha256;
        cfg.CustomAndroidImageConsent = true;
    }

    // A held read lease prevents cooperating writers/deletion on Windows and
    // cooperating .NET processes on Unix, plus metadata is rechecked at launch.
    // It is not a security sandbox against a privileged local writer.
    internal sealed class VerifiedImage(string path, string sha256, string format,
        long length, DateTime modified, FileStream stream) : IDisposable
    {
        internal string Path { get; } = path;
        internal string Sha256 { get; } = sha256;
        internal string Format { get; } = format;
        internal void ConfirmUnchanged()
        {
            var info = new FileInfo(Path);
            if (!info.Exists || info.Length != length || info.LastWriteTimeUtc != modified ||
                (info.Attributes & FileAttributes.ReparsePoint) != 0 || stream.Length != length)
                throw Error("image_error_changed");
        }
        public void Dispose() => stream.Dispose();
    }

    internal static async Task<string> VerifyForBootAsync(VmConfig cfg, string path, CancellationToken ct = default)
    {
        using var verified = await OpenVerifiedForBootAsync(cfg, path, ct);
        return verified.Format;
    }

    // The controller calls this only when an installer/system image is actually
    // attached, and keeps the read lease until the exact QEMU process exits.
    internal static async Task<VerifiedImage> OpenVerifiedForBootAsync(VmConfig cfg, string path, CancellationToken ct = default)
    {
        string? selected = cfg.CustomAndroidImagePath, localHash = cfg.CustomAndroidImageSha256,
            expectedHash = cfg.CustomAndroidExpectedSha256;
        bool consent = cfg.CustomAndroidImageConsent, diskOnly = cfg.BootFromInstalledDiskOnly;
        bool custom = !string.IsNullOrWhiteSpace(selected);
        string? expected = custom ? localHash : ArchiveSha256;
        if (diskOnly) throw Error("image_error_selection_changed");
        if (custom && (!HasCustomReceipt(cfg) ||
            !string.Equals(System.IO.Path.GetFullPath(selected!), System.IO.Path.GetFullPath(path), PathComparison)))
            throw Error("image_error_consent");
        if (!custom && !IsArchiveChannel(PlatformInfo.GuestArch, cfg.AndroidChannel, cfg.AndroidVariant))
            throw Error("image_error_archive");
        var verified = await OpenInspectedAsync(path, ct);
        try
        {
            ct.ThrowIfCancellationRequested();
            if (cfg.CustomAndroidImagePath != selected || cfg.CustomAndroidImageSha256 != localHash ||
                cfg.CustomAndroidExpectedSha256 != expectedHash || cfg.CustomAndroidImageConsent != consent ||
                cfg.BootFromInstalledDiskOnly != diskOnly ||
                (!custom && !IsArchiveChannel(PlatformInfo.GuestArch, cfg.AndroidChannel, cfg.AndroidVariant)))
                throw Error("image_error_selection_changed");
            if (!string.Equals(expected, verified.Sha256, StringComparison.OrdinalIgnoreCase))
                throw Error("image_error_checksum");
            if (!custom && (verified.Format != "raw" || !verified.Path.EndsWith(".iso", StringComparison.OrdinalIgnoreCase)))
                throw Error("image_error_format");
            verified.ConfirmUnchanged();
            if (!custom)
            {
                cfg.CurrentAndroidId = ArchiveId;
                cfg.CurrentAndroidVersion = ArchiveVersion;
                cfg.CurrentAndroidSha256 = ArchiveSha256;
            }
            return verified;
        }
        catch { verified.Dispose(); throw; }
    }

    internal static bool IsAllowedLength(long length) => length > 0 && length <= MaxImageBytes;

    internal static string BuildReadOnlyDriveArguments(VerifiedImage verified)
    {
        if (verified.Format is not ("raw" or "qcow2")) throw Error("image_error_format");
        string path = VmHostSafety.QemuQuotedPath(verified.Path);
        if (verified.Path.EndsWith(".iso", StringComparison.OrdinalIgnoreCase))
        {
            if (verified.Format != "raw") throw Error("image_error_format");
            return $"-drive file=\"{path}\",format=raw,media=cdrom,readonly=on -boot order=dc ";
        }
        return $"-drive file=\"{path}\",format={verified.Format},if=virtio,readonly=on ";
    }

    internal static async Task<(string Sha256, string Format)> InspectAsync(string path, CancellationToken ct = default)
    {
        using var inspected = await OpenInspectedAsync(path, ct);
        return (inspected.Sha256, inspected.Format);
    }

    private static async Task<VerifiedImage> OpenInspectedAsync(string path, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        path = System.IO.Path.GetFullPath(path);
        string ext = System.IO.Path.GetExtension(path).ToLowerInvariant();
        if (ext is not (".iso" or ".img" or ".qcow2")) throw Error("image_error_format");
        var info = new FileInfo(path);
        if (!info.Exists || !IsAllowedLength(info.Length) ||
            (info.Attributes & (FileAttributes.ReparsePoint | FileAttributes.Directory)) != 0)
            throw Error("image_error_file");
        long length = info.Length;
        DateTime modified = info.LastWriteTimeUtc;
        FileStream? stream = null;
        try
        {
            stream = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read,
                128 * 1024, FileOptions.Asynchronous | FileOptions.SequentialScan);
            if (stream.Length != length) throw Error("image_error_changed");
            var header = new byte[(int)Math.Min(length, 104)];
            await stream.ReadExactlyAsync(header, ct);
            bool qcow = header.Length >= 4 && BinaryPrimitives.ReadUInt32BigEndian(header) == 0x514649fb;
            if ((qcow && ext == ".iso") || (!qcow && ext == ".qcow2"))
                throw Error("image_error_format");
            if (qcow) await CheckQcowHeaderAsync(stream, header, length, ct);
            stream.Position = 0;
            using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
            byte[] buffer = new byte[128 * 1024];
            long remaining = length;
            while (remaining > 0)
            {
                int read = await stream.ReadAsync(buffer.AsMemory(0, (int)Math.Min(buffer.Length, remaining)), ct);
                if (read == 0) throw Error("image_error_changed");
                hash.AppendData(buffer, 0, read);
                remaining -= read;
            }
            if (await stream.ReadAsync(buffer.AsMemory(0, 1), ct) != 0)
                throw Error("image_error_changed");
            var inspected = new VerifiedImage(path, Convert.ToHexString(hash.GetHashAndReset()).ToLowerInvariant(),
                qcow ? "qcow2" : "raw", length, modified, stream);
            inspected.ConfirmUnchanged();
            stream = null; // ownership moved to the verified read lease
            return inspected;
        }
        catch (ImagePolicyException) { throw; }
        catch (EndOfStreamException) { throw Error("image_error_changed"); }
        catch (IOException) { throw Error("image_error_file"); }
        catch (UnauthorizedAccessException) { throw Error("image_error_file"); }
        finally { stream?.Dispose(); }
    }

    private static async Task CheckQcowHeaderAsync(FileStream stream, byte[] header, long length, CancellationToken ct)
    {
        if (header.Length < 72) throw Error("image_error_qcow");
        uint version = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(4));
        ulong backing = BinaryPrimitives.ReadUInt64BigEndian(header.AsSpan(8));
        uint backingLength = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(16));
        uint clusterBits = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(20));
        ulong virtualSize = BinaryPrimitives.ReadUInt64BigEndian(header.AsSpan(24));
        uint encryption = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(32));
        if (version is not (2 or 3) || backing != 0 || backingLength != 0 || encryption != 0 ||
            clusterBits is < 9 or > 21 || length < (1L << (int)clusterBits) ||
            virtualSize is 0 or > (ulong)MaxImageBytes)
            throw Error("image_error_qcow");
        uint start = 72;
        long clusterSize = 1L << (int)clusterBits;
        if (version == 3)
        {
            if (header.Length < 104 || BinaryPrimitives.ReadUInt64BigEndian(header.AsSpan(72)) != 0)
                throw Error("image_error_qcow");
            start = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(100));
        }
        if (start < (version == 3 ? 104 : 72) || start > clusterSize - 8 || start % 8 != 0)
            throw Error("image_error_qcow");
        if (version == 3 && start > 104)
        {
            // Unknown optional future header fields must be zero; no silent
            // acceptance of a feature not understood by this host policy.
            stream.Position = 104;
            byte[] extra = new byte[(int)start - 104];
            await stream.ReadExactlyAsync(extra, ct);
            if (extra.Any(b => b != 0)) throw Error("image_error_qcow");
        }
        stream.Position = start;
        byte[] extensionHeader = new byte[8];
        var seen = new HashSet<uint>();
        bool terminated = false;
        while (stream.Position <= clusterSize - 8)
        {
            await stream.ReadExactlyAsync(extensionHeader, ct);
            uint type = BinaryPrimitives.ReadUInt32BigEndian(extensionHeader);
            uint size = BinaryPrimitives.ReadUInt32BigEndian(extensionHeader.AsSpan(4));
            if (type == 0 && size == 0) { terminated = true; break; }
            // Only internal feature-name and bitmap metadata are accepted.
            // Backing format, external data, encryption and unknown types fail closed.
            if (type is not (0x6803f857 or 0x23852875) || !seen.Add(type))
                throw Error("image_error_qcow");
            long padded = ((long)size + 7) & ~7L;
            if (padded > clusterSize - stream.Position) throw Error("image_error_qcow");
            stream.Position += padded;
        }
        if (!terminated) throw Error("image_error_qcow");
    }
}
