using System.IO;
using System.Text;
using System.Text.Json;

namespace Telos.AndroidVm;

public sealed class VmConfig
{
    public bool SetupCompleted { get; set; } = false;
    public string InstallMode { get; set; } = "portable"; // "portable" | "installed"
    public int DiskSizeGb { get; set; } = 64;
    public int RamMb { get; set; } = 4096;
    public int CpuCores { get; set; } = 4;
    public int AdbPort { get; set; } = 5557;
    public bool AutoUpdateTelos { get; set; } = true;
    public bool AutoUpdateAndroid { get; set; } = true;
    public string AndroidChannel { get; set; } = "stable"; // "stable" | "beta"
    public bool VaultEncrypted { get; set; } = true;
    public string? StoredSecretRef { get; set; }
    public string SharedFolderPath { get; set; } = string.Empty;
    public string CurrentAndroidId { get; set; } = string.Empty;
    public string CurrentAndroidVersion { get; set; } = "—";
    public string CurrentAndroidSha256 { get; set; } = string.Empty;
    public string? CustomAndroidImagePath { get; set; }
    public string? PreviousAndroidImage { get; set; }
    public string CurrentTelosVersion { get; set; } = "0.0.0";
    public bool CreateDesktopShortcut { get; set; } = true;
    public bool CreateAppMenuShortcut { get; set; } = true;

    // Embedded VMware-style Display, Fullscreen Toolbar & Localization
    public string Language { get; set; } = "auto"; // "auto" | "en" | "el" | ...
    public int VncPort { get; set; } = 5907;
    public int MonitorPort { get; set; } = 4447;
    public string FullscreenToolbarPosition { get; set; } = "bottom"; // "bottom" (default) | "top"
    public bool FullscreenToolbarAutoHide { get; set; } = true;
    public bool AutoSwitchToDisplayOnStart { get; set; } = true;
    public bool BootFromInstalledDiskOnly { get; set; } = false;

    // Android Flavor (FOSS / GApps), Zero-Install Base Image, microG & Root
    public string AndroidVariant { get; set; } = "foss"; // "foss" | "gapps" | "microg"
    public bool PreferPrebuiltBaseImage { get; set; } = true;
    public bool EnableMicroG { get; set; } = false;
    public bool AutoUpdateMicroG { get; set; } = true;
    public string CurrentMicroGVersion { get; set; } = "—";
    public bool EnableRoot { get; set; } = false;
    public string RootProvider { get; set; } = "magisk"; // "magisk" | "kernelsu"
    public bool AutoUpdateRoot { get; set; } = true;
    public string CurrentRootVersion { get; set; } = "—";

    // Waydroid-style Host App Shortcuts, Windowed Mode, USB Passthrough (Camera) & Gaming Boost
    public bool EnableHostAppShortcuts { get; set; } = false;
    public bool WindowedAppMode { get; set; } = true;
    public string IconPriority { get; set; } = "telos-first"; // "telos-first" | "pack-first" | "default-only"
    public string? HostIconPackPath { get; set; }
    public bool EnableAudio { get; set; } = true;
    public bool EnableGpuAcceleration { get; set; } = true;
    public string PerformanceProfile { get; set; } = "gaming"; // "balanced" | "gaming" | "low-ram"
    public List<string> UsbPassthroughDevices { get; set; } = new(); // ["vid:pid"]
}

public static class ConfigStore
{
    private static readonly JsonSerializerOptions JsonOpts = new()
    {
        WriteIndented = true,
        PropertyNameCaseInsensitive = true
    };

    public static string AppBaseDir => AppContext.BaseDirectory.TrimEnd(Path.DirectorySeparatorChar);

    public static bool IsPortableFlagPresent => File.Exists(Path.Combine(AppBaseDir, "portable.flag"));

    public static string DefaultInstalledDataRoot()
    {
        if (PlatformInfo.IsWindows)
            return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "TelosAndroidVm");
        if (PlatformInfo.IsMacOS)
            return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Library", "Application Support", "TelosAndroidVm");
        var xdg = Environment.GetEnvironmentVariable("XDG_DATA_HOME");
        var baseDir = !string.IsNullOrWhiteSpace(xdg)
            ? xdg
            : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "share");
        return Path.Combine(baseDir, "TelosAndroidVm");
    }

    public static string ResolveDataRoot(VmConfig? config = null) =>
        IsPortableFlagPresent || string.Equals(config?.InstallMode, "portable", StringComparison.OrdinalIgnoreCase)
            ? AppBaseDir
            : DefaultInstalledDataRoot();

    public static string ConfigPath()
    {
        var portable = Path.Combine(AppBaseDir, "config.json");
        if (IsPortableFlagPresent || File.Exists(portable)) return portable;
        var installed = Path.Combine(DefaultInstalledDataRoot(), "config.json");
        return File.Exists(installed) ? installed : portable;
    }

    public static VmConfig Load()
    {
        try
        {
            var path = ConfigPath();
            if (File.Exists(path))
            {
                var cfg = JsonSerializer.Deserialize<VmConfig>(File.ReadAllText(path), JsonOpts) ?? new VmConfig();
                EnsureDefaults(cfg);
                return cfg;
            }
        }
        catch { }

        var fresh = new VmConfig
        {
            InstallMode = IsPortableFlagPresent ? "portable" : "installed"
        };
        EnsureDefaults(fresh);
        return fresh;
    }

    public static void Save(VmConfig cfg)
    {
        EnsureDefaults(cfg);
        var root = ResolveDataRoot(cfg);
        Directory.CreateDirectory(root);
        var path = Path.Combine(root, "config.json");
        var tmp = path + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(cfg, JsonOpts), Encoding.UTF8);
        File.Move(tmp, path, overwrite: true);
    }

    private static void EnsureDefaults(VmConfig cfg)
    {
        if (cfg.DiskSizeGb < 8) cfg.DiskSizeGb = 64;
        if (cfg.RamMb < 2048) cfg.RamMb = 4096;
        if (cfg.CpuCores < 1) cfg.CpuCores = Math.Clamp(Environment.ProcessorCount / 2, 2, 6);
        if (cfg.AdbPort < 1024 || cfg.AdbPort > 65535) cfg.AdbPort = 5557;
        if (cfg.VncPort < 5900 || cfg.VncPort > 5999) cfg.VncPort = 5907;
        if (cfg.MonitorPort < 1024 || cfg.MonitorPort > 65535) cfg.MonitorPort = 4447;
        if (string.IsNullOrWhiteSpace(cfg.Language)) cfg.Language = "auto";
        if (!string.Equals(cfg.FullscreenToolbarPosition, "top", StringComparison.OrdinalIgnoreCase))
            cfg.FullscreenToolbarPosition = "bottom";
        if (cfg.AndroidVariant is not ("foss" or "gapps" or "microg"))
            cfg.AndroidVariant = "foss";
        if (cfg.RootProvider is not ("magisk" or "kernelsu"))
            cfg.RootProvider = "magisk";
        if (cfg.PerformanceProfile is not ("balanced" or "gaming" or "low-ram"))
            cfg.PerformanceProfile = "gaming";
        if (cfg.IconPriority is not ("telos-first" or "pack-first" or "default-only"))
            cfg.IconPriority = "telos-first";
        cfg.UsbPassthroughDevices ??= new List<string>();
        if (string.IsNullOrWhiteSpace(cfg.CurrentAndroidId))
        {
            if (PlatformInfo.IsArm64)
            {
                cfg.CurrentAndroidId = "lineage-22-virtio-arm64";
                cfg.CurrentAndroidVersion = "22.2 (ARM64)";
            }
            else
            {
                cfg.CurrentAndroidId = "Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011";
                cfg.CurrentAndroidVersion = "16.9.7";
                cfg.CurrentAndroidSha256 = "735cb962ec6bd92b62eb82a812831a38d79a0dfdf12b7973d2d0f7ab001ba68e";
            }
        }
        if (string.IsNullOrWhiteSpace(cfg.SharedFolderPath))
            cfg.SharedFolderPath = Path.Combine(ResolveDataRoot(cfg), "TelosShared");
    }
}
