using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

public sealed record VmSnapshotInfo(string Id, string Tag, string Size, string Date);
public sealed record AutoTuneResult(int RecommendedRamMb, int RecommendedCores, string RecommendedProfile, string DiskType, string Summary);
public sealed record VmInstanceInfo(string Name, string DiskPath, int AdbPort, int VncPort, int MonitorPort, long SizeBytes);

/// <summary>
/// Manages named VM snapshots, smart host resource Auto-Tune, Multi-Instance thin qcow2 clones,
/// virtiofs/9p shared folder availability, and .apk / telos:// OS file associations.
/// </summary>
public static class VmInstanceManager
{
    private static readonly Regex SafeNameRegex = new(@"^[a-zA-Z0-9_-]{1,40}$", RegexOptions.Compiled);

    public static bool IsSafeName(string? name) => !string.IsNullOrWhiteSpace(name) && SafeNameRegex.IsMatch(name.Trim());

    public static string SanitizeName(string? name)
    {
        var sb = new StringBuilder();
        foreach (var ch in name ?? "")
            if (char.IsLetterOrDigit(ch) || ch is '-' or '_') sb.Append(ch);
        var res = sb.ToString();
        return string.IsNullOrEmpty(res) ? "default" : (res.Length > 40 ? res[..40] : res);
    }

    // --- Smart Host Resource Auto-Tune ---
    public static AutoTuneResult AnalyzeHost()
    {
        var totalBytes = GC.GetGCMemoryInfo().TotalAvailableMemoryBytes;
        var totalGb = totalBytes > 0 ? totalBytes / (1024.0 * 1024.0 * 1024.0) : 8.0;
        int cores = Environment.ProcessorCount;

        int recRam = totalGb switch
        {
            >= 30 => 8192,
            >= 15 => 6144,
            >= 7.5 => 4096,
            _ => 2048
        };
        int recCores = Math.Clamp(cores / 2, 2, 8);
        string recProfile = totalGb >= 12 && cores >= 4 ? "gaming" : (totalGb < 8 ? "low-ram" : "balanced");

        string diskType = "SSD/NVMe (assumed)";
        if (PlatformInfo.IsLinux && Directory.Exists("/sys/block"))
        {
            try
            {
                bool foundRotational = false;
                bool foundSsd = false;
                foreach (var blk in Directory.GetDirectories("/sys/block"))
                {
                    var name = Path.GetFileName(blk);
                    if (name.StartsWith("loop") || name.StartsWith("ram") || name.StartsWith("zram")) continue;
                    var rot = Path.Combine(blk, "queue", "rotational");
                    if (File.Exists(rot))
                    {
                        var val = File.ReadAllText(rot).Trim();
                        if (val == "1") foundRotational = true;
                        else if (val == "0") foundSsd = true;
                    }
                }
                diskType = foundSsd ? "SSD / NVMe (Fast)" : (foundRotational ? "HDD (Slow — consider SSD for VM)" : diskType);
            }
            catch { }
        }

        var summary = $"Host: {totalGb:F1} GB RAM · {cores} CPU threads · {diskType}. Recommended: {recRam} MB RAM, {recCores} cores, '{recProfile}' profile.";
        return new AutoTuneResult(recRam, recCores, recProfile, diskType, summary);
    }

    // --- Fast 9p / virtiofs Shared Folder Helper ---
    public static string BuildFastSharedArgs(VmConfig cfg)
    {
        if (!VmDataSharingPolicy.Automatic(cfg.SharingConsentVersion, cfg.UseFastSharedFolder,
            cfg.FastSharedFolderConsent, cfg.IncognitoMode) || string.IsNullOrWhiteSpace(cfg.SharedFolderPath))
            return string.Empty;
        if (PlatformInfo.IsLinux || PlatformInfo.IsMacOS)
        {
            // Expose an intentionally scoped share, never the parent containing
            // VM backups, diagnostics, exports and other host files.
            var directory = Path.Combine(cfg.SharedFolderPath, "FastShare");
            if (!VmDataSharingPolicy.SafeLocalDirectory(directory))
                throw new InvalidDataException("Fast shared folder cannot traverse a symbolic link.");
            Directory.CreateDirectory(directory);
            if (!VmDataSharingPolicy.SafeLocalDirectory(directory))
                throw new InvalidDataException("Fast shared folder cannot traverse a symbolic link.");
            var safePath = VmHostSafety.QemuQuotedPath(directory);
            return $"-fsdev local,security_model=mapped-xattr,id=fsdev0,path=\"{safePath}\" -device virtio-9p-pci,id=fs0,fsdev=fsdev0,mount_tag=telosshared ";
        }
        return string.Empty;
    }

    // --- Named Snapshots Parser ---
    public static List<VmSnapshotInfo> ParseSnapshots(string monitorOutput)
    {
        var list = new List<VmSnapshotInfo>();
        if (string.IsNullOrWhiteSpace(monitorOutput)) return list;
        foreach (var raw in monitorOutput.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            var line = raw.Trim();
            if (line.StartsWith("ID", StringComparison.OrdinalIgnoreCase) || line.StartsWith("--") || line.StartsWith("(qemu)"))
                continue;
            var parts = Regex.Split(line, @"\s+");
            if (parts.Length >= 5 && int.TryParse(parts[0], out _))
            {
                list.Add(new VmSnapshotInfo(parts[0], parts[1], parts[2], $"{parts[3]} {parts[4]}"));
            }
        }
        return list;
    }

    // --- Multi-Instance Thin Backing-File Clones ---
    public static string GetInstancesDir(VmConfig cfg)
    {
        var dir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "instances");
        Directory.CreateDirectory(dir);
        return dir;
    }

    public static List<VmInstanceInfo> ListInstances(VmConfig cfg)
    {
        var list = new List<VmInstanceInfo>();
        var dir = GetInstancesDir(cfg);
        int idx = 1;
        foreach (var f in Directory.GetFiles(dir, "*.qcow2").OrderBy(x => x))
        {
            var name = Path.GetFileNameWithoutExtension(f);
            long sz = 0;
            try { sz = new FileInfo(f).Length; } catch { }
            if (!IsSafeName(name) || name.Equals("default", StringComparison.OrdinalIgnoreCase)) continue;
            list.Add(new VmInstanceInfo(name, f, 5557 + idx * 10, 5907 + idx, 4447 + idx * 10, sz));
            idx++;
        }
        return list;
    }

    public static async Task<(bool Ok, string Message)> CreateThinCloneAsync(VmConfig cfg, string rawName)
    {
        if (!IsSafeName(rawName) || string.Equals(rawName.Trim(), "default", StringComparison.OrdinalIgnoreCase))
            return (false, "Choose a unique instance name containing letters, digits, hyphens or underscores; default is reserved.");
        var name = rawName.Trim();
        if (!string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase))
            return (false, "Create thin clones from the primary VM.");
        var baseDisk = StorageEngine.GetDiskPath(cfg);
        if (!File.Exists(baseDisk))
            return (false, "Create or boot the primary VM vault first before cloning.");

        var dest = Path.Combine(GetInstancesDir(cfg), $"{name}.qcow2");
        if (File.Exists(dest))
            return (false, $"Instance '{name}' already exists.");

        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        var psi = new ProcessStartInfo
        {
            FileName = qemuImg,
            CreateNoWindow = true,
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        };
        string temporary = VmHostSafety.TemporarySibling(dest, "qcow2");
        foreach (var a in new[] { "create", "-f", "qcow2", "-b", baseDisk, "-F", "qcow2", temporary })
            psi.ArgumentList.Add(a);

        try
        {
            using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
            var stats = StorageEngine.GetStats(cfg);
            if (!stats.MetadataVerified || stats.Encrypted || stats.HasExternalBacking)
                return (false, "Thin clones require a verified standalone unencrypted primary image.");
            using var p = Process.Start(psi);
            if (p == null) return (false, "Could not run qemu-img.");
            using var deadline = new CancellationTokenSource(TimeSpan.FromMinutes(2));
            var stdout = p.StandardOutput.ReadToEndAsync(deadline.Token);
            var stderr = p.StandardError.ReadToEndAsync(deadline.Token);
            try { await p.WaitForExitAsync(deadline.Token); }
            catch (OperationCanceledException)
            {
                try { if (!p.HasExited) p.Kill(true); } catch { }
                return (false, "Creating the thin clone timed out.");
            }
            _ = await stdout;
            var err = await stderr;
            if (p.ExitCode == 0 && File.Exists(temporary))
            {
                File.Move(temporary, dest, overwrite: false);
                return (true, $"Created thin clone '{name}' (backing file = primary vault, minimal disk space).");
            }
            return (false, string.IsNullOrWhiteSpace(err) ? "qemu-img clone failed." : err.Trim());
        }
        catch (Exception ex) { return (false, ex.Message); }
        finally { VmHostSafety.TryDelete(temporary); }
    }

    public static bool DeleteInstance(VmConfig cfg, string name)
    {
        if (!IsSafeName(name) || string.Equals(name.Trim(), "default", StringComparison.OrdinalIgnoreCase)) return false;
        var path = Path.Combine(GetInstancesDir(cfg), $"{name.Trim()}.qcow2");
        if (!File.Exists(path)) return false;
        try
        {
            using var lease = VmHostSafety.AcquireVaultLease(ConfigStore.ResolveDataRoot(cfg));
            File.Delete(path);
            VmHostSafety.TryDelete(Path.Combine(GetInstancesDir(cfg), name.Trim() + ".config.json"));
            return true;
        }
        catch { return false; }
    }

    public static void LaunchInstanceWindow(string name)
    {
        if (!IsSafeName(name)) return;
        var exe = Environment.ProcessPath ?? Path.Combine(ConfigStore.AppBaseDir, PlatformInfo.IsWindows ? "TelosAndroidVm.exe" : "TelosAndroidVm");
        var psi = new ProcessStartInfo { FileName = exe, UseShellExecute = false };
        psi.ArgumentList.Add("--instance");
        psi.ArgumentList.Add(name);
        Process.Start(psi);
    }

    // --- .apk Double-Click File Association & telos:// Deep Link Handler ---
    public static string RegisterApkAndUriAssociation()
    {
        var exe = Environment.ProcessPath ?? Path.Combine(ConfigStore.AppBaseDir, PlatformInfo.IsWindows ? "TelosAndroidVm.exe" : "TelosAndroidVm");
        try
        {
            if (PlatformInfo.IsLinux)
            {
                var appsDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "share", "applications");
                Directory.CreateDirectory(appsDir);
                var desktop = Path.Combine(appsDir, "telos-android-apk.desktop");
                var content =
                    "[Desktop Entry]\n" +
                    "Type=Application\n" +
                    "Name=Install in Telos Android VM\n" +
                    $"Exec=\"{exe}\" --install-apk %f\n" +
                    "Terminal=false\n" +
                    "NoDisplay=false\n" +
                    "MimeType=application/vnd.android.package-archive;x-scheme-handler/telos;\n";
                File.WriteAllText(desktop, content, Encoding.UTF8);
                RunQuiet("xdg-mime", new[] { "default", "telos-android-apk.desktop", "application/vnd.android.package-archive" });
                RunQuiet("xdg-mime", new[] { "default", "telos-android-apk.desktop", "x-scheme-handler/telos" });
                return "Registered Linux .apk double-click & telos:// URI handler.";
            }
            if (PlatformInfo.IsWindows)
            {
                var escExe = exe.Replace("'", "''");
                var ps =
                    "New-Item -Path 'HKCU:\\Software\\Classes\\.apk' -Force | Out-Null;" +
                    "Set-ItemProperty -Path 'HKCU:\\Software\\Classes\\.apk' -Name '(default)' -Value 'TelosAndroidVm.APK';" +
                    "New-Item -Path 'HKCU:\\Software\\Classes\\TelosAndroidVm.APK\\shell\\open\\command' -Force | Out-Null;" +
                    $"Set-ItemProperty -Path 'HKCU:\\Software\\Classes\\TelosAndroidVm.APK\\shell\\open\\command' -Name '(default)' -Value '\"{escExe}\" --install-apk \"%1\"';" +
                    "New-Item -Path 'HKCU:\\Software\\Classes\\telos' -Force | Out-Null;" +
                    "Set-ItemProperty -Path 'HKCU:\\Software\\Classes\\telos' -Name 'URL Protocol' -Value '';" +
                    "New-Item -Path 'HKCU:\\Software\\Classes\\telos\\shell\\open\\command' -Force | Out-Null;" +
                    $"Set-ItemProperty -Path 'HKCU:\\Software\\Classes\\telos\\shell\\open\\command' -Name '(default)' -Value '\"{escExe}\" --open-uri \"%1\"';";
                RunQuiet("powershell.exe", new[] { "-NoProfile", "-NonInteractive", "-Command", ps });
                return "Registered Windows HKCU .apk double-click & telos:// URI handler (no admin needed).";
            }
            return "macOS: declare CFBundleDocumentTypes/CFBundleURLTypes inside the .app bundle Info.plist (handled during DMG packaging).";
        }
        catch (Exception ex) { return $"Association failed: {ex.Message}"; }
    }

    private static void RunQuiet(string exe, IReadOnlyList<string> args)
    {
        try
        {
            var psi = new ProcessStartInfo { FileName = exe, CreateNoWindow = true, UseShellExecute = false };
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            p?.WaitForExit(10_000);
        }
        catch { }
    }
}
