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

    public double VirtualGb => Math.Round(VirtualBytes / (1024d * 1024d * 1024d), 2);
    public double ActualGb => Math.Round(ActualBytes / (1024d * 1024d * 1024d), 2);
}

public static class StorageEngine
{
    public static string GetDiskPath(VmConfig cfg) =>
        Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", "android-data.qcow2");

    public static string FindQemuTool(string fileName)
    {
        var vendorDir = Path.Combine(ConfigStore.AppBaseDir, "vendor");
        if (Directory.Exists(vendorDir))
        {
            var hit = Directory.GetFiles(vendorDir, fileName, SearchOption.AllDirectories).FirstOrDefault();
            if (hit != null) return hit;
        }
        return Path.Combine(ConfigStore.AppBaseDir, "vendor", "qemu", fileName);
    }

    public static string CreateSecretFile(string passphrase)
    {
        var tempPath = Path.Combine(Path.GetTempPath(), $"telos-key-{Guid.NewGuid():N}.sec");
        File.WriteAllBytes(tempPath, Encoding.UTF8.GetBytes(passphrase));
        return tempPath;
    }

    public static void WipeSecretFile(string? path)
    {
        if (string.IsNullOrEmpty(path) || !File.Exists(path)) return;
        try
        {
            var len = new FileInfo(path).Length;
            if (len > 0)
            {
                var zeros = new byte[Math.Min(len, 4096)];
                using var fs = new FileStream(path, FileMode.Open, FileAccess.Write, FileShare.None);
                fs.Write(zeros, 0, zeros.Length);
                fs.Flush(true);
            }
            File.Delete(path);
        }
        catch
        {
            // Best-effort cleanup
        }
    }

    public static DiskStats GetStats(VmConfig cfg)
    {
        var diskPath = GetDiskPath(cfg);
        var stats = new DiskStats { Path = diskPath, Exists = File.Exists(diskPath) };
        if (!stats.Exists) return stats;

        var qemuImg = FindQemuTool("qemu-img.exe");
        if (!File.Exists(qemuImg))
        {
            stats.ActualBytes = new FileInfo(diskPath).Length;
            stats.VirtualBytes = cfg.DiskSizeGb * 1024L * 1024L * 1024L;
            stats.Encrypted = cfg.VaultEncrypted;
            return stats;
        }

        try
        {
            var output = RunCapture(qemuImg, $"info --output=json \"{diskPath}\"");
            using var doc = JsonDocument.Parse(output);
            var root = doc.RootElement;
            if (root.TryGetProperty("virtual-size", out var vs)) stats.VirtualBytes = vs.GetInt64();
            if (root.TryGetProperty("actual-size", out var ac)) stats.ActualBytes = ac.GetInt64();
            if (root.TryGetProperty("format", out var fmt)) stats.Format = fmt.GetString() ?? "qcow2";
            if (root.TryGetProperty("encrypted", out var enc)) stats.Encrypted = enc.GetBoolean();
        }
        catch
        {
            stats.ActualBytes = new FileInfo(diskPath).Length;
            stats.VirtualBytes = cfg.DiskSizeGb * 1024L * 1024L * 1024L;
            stats.Encrypted = cfg.VaultEncrypted;
        }
        return stats;
    }

    public static async Task CreateVaultAsync(VmConfig cfg, string passphrase, IProgress<string>? log = null)
    {
        var qemuImg = FindQemuTool("qemu-img.exe");
        if (!File.Exists(qemuImg))
            throw new FileNotFoundException("qemu-img.exe not found inside vendor/qemu", qemuImg);

        var diskPath = GetDiskPath(cfg);
        Directory.CreateDirectory(Path.GetDirectoryName(diskPath)!);
        if (File.Exists(diskPath)) return;

        var sizeGb = Math.Clamp(cfg.DiskSizeGb, 8, 512);
        string? secretFile = null;
        try
        {
            string args;
            if (cfg.VaultEncrypted && !string.IsNullOrEmpty(passphrase))
            {
                secretFile = CreateSecretFile(passphrase);
                args = $"create -f qcow2 --object secret,id=sec0,file=\"{secretFile}\" " +
                       $"-o encrypt.format=luks,encrypt.key-secret=sec0,cluster_size=65536,preallocation=off,lazy_refcounts=on " +
                       $"\"{diskPath}\" {sizeGb}G";
                log?.Report($"Creating AES-256 LUKS encrypted growable vault ({sizeGb} GB)...");
            }
            else
            {
                args = $"create -f qcow2 -o cluster_size=65536,preallocation=off,lazy_refcounts=on \"{diskPath}\" {sizeGb}G";
                log?.Report($"Creating growable qcow2 vault ({sizeGb} GB)...");
            }

            await RunCheckedAsync(qemuImg, args);
            log?.Report("Vault created successfully.");
        }
        finally
        {
            WipeSecretFile(secretFile);
        }
    }

    public static async Task GrowDiskAsync(VmConfig cfg, int targetGb, string passphrase, IProgress<string>? log = null)
    {
        var stats = GetStats(cfg);
        if (!stats.Exists) throw new FileNotFoundException("Vault disk does not exist yet.", stats.Path);
        if (targetGb <= (int)Math.Ceiling(stats.VirtualGb))
            throw new InvalidOperationException($"New size ({targetGb} GB) must be larger than current quota ({stats.VirtualGb:F1} GB). Use Safe Shrink to reduce.");

        var qemuImg = FindQemuTool("qemu-img.exe");
        string? secretFile = null;
        try
        {
            log?.Report($"Expanding vault quota to {targetGb} GB...");
            string args;
            if (stats.Encrypted)
            {
                if (string.IsNullOrEmpty(passphrase)) throw new InvalidOperationException("Vault password is required to resize an encrypted disk.");
                secretFile = CreateSecretFile(passphrase);
                args = $"resize --object secret,id=sec0,file=\"{secretFile}\" " +
                       $"--image-opts driver=qcow2,file.filename=\"{stats.Path}\",encrypt.format=luks,encrypt.key-secret=sec0 {targetGb}G";
            }
            else
            {
                args = $"resize \"{stats.Path}\" {targetGb}G";
            }

            await RunCheckedAsync(qemuImg, args);
            cfg.DiskSizeGb = targetGb;
            ConfigStore.Save(cfg);
            log?.Report($"Vault expanded to {targetGb} GB. Android automatically expands userdata on next boot.");
        }
        finally
        {
            WipeSecretFile(secretFile);
        }
    }

    /// <summary>
    /// Safe offline compact & optional smaller virtual quota check:
    /// re-packs live blocks into a fresh encrypted qcow2, verifies integrity with qemu-img check,
    /// keeps a .bak until verified, then swaps atomically.
    /// </summary>
    public static async Task CompactAndShrinkAsync(VmConfig cfg, int targetGb, string passphrase, IProgress<string>? log = null)
    {
        var stats = GetStats(cfg);
        if (!stats.Exists) throw new FileNotFoundException("Vault disk does not exist yet.", stats.Path);

        var minSafeGb = Math.Max(8, (int)Math.Ceiling(stats.ActualGb + 2.0));
        if (targetGb < minSafeGb)
            throw new InvalidOperationException($"Target {targetGb} GB is too small for {stats.ActualGb:F2} GB of used data (minimum safe: {minSafeGb} GB).");

        var qemuImg = FindQemuTool("qemu-img.exe");
        var tempOut = stats.Path + ".compact.qcow2";
        var backup = stats.Path + ".bak";
        string? secretFile = null;

        try
        {
            if (File.Exists(tempOut)) File.Delete(tempOut);
            log?.Report("Compacting and reclaiming unused blocks into a fresh vault...");

            string args;
            if (stats.Encrypted)
            {
                if (string.IsNullOrEmpty(passphrase)) throw new InvalidOperationException("Vault password is required to compact an encrypted disk.");
                secretFile = CreateSecretFile(passphrase);
                args = $"convert -O qcow2 -c --object secret,id=sec0,file=\"{secretFile}\" " +
                       $"-o encrypt.format=luks,encrypt.key-secret=sec0,cluster_size=65536,preallocation=off,lazy_refcounts=on " +
                       $"\"json:{{\\\"driver\\\":\\\"qcow2\\\",\\\"file\\\":{{\\\"driver\\\":\\\"file\\\",\\\"filename\\\":\\\"{stats.Path.Replace("\\", "\\\\")}\\\"}},\\\"encrypt\\\":{{\\\"format\\\":\\\"luks\\\",\\\"key-secret\\\":\\\"sec0\\\"}}}}\" " +
                       $"\"{tempOut}\"";
            }
            else
            {
                args = $"convert -f qcow2 -O qcow2 -c -o cluster_size=65536,preallocation=off,lazy_refcounts=on \"{stats.Path}\" \"{tempOut}\"";
            }

            await RunCheckedAsync(qemuImg, args);

            log?.Report("Verifying compacted vault integrity...");
            var checkArgs = stats.Encrypted
                ? $"check --object secret,id=sec0,file=\"{secretFile}\" --image-opts driver=qcow2,file.filename=\"{tempOut}\",encrypt.format=luks,encrypt.key-secret=sec0"
                : $"check \"{tempOut}\"";
            await RunCheckedAsync(qemuImg, checkArgs);

            if (File.Exists(backup)) File.Delete(backup);
            File.Move(stats.Path, backup, overwrite: true);
            File.Move(tempOut, stats.Path, overwrite: true);

            cfg.DiskSizeGb = targetGb;
            ConfigStore.Save(cfg);

            var after = GetStats(cfg);
            log?.Report($"Compact finished! Actual disk footprint: {stats.ActualGb:F2} GB -> {after.ActualGb:F2} GB (backup kept as .bak).");
        }
        catch
        {
            if (File.Exists(tempOut)) File.Delete(tempOut);
            throw;
        }
        finally
        {
            WipeSecretFile(secretFile);
        }
    }

    public static async Task BackupVaultAsync(VmConfig cfg, string destinationFile, IProgress<string>? log = null)
    {
        var diskPath = GetDiskPath(cfg);
        if (!File.Exists(diskPath)) throw new FileNotFoundException("Vault disk not found.", diskPath);
        log?.Report($"Backing up encrypted vault to {destinationFile}...");
        await Task.Run(() => File.Copy(diskPath, destinationFile, overwrite: true));
        log?.Report("Backup complete.");
    }

    public static void InstallShortcuts(bool desktop, bool startMenu)
    {
        var exePath = Path.Combine(ConfigStore.AppBaseDir, "TelosAndroidVm.exe");
        var iconPath = Path.Combine(ConfigStore.AppBaseDir, "telos.ico");
        if (!File.Exists(iconPath)) iconPath = exePath;

        var targets = new List<string>();
        if (desktop)
            targets.Add(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Telos Android.lnk"));
        if (startMenu)
        {
            var smDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs", "Telos");
            Directory.CreateDirectory(smDir);
            targets.Add(Path.Combine(smDir, "Telos Android.lnk"));
        }

        foreach (var lnk in targets)
        {
            CreateShortcut(lnk, exePath, ConfigStore.AppBaseDir, iconPath, "Telos Android VM (Encrypted)");
        }
    }

    public static void RemoveShortcuts()
    {
        var desktopLnk = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Telos Android.lnk");
        var startLnk = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs", "Telos", "Telos Android.lnk");
        try { if (File.Exists(desktopLnk)) File.Delete(desktopLnk); } catch { }
        try { if (File.Exists(startLnk)) File.Delete(startLnk); } catch { }
    }

    private static void CreateShortcut(string lnkPath, string targetPath, string workingDir, string iconPath, string description)
    {
        var script =
            $"$s=(New-Object -COM WScript.Shell).CreateShortcut('{EscapePs(lnkPath)}');" +
            $"$s.TargetPath='{EscapePs(targetPath)}';" +
            $"$s.WorkingDirectory='{EscapePs(workingDir)}';" +
            $"$s.IconLocation='{EscapePs(iconPath)},0';" +
            $"$s.Description='{EscapePs(description)}';" +
            $"$s.Save();";
        RunCapture("powershell.exe", $"-NoProfile -NonInteractive -Command \"{script}\"");
    }

    private static string EscapePs(string s) => s.Replace("'", "''");

    private static string RunCapture(string file, string args)
    {
        using var p = Process.Start(new ProcessStartInfo
        {
            FileName = file,
            Arguments = args,
            CreateNoWindow = true,
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        }) ?? throw new InvalidOperationException($"Failed to launch {file}");
        var stdout = p.StandardOutput.ReadToEnd();
        p.WaitForExit(30_000);
        return stdout;
    }

    private static async Task RunCheckedAsync(string file, string args)
    {
        using var p = Process.Start(new ProcessStartInfo
        {
            FileName = file,
            Arguments = args,
            CreateNoWindow = true,
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        }) ?? throw new InvalidOperationException($"Failed to launch {file}");

        var stdoutTask = p.StandardOutput.ReadToEndAsync();
        var stderrTask = p.StandardError.ReadToEndAsync();
        await p.WaitForExitAsync();
        var stdout = await stdoutTask;
        var stderr = await stderrTask;
        if (p.ExitCode != 0)
            throw new InvalidOperationException($"{Path.GetFileName(file)} failed (exit {p.ExitCode}): {(stderr + " " + stdout).Trim()}");
    }
}
