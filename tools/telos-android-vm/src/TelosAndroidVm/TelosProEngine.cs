using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace Telos.AndroidVm;

public sealed record ApkPreflightReport(
    string FilePath,
    string FileName,
    long SizeBytes,
    string Sha256Short,
    IReadOnlyList<string> Abis,
    bool HasArmOnly,
    bool HasX86Support,
    bool IsValidArchive,
    IReadOnlyList<string> SensitivePermissions,
    IReadOnlyList<string> Warnings)
{
    public string ToSummaryLine()
    {
        if (!IsValidArchive)
            return $"[Pre-Flight] {FileName}: invalid APK archive.";
        var abiText = Abis.Count == 0 ? "universal/DEX" : string.Join(",", Abis);
        var mb = SizeBytes / (1024.0 * 1024.0);
        var warnText = Warnings.Count == 0 ? "clean" : string.Join(" | ", Warnings);
        return $"[Pre-Flight] {FileName} ({mb:F1} MB, sha256:{Sha256Short}…, ABI:{abiText}) — {warnText}";
    }
}

/// <summary>
/// Fast pure-C# APK pre-flight scanner (ABI check, SHA-256, sensitive permission strings) before push.
/// </summary>
public static class ApkPreflightScanner
{
    private static readonly string[] WatchedPermissions =
    [
        "BIND_ACCESSIBILITY_SERVICE",
        "SYSTEM_ALERT_WINDOW",
        "READ_SMS",
        "RECEIVE_SMS",
        "REQUEST_INSTALL_PACKAGES",
        "BIND_DEVICE_ADMIN",
        "WRITE_SETTINGS",
        "READ_CALL_LOG"
    ];

    public static ApkPreflightReport Inspect(string apkPath)
    {
        var name = Path.GetFileName(apkPath);
        if (string.IsNullOrWhiteSpace(apkPath) || !File.Exists(apkPath))
        {
            return new ApkPreflightReport(apkPath, name, 0, "?", [], false, false, false, [], ["File not found."]);
        }

        var info = new FileInfo(apkPath);
        var shaShort = ComputeSha256Prefix(apkPath);
        var abis = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var permissions = new List<string>();
        var warnings = new List<string>();
        var hasManifest = false;

        try
        {
            using var zip = ZipFile.OpenRead(apkPath);
            foreach (var entry in zip.Entries)
            {
                var full = entry.FullName.Replace('\\', '/');
                if (string.Equals(full, "AndroidManifest.xml", StringComparison.OrdinalIgnoreCase))
                {
                    hasManifest = true;
                    if (entry.Length is > 0 and <= 2 * 1024 * 1024)
                    {
                        using var s = entry.Open();
                        using var ms = new MemoryStream((int)Math.Min(entry.Length, 512 * 1024));
                        s.CopyTo(ms);
                        var bytes = ms.ToArray();
                        var ascii = Encoding.ASCII.GetString(bytes);
                        var utf16 = Encoding.Unicode.GetString(bytes);
                        foreach (var perm in WatchedPermissions)
                        {
                            if (ascii.Contains(perm, StringComparison.OrdinalIgnoreCase) ||
                                utf16.Contains(perm, StringComparison.OrdinalIgnoreCase))
                            {
                                permissions.Add(perm);
                            }
                        }
                    }
                }
                else if (full.StartsWith("lib/", StringComparison.OrdinalIgnoreCase))
                {
                    var parts = full.Split('/', StringSplitOptions.RemoveEmptyEntries);
                    if (parts.Length >= 3)
                        abis.Add(parts[1]);
                }
            }
        }
        catch
        {
            return new ApkPreflightReport(apkPath, name, info.Length, shaShort, [], false, false, false, [], ["Corrupt or unreadable ZIP/APK."]);
        }

        if (!hasManifest)
            warnings.Add("Missing AndroidManifest.xml");

        var abiList = abis.OrderBy(a => a, StringComparer.OrdinalIgnoreCase).ToList();
        var hasX86 = abiList.Any(a => a.StartsWith("x86", StringComparison.OrdinalIgnoreCase));
        var hasArm = abiList.Any(a => a.StartsWith("arm", StringComparison.OrdinalIgnoreCase));
        var armOnly = hasArm && !hasX86;

        if (armOnly && !PlatformInfo.IsArm64)
            warnings.Add("ARM-only native libs (needs libhoudini/libndk translation)");
        if (permissions.Count > 0)
            warnings.Add($"Sensitive perms: {string.Join(", ", permissions)}");

        return new ApkPreflightReport(apkPath, name, info.Length, shaShort, abiList, armOnly, hasX86, hasManifest, permissions, warnings);
    }

    private static string ComputeSha256Prefix(string filePath)
    {
        try
        {
            using var fs = File.OpenRead(filePath);
            using var sha = SHA256.Create();
            return Convert.ToHexString(sha.ComputeHash(fs))[..12].ToLowerInvariant();
        }
        catch
        {
            return "err";
        }
    }
}

/// <summary>
/// Manages disposable qcow2 backing-file overlays so Incognito sessions leave zero trace on exit.
/// </summary>
public static class IncognitoSession
{
    public static async Task<string?> CreateOverlayAsync(VmConfig cfg, CancellationToken ct = default)
    {
        var baseDisk = StorageEngine.GetDiskPath(cfg);
        if (!File.Exists(baseDisk))
            return null;

        var tmpDir = Path.Combine(Path.GetTempPath(), "telos-incognito");
        Directory.CreateDirectory(tmpDir);
        var overlayPath = Path.Combine(tmpDir, $"session-{DateTime.UtcNow:yyyyMMddHHmmss}-{Guid.NewGuid():N}.qcow2");

        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = qemuImg,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
                CreateNoWindow = true
            };
            psi.ArgumentList.Add("create");
            psi.ArgumentList.Add("-f");
            psi.ArgumentList.Add("qcow2");
            psi.ArgumentList.Add("-b");
            psi.ArgumentList.Add(baseDisk);
            psi.ArgumentList.Add("-F");
            psi.ArgumentList.Add("qcow2");
            psi.ArgumentList.Add(overlayPath);

            using var proc = Process.Start(psi);
            if (proc is null) return null;
            await proc.WaitForExitAsync(ct);
            return proc.ExitCode == 0 && File.Exists(overlayPath) ? overlayPath : null;
        }
        catch
        {
            return null;
        }
    }

    public static void CleanupOverlay(string? overlayPath)
    {
        if (string.IsNullOrWhiteSpace(overlayPath)) return;
        try
        {
            var tmpRoot = Path.GetFullPath(Path.Combine(Path.GetTempPath(), "telos-incognito"));
            var full = Path.GetFullPath(overlayPath);
            if (full.StartsWith(tmpRoot, StringComparison.OrdinalIgnoreCase) && File.Exists(full))
                File.Delete(full);
        }
        catch { }
    }
}

public sealed record HostPowerStatus(bool OnBattery, int Percent, string Detail);

/// <summary>
/// Cross-platform laptop battery & AC probe for automatic performance/efficiency switching.
/// </summary>
public static class LaptopAutoPilot
{
    [StructLayout(LayoutKind.Sequential)]
    private struct SystemPowerStatus
    {
        public byte ACLineStatus;
        public byte BatteryFlag;
        public byte BatteryLifePercent;
        public byte SystemStatusFlag;
        public uint BatteryLifeTime;
        public uint BatteryFullLifeTime;
    }

    [DllImport("kernel32.dll")]
    private static extern bool GetSystemPowerStatus(out SystemPowerStatus status);

    public static HostPowerStatus Probe()
    {
        try
        {
            if (PlatformInfo.IsWindows)
            {
                if (GetSystemPowerStatus(out var s))
                {
                    var hasBattery = (s.BatteryFlag & 128) == 0 && s.BatteryLifePercent <= 100;
                    if (!hasBattery) return new HostPowerStatus(false, 100, "AC desktop");
                    var onBatt = s.ACLineStatus == 0;
                    return new HostPowerStatus(onBatt, s.BatteryLifePercent, onBatt ? $"Battery {s.BatteryLifePercent}%" : $"AC {s.BatteryLifePercent}%");
                }
            }
            else if (PlatformInfo.IsLinux)
            {
                const string baseDir = "/sys/class/power_supply";
                if (Directory.Exists(baseDir))
                {
                    var acOnline = true;
                    var hasBatt = false;
                    var pct = 100;

                    foreach (var dir in Directory.GetDirectories(baseDir))
                    {
                        var typePath = Path.Combine(dir, "type");
                        if (!File.Exists(typePath)) continue;
                        var type = File.ReadAllText(typePath).Trim();
                        if (string.Equals(type, "Mains", StringComparison.OrdinalIgnoreCase))
                        {
                            var onlinePath = Path.Combine(dir, "online");
                            if (File.Exists(onlinePath))
                                acOnline = File.ReadAllText(onlinePath).Trim() == "1";
                        }
                        else if (string.Equals(type, "Battery", StringComparison.OrdinalIgnoreCase))
                        {
                            var capPath = Path.Combine(dir, "capacity");
                            if (File.Exists(capPath) && int.TryParse(File.ReadAllText(capPath).Trim(), out var parsed))
                            {
                                hasBatt = true;
                                pct = Math.Clamp(parsed, 0, 100);
                            }
                        }
                    }

                    if (!hasBatt) return new HostPowerStatus(false, 100, "AC desktop");
                    var onBatt = !acOnline;
                    return new HostPowerStatus(onBatt, pct, onBatt ? $"Battery {pct}%" : $"AC {pct}%");
                }
            }
            else if (PlatformInfo.IsMacOS)
            {
                var psi = new ProcessStartInfo
                {
                    FileName = "/usr/bin/pmset",
                    RedirectStandardOutput = true,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                psi.ArgumentList.Add("-g");
                psi.ArgumentList.Add("batt");
                using var proc = Process.Start(psi);
                if (proc is not null)
                {
                    var output = proc.StandardOutput.ReadToEnd();
                    proc.WaitForExit(1500);
                    var onBatt = output.Contains("Battery Power", StringComparison.OrdinalIgnoreCase);
                    var m = Regex.Match(output, @"(\d{1,3})%");
                    var pct = m.Success && int.TryParse(m.Groups[1].Value, out var p) ? Math.Clamp(p, 0, 100) : 100;
                    var hasBatt = output.Contains("InternalBattery", StringComparison.OrdinalIgnoreCase);
                    if (!hasBatt) return new HostPowerStatus(false, 100, "AC desktop");
                    return new HostPowerStatus(onBatt, pct, onBatt ? $"Battery {pct}%" : $"AC {pct}%");
                }
            }
        }
        catch { }

        return new HostPowerStatus(false, 100, "AC");
    }
}

public sealed class AppAutoProfile
{
    public string PackageName { get; set; } = string.Empty;
    public string Label { get; set; } = string.Empty;
    public int DisplayPresetIndex { get; set; } = 0; // 0 = unchanged
    public int RefreshHz { get; set; } = 0;          // 0 = unchanged, 60/90/120/144
    public bool? EnableKeymapper { get; set; } = null;
    public string DnsMode { get; set; } = string.Empty;
}

public static class AutoProfileStore
{
    private static string FilePath(VmConfig cfg) => Path.Combine(ConfigStore.ResolveDataRoot(cfg), "app-profiles.json");

    public static List<AppAutoProfile> Load(VmConfig cfg)
    {
        try
        {
            var path = FilePath(cfg);
            if (File.Exists(path))
                return JsonSerializer.Deserialize<List<AppAutoProfile>>(File.ReadAllText(path)) ?? [];
        }
        catch { }
        return [];
    }

    public static void Save(VmConfig cfg, IEnumerable<AppAutoProfile> profiles)
    {
        try
        {
            var root = ConfigStore.ResolveDataRoot(cfg);
            Directory.CreateDirectory(root);
            File.WriteAllText(FilePath(cfg), JsonSerializer.Serialize(profiles.ToList(), new JsonSerializerOptions { WriteIndented = true }));
        }
        catch { }
    }

    public static bool IsValidPackage(string? pkg) =>
        !string.IsNullOrWhiteSpace(pkg) &&
        Regex.IsMatch(pkg.Trim(), @"^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$");
}

public sealed class TelosBrainSyncPayload
{
    public int SchemaVersion { get; set; } = 1;
    public string ExportedUtc { get; set; } = DateTime.UtcNow.ToString("O");
    public string Language { get; set; } = "auto";
    public string AndroidVariant { get; set; } = "foss";
    public string IconPriority { get; set; } = "telos-first";
    public string PrivateDnsMode { get; set; } = "off";
    public string CustomPrivateDnsHost { get; set; } = string.Empty;
    public string PerformanceProfile { get; set; } = "gaming";
    public List<AppAutoProfile> AppProfiles { get; set; } = [];
}

/// <summary>
/// Exports and imports Telos Unified Brain settings across Phone, VM, and Linux DE via TelosShared/Sync.
/// </summary>
public static class TelosBrainSync
{
    public static string GetSyncFilePath(VmConfig cfg)
    {
        var dir = Path.Combine(cfg.SharedFolderPath, "Sync");
        Directory.CreateDirectory(dir);
        return Path.Combine(dir, "telos-brain-sync.json");
    }

    public static string Export(VmConfig cfg)
    {
        var path = GetSyncFilePath(cfg);
        var payload = new TelosBrainSyncPayload
        {
            SchemaVersion = 1,
            ExportedUtc = DateTime.UtcNow.ToString("O"),
            Language = cfg.Language,
            AndroidVariant = cfg.AndroidVariant,
            IconPriority = cfg.IconPriority,
            PrivateDnsMode = cfg.PrivateDnsMode,
            CustomPrivateDnsHost = cfg.CustomPrivateDnsHost,
            PerformanceProfile = cfg.PerformanceProfile,
            AppProfiles = AutoProfileStore.Load(cfg)
        };
        File.WriteAllText(path, JsonSerializer.Serialize(payload, new JsonSerializerOptions { WriteIndented = true }));
        return path;
    }

    public static (bool Ok, string Message) Import(VmConfig cfg)
    {
        var path = GetSyncFilePath(cfg);
        if (!File.Exists(path))
            return (false, $"No sync file found at {path}.");
        try
        {
            var payload = JsonSerializer.Deserialize<TelosBrainSyncPayload>(File.ReadAllText(path));
            if (payload is null) return (false, "Invalid sync JSON payload.");
            if (!string.IsNullOrWhiteSpace(payload.Language)) cfg.Language = payload.Language;
            if (!string.IsNullOrWhiteSpace(payload.AndroidVariant)) cfg.AndroidVariant = payload.AndroidVariant;
            if (!string.IsNullOrWhiteSpace(payload.IconPriority)) cfg.IconPriority = payload.IconPriority;
            if (!string.IsNullOrWhiteSpace(payload.PrivateDnsMode)) cfg.PrivateDnsMode = payload.PrivateDnsMode;
            cfg.CustomPrivateDnsHost = payload.CustomPrivateDnsHost ?? string.Empty;
            if (!string.IsNullOrWhiteSpace(payload.PerformanceProfile)) cfg.PerformanceProfile = payload.PerformanceProfile;
            if (payload.AppProfiles is { Count: > 0 })
                AutoProfileStore.Save(cfg, payload.AppProfiles.Where(p => AutoProfileStore.IsValidPackage(p.PackageName)));
            ConfigStore.Save(cfg);
            return (true, $"Imported Telos Brain Sync ({payload.AppProfiles?.Count ?? 0} app profiles).");
        }
        catch (Exception ex)
        {
            return (false, $"Sync import failed: {ex.Message}");
        }
    }
}

/// <summary>
/// Cross-platform full uninstall / data wipe helper matching the Windows Inno Setup prompt.
/// </summary>
public static class FullUninstallHelper
{
    public static (int RemovedItems, string Summary) WipeAllData(VmConfig cfg, bool includeSharedFolder)
    {
        var removed = 0;
        var dataRoot = ConfigStore.ResolveDataRoot(cfg);
        if (!string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Run the full wipe from the stopped primary instance.");
        using var lease = VmHostSafety.AcquireVaultLease(dataRoot);
        if (includeSharedFolder && !string.IsNullOrWhiteSpace(cfg.SharedFolderPath))
        {
            string shared = Path.TrimEndingDirectorySeparator(Path.GetFullPath(cfg.SharedFolderPath));
            string root = Path.TrimEndingDirectorySeparator(Path.GetFullPath(dataRoot));
            var comparison = OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal;
            bool IsOrContains(string parent, string child) => child.Equals(parent, comparison) ||
                child.StartsWith(Path.EndsInDirectorySeparator(parent) ? parent : parent + Path.DirectorySeparatorChar, comparison);
            var protectedFolders = new[] { Environment.SpecialFolder.UserProfile, Environment.SpecialFolder.Desktop,
                Environment.SpecialFolder.MyDocuments, Environment.SpecialFolder.MyPictures, Environment.SpecialFolder.MyMusic,
                Environment.SpecialFolder.MyVideos, Environment.SpecialFolder.System, Environment.SpecialFolder.Windows,
                Environment.SpecialFolder.ProgramFiles, Environment.SpecialFolder.ProgramFilesX86 };
            if (IsOrContains(shared, root) || protectedFolders.Select(Environment.GetFolderPath)
                .Where(x => !string.IsNullOrWhiteSpace(x)).Any(x => IsOrContains(shared, Path.GetFullPath(x))))
                throw new InvalidOperationException("The selected shared folder contains a data root or protected user/system folder. Wipe without shared files instead.");
            for (DirectoryInfo? directory = new(shared); directory != null && directory.Exists; directory = directory.Parent)
                if ((directory.Attributes & FileAttributes.ReparsePoint) != 0)
                    throw new InvalidOperationException("Shared folder is reached through a symbolic link. Wipe without shared files instead.");
        }

        try { removed += HostAppIntegration.RemoveAllShortcuts(); } catch { }

        if (PlatformInfo.IsWindows)
        {
            TryDeleteWindowsProtocolRegistry();
        }
        else if (PlatformInfo.IsLinux)
        {
            try
            {
                var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
                var desktopFile = Path.Combine(home, ".local", "share", "applications", "telos-android-apk.desktop");
                if (File.Exists(desktopFile)) { File.Delete(desktopFile); removed++; }
            }
            catch { }
        }

        string[] dirsToDelete =
        [
            Path.Combine(dataRoot, "vault"),
            Path.Combine(dataRoot, "instances"),
            Path.Combine(dataRoot, "images"),
            Path.Combine(dataRoot, "app-icons"),
            Path.Combine(dataRoot, "updates"),
            Path.Combine(dataRoot, "recordings"),
            Path.Combine(dataRoot, "screenshots")
        ];

        foreach (var dir in dirsToDelete)
        {
            try
            {
                if (Directory.Exists(dir)) { Directory.Delete(dir, recursive: true); removed++; }
            }
            catch { }
        }

        if (includeSharedFolder)
        {
            try
            {
                if (!string.IsNullOrWhiteSpace(cfg.SharedFolderPath) && Directory.Exists(cfg.SharedFolderPath))
                {
                    Directory.Delete(cfg.SharedFolderPath, recursive: true);
                    removed++;
                }
            }
            catch { }
        }

        string[] filesToDelete =
        [
            Path.Combine(dataRoot, "config.json"),
            Path.Combine(dataRoot, "app-profiles.json"),
            Path.Combine(dataRoot, "notifications.json"),
            Path.Combine(dataRoot, "adb-keys")
        ];

        foreach (var file in filesToDelete)
        {
            try
            {
                if (File.Exists(file)) { File.Delete(file); removed++; }
            }
            catch { }
        }

        return (removed, $"Removed {removed} data folders/files, shortcuts, and OS handlers.");
    }

    private static void TryDeleteWindowsProtocolRegistry()
    {
        try
        {
            string[] keys =
            [
                @"HKCU\Software\Classes\.apk",
                @"HKCU\Software\Classes\TelosAndroidVm.APK",
                @"HKCU\Software\Classes\telos"
            ];
            foreach (var key in keys)
            {
                var psi = new ProcessStartInfo
                {
                    FileName = "reg.exe",
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                psi.ArgumentList.Add("delete");
                psi.ArgumentList.Add(key);
                psi.ArgumentList.Add("/f");
                using var proc = Process.Start(psi);
                proc?.WaitForExit(1500);
            }
        }
        catch { }
    }
}
