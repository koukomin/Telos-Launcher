using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.Json;

namespace Telos.AndroidVm;

public sealed class DiskStats
{
    public bool Exists { get; set; }
    public string Path { get; set; } = string.Empty;
    public long VirtualBytes { get; set; }
    public long ActualBytes { get; set; }
    public string Format { get; set; } = "qcow2";
    public bool Encrypted { get; set; }
    public bool MetadataVerified { get; set; }
    public bool HasExternalBacking { get; set; }
    public bool HasExternalDataFile { get; set; }
    public string? BackingFile { get; set; }

    public double VirtualGb => Math.Round(VirtualBytes / (1024d * 1024d * 1024d), 2);
    public double ActualGb => Math.Round(ActualBytes / (1024d * 1024d * 1024d), 2);
}

public static class StorageEngine
{
    public static string GetDiskPath(VmConfig cfg) =>
        Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", "android-data.qcow2");

    public static string GetActiveDiskPath(VmConfig cfg)
    {
        if (string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase))
            return GetDiskPath(cfg);
        if (!VmInstanceManager.IsSafeName(cfg.ActiveInstanceName))
            throw new InvalidOperationException("The selected VM instance name is invalid.");
        return Path.Combine(VmInstanceManager.GetInstancesDir(cfg), cfg.ActiveInstanceName + ".qcow2");
    }

    private static void RequirePrimary(VmConfig cfg)
    {
        if (!string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Vault maintenance is available from the primary VM, not a thin clone.");
    }

    // Thin clones read the primary disk as their backing file. Rewriting or
    // resizing it (compact/grow/import) silently corrupts every clone, even
    // while they are stopped, so refuse until the clones are deleted.
    private static void RequireNoThinClones(VmConfig cfg)
    {
        var instances = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "instances");
        if (Directory.Exists(instances) && Directory.EnumerateFiles(instances, "*.qcow2").Any())
            throw new InvalidOperationException(
                "Thin-clone instances depend on this primary disk as their backing file. Delete the clones before compacting, resizing or replacing it.");
    }

    public static string CreateSecretFile(string passphrase) => VmHostSafety.CreateSecretFile(passphrase);
    public static void WipeSecretFile(string? path) => VmHostSafety.WipeSecretFile(path);

    public static DiskStats GetStats(VmConfig cfg, bool queryMetadata = true) => ReadStats(GetActiveDiskPath(cfg), queryMetadata);

    private static DiskStats ReadStats(string diskPath, bool queryMetadata = true)
    {
        var stats = new DiskStats { Path = diskPath, Exists = File.Exists(diskPath) };
        if (!stats.Exists) return stats;
        if (!queryMetadata)
        {
            try { stats.ActualBytes = new FileInfo(diskPath).Length; } catch (IOException) { stats.Exists = File.Exists(diskPath); }
            return stats;
        }

        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        try
        {
            var output = RunCapture(qemuImg, ["info", "--output=json", diskPath]);
            using var doc = JsonDocument.Parse(output);
            var root = doc.RootElement;
            if (root.TryGetProperty("virtual-size", out var vs)) stats.VirtualBytes = vs.GetInt64();
            if (root.TryGetProperty("actual-size", out var ac)) stats.ActualBytes = ac.GetInt64();
            bool hasFormat = root.TryGetProperty("format", out var fmt);
            if (hasFormat) stats.Format = fmt.GetString() ?? "";
            if (root.TryGetProperty("encrypted", out var enc)) stats.Encrypted = enc.GetBoolean();
            if (root.TryGetProperty("full-backing-filename", out var backing) ||
                root.TryGetProperty("backing-filename", out backing))
            {
                stats.HasExternalBacking = true;
                stats.BackingFile = backing.GetString();
            }
            if (root.TryGetProperty("format-specific", out var specific) &&
                specific.TryGetProperty("data", out var data))
            {
                stats.HasExternalDataFile = data.TryGetProperty("data-file", out _);
                stats.HasExternalBacking |= stats.HasExternalDataFile;
                if (data.TryGetProperty("encrypt", out var encryption) && encryption.ValueKind == JsonValueKind.Object)
                    stats.Encrypted = true;
            }
            stats.MetadataVerified = hasFormat && stats.VirtualBytes > 0 && stats.ActualBytes >= 0 &&
                string.Equals(stats.Format, "qcow2", StringComparison.Ordinal);
        }
        catch
        {
            try { stats.ActualBytes = new FileInfo(diskPath).Length; } catch (IOException) { stats.Exists = File.Exists(diskPath); }
            stats.VirtualBytes = 0;
            stats.MetadataVerified = false;
        }
        return stats;
    }

    public static async Task CreateVaultAsync(VmConfig cfg, string passphrase, IProgress<string>? log = null)
    {
        RequirePrimary(cfg);
        var diskPath = GetDiskPath(cfg);
        if (File.Exists(diskPath)) return;
        VmHostSafety.RequireEncryptionPassword(cfg.VaultEncrypted, passphrase);
        using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
        if (File.Exists(diskPath)) return;
        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        var sizeGb = Math.Clamp(cfg.DiskSizeGb, 8, 512);
        string temporary = VmHostSafety.TemporarySibling(diskPath, "qcow2");
        string? secretFile = null;
        try
        {
            IReadOnlyList<string> args;
            if (cfg.VaultEncrypted)
            {
                secretFile = CreateSecretFile(passphrase);
                args = ["create", "-f", "qcow2", "--object", SecretOption(secretFile), "-o",
                    "encrypt.format=luks,encrypt.key-secret=sec0,cluster_size=65536,preallocation=off,lazy_refcounts=on",
                    temporary, $"{sizeGb}G"];
                log?.Report($"Creating AES-256 LUKS encrypted growable vault ({sizeGb} GB)...");
            }
            else
            {
                args = ["create", "-f", "qcow2", "-o", "cluster_size=65536,preallocation=off,lazy_refcounts=on", temporary, $"{sizeGb}G"];
                log?.Report($"Creating growable qcow2 vault ({sizeGb} GB)...");
            }
            await RunCheckedAsync(qemuImg, args);
            var candidate = ReadStats(temporary);
            RequireVerified(candidate);
            if (candidate.Encrypted != cfg.VaultEncrypted || candidate.HasExternalBacking ||
                candidate.VirtualBytes != sizeGb * 1024L * 1024L * 1024L)
                throw new InvalidDataException("New vault metadata did not match the requested encryption and capacity.");
            File.Move(temporary, diskPath, overwrite: false);
            log?.Report(cfg.VaultEncrypted ? "Encrypted vault created successfully." : "Unencrypted vault created successfully.");
        }
        finally
        {
            VmHostSafety.TryDelete(temporary);
            WipeSecretFile(secretFile);
        }
    }

    public static async Task GrowDiskAsync(VmConfig cfg, int targetGb, string passphrase, IProgress<string>? log = null)
    {
        RequirePrimary(cfg);
        RequireNoThinClones(cfg);
        using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
        var stats = GetStats(cfg);
        RequireVerified(stats);
        if (stats.HasExternalBacking) throw new InvalidOperationException("Cannot resize a disk with an external backing image.");
        if (targetGb > 512) throw new InvalidOperationException("Vault capacity is limited to 512 GB.");
        if (targetGb <= (int)Math.Ceiling(stats.VirtualBytes / (1024d * 1024d * 1024d)))
            throw new InvalidOperationException($"New size ({targetGb} GB) must be larger than current quota ({stats.VirtualGb:F1} GB). Shrinking the guest filesystem is not supported.");

        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        string? secretFile = null;
        try
        {
            log?.Report($"Expanding vault quota to {targetGb} GB...");
            IReadOnlyList<string> args;
            if (stats.Encrypted)
            {
                if (string.IsNullOrEmpty(passphrase))
                    throw new InvalidOperationException("Vault password is required to resize an encrypted disk.");
                secretFile = CreateSecretFile(passphrase);
                args = ["resize", "--object", SecretOption(secretFile), "--image-opts", EncryptedImageOptions(stats.Path), $"{targetGb}G"];
            }
            else
            {
                args = ["resize", stats.Path, $"{targetGb}G"];
            }
            await RunCheckedAsync(qemuImg, args);
            var after = GetStats(cfg);
            RequireVerified(after);
            if (after.VirtualBytes != targetGb * 1024L * 1024L * 1024L || after.Encrypted != stats.Encrypted)
                throw new InvalidDataException("Vault resize completed but the new quota could not be verified.");
            cfg.DiskSizeGb = targetGb;
            ConfigStore.Save(cfg);
            log?.Report($"Vault expanded to {targetGb} GB.");
        }
        finally
        {
            WipeSecretFile(secretFile);
        }
    }

    public static async Task CompactAndShrinkAsync(VmConfig cfg, int targetGb, string passphrase, IProgress<string>? log = null)
    {
        RequirePrimary(cfg);
        RequireNoThinClones(cfg);
        using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
        var stats = GetStats(cfg);
        RequireVerified(stats);
        if (stats.HasExternalBacking) throw new InvalidOperationException("Cannot compact a disk with an external backing image.");
        int currentQuota = (int)Math.Ceiling(stats.VirtualBytes / (1024d * 1024d * 1024d));
        if (targetGb != currentQuota)
            throw new InvalidOperationException($"Safe compact reclaims physical space without changing the {currentQuota} GB virtual quota. Use the existing quota; filesystem shrinking is not supported.");

        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        string temporary = VmHostSafety.TemporarySibling(stats.Path, "qcow2");
        string backup = stats.Path + ".bak";
        string? secretFile = null;
        try
        {
            log?.Report("Compacting unused blocks into a fresh vault (virtual quota unchanged)...");
            IReadOnlyList<string> args;
            if (stats.Encrypted)
            {
                VmHostSafety.RequireEncryptionPassword(true, passphrase);
                secretFile = CreateSecretFile(passphrase);
                string source = "json:" + JsonSerializer.Serialize(new
                {
                    driver = "qcow2",
                    file = new { driver = "file", filename = stats.Path },
                    encrypt = new Dictionary<string, string> { ["format"] = "luks", ["key-secret"] = "sec0" }
                });
                args = ["convert", "-O", "qcow2", "-c", "--object", SecretOption(secretFile), "-o",
                    "encrypt.format=luks,encrypt.key-secret=sec0,cluster_size=65536,preallocation=off,lazy_refcounts=on",
                    source, temporary];
            }
            else
            {
                args = ["convert", "-f", "qcow2", "-O", "qcow2", "-c", "-o",
                    "cluster_size=65536,preallocation=off,lazy_refcounts=on", stats.Path, temporary];
            }
            await RunCheckedAsync(qemuImg, args);

            log?.Report("Verifying compacted vault integrity...");
            IReadOnlyList<string> check = stats.Encrypted
                ? ["check", "--object", SecretOption(secretFile!), "--image-opts", EncryptedImageOptions(temporary)]
                : ["check", temporary];
            await RunCheckedAsync(qemuImg, check);
            var candidate = ReadStats(temporary);
            RequireVerified(candidate);
            if (candidate.VirtualBytes != stats.VirtualBytes || candidate.Encrypted != stats.Encrypted || candidate.HasExternalBacking)
                throw new InvalidDataException("Compacted vault metadata differs from the original quota or encryption.");

            VmHostSafety.ReplaceWithBackup(stats.Path, temporary, backup);
            cfg.DiskSizeGb = currentQuota;
            ConfigStore.Save(cfg);
            log?.Report($"Compact finished: {stats.ActualGb:F2} GB -> {candidate.ActualGb:F2} GB; virtual quota unchanged (backup kept as .bak).");
        }
        finally
        {
            VmHostSafety.TryDelete(temporary);
            WipeSecretFile(secretFile);
        }
    }

    public static async Task ImportUnencryptedVaultAsync(VmConfig cfg, string sourceQcow2)
    {
        RequirePrimary(cfg);
        RequireNoThinClones(cfg);
        using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
        string destination = GetDiskPath(cfg);
        DiskStats? candidate = null;
        await VmHostSafety.AtomicCopyAsync(sourceQcow2, destination, overwrite: false, validateCandidate: path =>
        {
            candidate = ReadStats(path);
            RequireVerified(candidate);
            if (candidate.Encrypted || candidate.HasExternalBacking || candidate.VirtualBytes > 512L * 1024 * 1024 * 1024)
                throw new InvalidDataException("Import requires a standalone unencrypted qcow2 image, without external backing files.");
        });
        cfg.BootFromInstalledDiskOnly = true;
        cfg.VaultEncrypted = false;
        cfg.DiskSizeGb = (int)Math.Ceiling(candidate!.VirtualBytes / (1024d * 1024d * 1024d));
        ConfigStore.Save(cfg);
    }

    public static async Task BackupVaultAsync(VmConfig cfg, string destinationFile, IProgress<string>? log = null)
    {
        RequirePrimary(cfg);
        using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
        var diskPath = GetDiskPath(cfg);
        var stats = ReadStats(diskPath);
        RequireVerified(stats);
        if (stats.HasExternalBacking) throw new InvalidOperationException("A standalone backup of an external-backed disk requires a full conversion.");
        log?.Report($"Backing up vault to {destinationFile}...");
        await VmHostSafety.AtomicCopyAsync(diskPath, destinationFile, overwrite: true);
        log?.Report("Backup complete.");
    }

    private static void RequireVerified(DiskStats stats)
    {
        if (!stats.Exists) throw new FileNotFoundException("Vault disk does not exist.", stats.Path);
        if (!stats.MetadataVerified)
            throw new InvalidDataException("Could not verify qcow2 metadata. No maintenance operation was performed.");
    }

    private static string EscapeOption(string text) => text.Replace(",", ",,");
    private static string SecretOption(string path) => "secret,id=sec0,file=" + EscapeOption(path);
    private static string EncryptedImageOptions(string path) =>
        "driver=qcow2,file.driver=file,file.filename=" + EscapeOption(path) + ",encrypt.format=luks,encrypt.key-secret=sec0";

    private static string RunCapture(string file, IReadOnlyList<string> args) =>
        RunCheckedCaptureAsync(file, args, TimeSpan.FromSeconds(30)).GetAwaiter().GetResult();

    private static async Task RunCheckedAsync(string file, IReadOnlyList<string> args) =>
        _ = await RunCheckedCaptureAsync(file, args, TimeSpan.FromHours(2)).ConfigureAwait(false);

    private static async Task<string> RunCheckedCaptureAsync(string file, IReadOnlyList<string> args, TimeSpan timeout)
    {
        var psi = new ProcessStartInfo
        {
            FileName = file, CreateNoWindow = true, UseShellExecute = false,
            RedirectStandardOutput = true, RedirectStandardError = true,
        };
        foreach (var arg in args) psi.ArgumentList.Add(arg);
        using var p = Process.Start(psi) ?? throw new InvalidOperationException($"Failed to launch {Path.GetFileName(file)}");
        using var deadline = new CancellationTokenSource(timeout);
        try
        {
            var stdoutTask = p.StandardOutput.ReadToEndAsync(deadline.Token);
            var stderrTask = p.StandardError.ReadToEndAsync(deadline.Token);
            await p.WaitForExitAsync(deadline.Token).ConfigureAwait(false);
            var stdout = await stdoutTask.ConfigureAwait(false);
            var stderr = await stderrTask.ConfigureAwait(false);
            if (p.ExitCode != 0)
                throw new InvalidOperationException($"{Path.GetFileName(file)} failed (exit {p.ExitCode}): {(stderr + " " + stdout).Trim()}");
            return stdout;
        }
        catch (OperationCanceledException)
        {
            try { if (!p.HasExited) p.Kill(entireProcessTree: true); } catch { }
            throw new TimeoutException($"{Path.GetFileName(file)} did not finish in time.");
        }
    }
}
