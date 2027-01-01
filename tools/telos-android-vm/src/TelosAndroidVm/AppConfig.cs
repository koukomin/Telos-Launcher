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
    public string? PreviousAndroidId { get; set; }
    public string? PreviousAndroidVersion { get; set; }
    public string? PreviousAndroidSha256 { get; set; }
    // Last version confirmed by the running guest, never merely a download.
    public string CurrentTelosVersion { get; set; } = "0.0.0";
    // Old host builds wrote this version when the download completed. Require
    // an actual guest query before displaying it as installed after migration.
    public bool CurrentTelosVersionConfirmed { get; set; }
    // Explicit manual download while stopped: install this verified cache entry
    // on a later boot even when automatic updates are disabled.
    public string? PendingTelosVersion { get; set; }
    public string? PendingTelosSha256 { get; set; }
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

    // Pro Studio & All-18 Tweaks (GPU/Audio/Tray/Eco/Clipboard/Notifications/DNS/Spoof/ARM/Backup/Keymap)
    public string GpuBackend { get; set; } = "auto"; // "auto" | "virtio-2d" | "virgl" | "venus"
    public string AudioBackend { get; set; } = "auto"; // "auto" | "pipewire" | "pa" | "alsa" | "dsound" | "coreaudio" | "none"
    public bool EnableMicPassthrough { get; set; } = false;
    public bool MinimizeToTrayOnClose { get; set; } = true;
    public bool EcoModeEnabled { get; set; } = false;
    public bool UseFastSharedFolder { get; set; } = false;
    public bool EnableClipboardSync { get; set; } = false;
    public bool EnableSharedBridge { get; set; } = false;
    // Versioned, per-feature confirmation. Missing markers on old profiles
    // retain the requested preference but cannot authorize data transfer.
    public int SharingConsentVersion { get; set; }
    public bool? ClipboardSendConsent { get; set; }
    public bool? ClipboardReceiveConsent { get; set; }
    public bool? NotificationForwardingConsent { get; set; }
    public bool? SharedBridgeConsent { get; set; }
    public bool? FastSharedFolderConsent { get; set; }
    public bool EnableNotificationForwarding { get; set; } = false;
    public bool EnableArmTranslation { get; set; } = true;
    public string DeviceSpoofProfile { get; set; } = "default"; // "default" | "pixel9" | "rog8" | "tabs9"
    public string PrivateDnsMode { get; set; } = "off"; // "off" | "adguard" | "cloudflare" | "custom"
    public string CustomPrivateDnsHost { get; set; } = string.Empty;
    public bool EnableKeymapper { get; set; } = false;
    public int DisplayRefreshHz { get; set; } = 60; // 60 | 90 | 120 | 144
    public int AutoBackupIntervalHours { get; set; } = 0; // 0 = disabled, 24 = daily, 168 = weekly
    public string ActiveInstanceName { get; set; } = "default";

    // Portable Auto-Tune (Default ON), Warm-Boot, Incognito, Battery Auto-Pilot & Safety Snapshots
    public bool PortableAutoTune { get; set; } = true;
    public string LastHostFingerprint { get; set; } = string.Empty;
    public bool WarmBootEnabled { get; set; } = false; // legacy preference retained, runtime temporarily cold-only
    public bool IncognitoMode { get; set; } = false;
    public bool LaptopAutoPilot { get; set; } = true;
    public bool EnableAppAutoProfiles { get; set; } = true;
    public bool AutoSafetySnapshotBeforeUpdate { get; set; } = false; // legacy preference retained, no automatic RAM snapshots

    // Ultimate Speed & Next-Gen Features
    public bool EnableVncZlib { get; set; } = true;
    public bool EnableZeroCopyMemfd { get; set; } = false;
    public bool AutoGuestTrimOnStop { get; set; } = true;
    public bool AutoBidirectionalClipboard { get; set; } = false;
    public bool EnableBalloonReclaim { get; set; } = true;
    public bool ShowLivePerfHud { get; set; } = false;
    public string NetworkThrottleProfile { get; set; } = "unlimited"; // Internet, restricted or offline; old 4g/3g aliases are retained
    public bool InputSyncBroadcast { get; set; } = false;

    // Perfection Pack
    public bool DynamicAutoResize { get; set; } = false;
    public string VncScaleQuality { get; set; } = "high"; // "high" | "balanced" | "fast"
    public bool PrivacyShutterActive { get; set; } = false;
    public bool AutoMuteOnHostCall { get; set; } = false;
    public bool GamepadBridgeEnabled { get; set; } = false;
    public bool VpnKillSwitchEnabled { get; set; } = false; // Legacy saved isolation request, not VPN-aware lockdown.
    public string GuestHttpProxy { get; set; } = string.Empty;
}

public static class ConfigStore
{
    private static readonly object SaveGate = new();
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

    public static void BeginSharingConsentReview(VmConfig config)
    {
        if (config.SharingConsentVersion == VmDataSharingPolicy.ConsentVersion) return;
        ClearSharingConfirmations(config);
        config.SharingConsentVersion = VmDataSharingPolicy.ConsentVersion;
    }

    internal static void ClearSharingConfirmations(VmConfig config)
    {
        config.SharingConsentVersion = 0;
        config.ClipboardSendConsent = null;
        config.ClipboardReceiveConsent = null;
        config.NotificationForwardingConsent = null;
        config.SharedBridgeConsent = null;
        config.FastSharedFolderConsent = null;
    }

    internal static void ResetSharingForNewInstance(VmConfig config)
    {
        config.EnableClipboardSync = false;
        config.AutoBidirectionalClipboard = false;
        config.EnableNotificationForwarding = false;
        config.EnableSharedBridge = false;
        config.UseFastSharedFolder = false;
        ClearSharingConfirmations(config);
    }

    public static string ConfigPath()
    {
        var portable = Path.Combine(AppBaseDir, "config.json");
        if (IsPortableFlagPresent) return portable;
        var installed = Path.Combine(DefaultInstalledDataRoot(), "config.json");
        return File.Exists(installed) ? installed : portable;
    }

    public static VmConfig Load(string? instanceName = null)
    {
        VmConfig cfg;
        try
        {
            var path = ConfigPath();
            cfg = File.Exists(path)
                ? JsonSerializer.Deserialize<VmConfig>(File.ReadAllText(path), JsonOpts) ?? new VmConfig()
                : new VmConfig { InstallMode = IsPortableFlagPresent ? "portable" : "installed" };
        }
        catch
        {
            // Preserve the unreadable file: it may hold the only StoredSecretRef
            // for the encrypted vault, and the next Save would overwrite it.
            try
            {
                var path = ConfigPath();
                var backup = path + ".corrupt";
                if (File.Exists(path) && !File.Exists(backup)) File.Copy(path, backup);
            }
            catch { }
            cfg = new VmConfig { InstallMode = IsPortableFlagPresent ? "portable" : "installed" };
        }
        EnsureDefaults(cfg);

        // Old releases persisted the last clone's identity and ports into the
        // primary config. A normal launch must never open that clone by accident.
        if (!string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase))
        {
            cfg.ActiveInstanceName = "default";
            cfg.AdbPort = 5557; cfg.VncPort = 5907; cfg.MonitorPort = 4447;
            cfg.CurrentTelosVersionConfirmed = false;
        }
        if (string.IsNullOrWhiteSpace(instanceName) || instanceName.Equals("default", StringComparison.OrdinalIgnoreCase))
            return cfg;
        if (!VmInstanceManager.IsSafeName(instanceName))
            throw new InvalidDataException("Invalid VM instance name.");
        var instance = VmInstanceManager.ListInstances(cfg).FirstOrDefault(i =>
            i.Name.Equals(instanceName.Trim(), OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal))
            ?? throw new FileNotFoundException("The selected VM instance no longer exists.");
        var instanceConfig = Path.Combine(VmInstanceManager.GetInstancesDir(cfg), instance.Name + ".config.json");
        var mode = cfg.InstallMode;
        if (File.Exists(instanceConfig))
        {
            cfg = JsonSerializer.Deserialize<VmConfig>(File.ReadAllText(instanceConfig), JsonOpts)
                ?? throw new InvalidDataException("The selected VM instance profile is invalid.");
        }
        else
        {
            cfg.AdbPort = instance.AdbPort; cfg.VncPort = instance.VncPort; cfg.MonitorPort = instance.MonitorPort;
            cfg.CurrentTelosVersionConfirmed = false;
            ResetSharingForNewInstance(cfg);
        }
        cfg.ActiveInstanceName = instance.Name;
        cfg.InstallMode = mode;
        cfg.VaultEncrypted = false;
        cfg.StoredSecretRef = null;
        EnsureDefaults(cfg);
        return cfg;
    }

    public static void Save(VmConfig cfg)
    {
        lock (SaveGate)
        {
            EnsureDefaults(cfg);
            var root = ResolveDataRoot(cfg);
            Directory.CreateDirectory(root);
            bool primary = string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase);
            if (!primary && !VmInstanceManager.IsSafeName(cfg.ActiveInstanceName))
                throw new InvalidDataException("Invalid VM instance name.");
            var path = primary ? Path.Combine(root, "config.json") :
                Path.Combine(VmInstanceManager.GetInstancesDir(cfg), cfg.ActiveInstanceName + ".config.json");
            var tmp = VmHostSafety.TemporarySibling(path);
            try
            {
                using (var stream = new FileStream(tmp, FileMode.CreateNew, FileAccess.Write, FileShare.None))
                {
                    JsonSerializer.Serialize(stream, cfg, JsonOpts);
                    stream.Flush(true);
                }
                File.Move(tmp, path, overwrite: true);
            }
            finally { VmHostSafety.TryDelete(tmp); }
        }
    }

    public static bool IsDirectoryWritable(string dir)
    {
        try
        {
            if (string.IsNullOrWhiteSpace(dir)) return false;
            Directory.CreateDirectory(dir);
            var probe = Path.Combine(dir, $".telos-write-probe-{Guid.NewGuid():N}");
            File.WriteAllText(probe, "ok");
            File.Delete(probe);
            return true;
        }
        catch
        {
            return false;
        }
    }

    public static bool IsKnownProtectedLocation(string dir)
    {
        if (string.IsNullOrWhiteSpace(dir)) return false;
        var norm = dir.Replace('/', Path.DirectorySeparatorChar).TrimEnd(Path.DirectorySeparatorChar);
        if (PlatformInfo.IsWindows)
        {
            var pf = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
            var pf86 = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86);
            var win = Environment.GetFolderPath(Environment.SpecialFolder.Windows);
            return (!string.IsNullOrEmpty(pf) && norm.StartsWith(pf, StringComparison.OrdinalIgnoreCase))
                || (!string.IsNullOrEmpty(pf86) && norm.StartsWith(pf86, StringComparison.OrdinalIgnoreCase))
                || (!string.IsNullOrEmpty(win) && norm.StartsWith(win, StringComparison.OrdinalIgnoreCase));
        }
        if (PlatformInfo.IsMacOS)
        {
            return norm.StartsWith("/Applications", StringComparison.OrdinalIgnoreCase)
                || norm.StartsWith("/System", StringComparison.OrdinalIgnoreCase)
                || norm.Contains(".app/Contents", StringComparison.OrdinalIgnoreCase);
        }
        return norm.StartsWith("/usr/", StringComparison.Ordinal)
            || norm.StartsWith("/opt/", StringComparison.Ordinal)
            || norm.StartsWith("/bin", StringComparison.Ordinal)
            || norm.StartsWith("/tmp/.mount_", StringComparison.Ordinal); // AppImage read-only FUSE mount
    }

    public static (bool IsReadOnly, string Reason) CheckPortableWritability()
    {
        var dir = AppBaseDir;
        if (IsKnownProtectedLocation(dir))
            return (true, $"App folder ({dir}) is a protected system/bundle directory. Switch to Installed mode so data persists safely.");
        if (!IsDirectoryWritable(dir))
            return (true, $"App folder ({dir}) is read-only. Switch to Installed mode to avoid losing settings or crashing on save.");
        return (false, string.Empty);
    }

    private static void EnsureDefaults(VmConfig cfg)
    {
        if (cfg.DiskSizeGb < 8) cfg.DiskSizeGb = 64;
        if (cfg.DiskSizeGb > 512) cfg.DiskSizeGb = 512;
        if (cfg.RamMb < 2048) cfg.RamMb = 4096;
        if (cfg.RamMb > 32768) cfg.RamMb = 32768;
        if (cfg.CpuCores < 1) cfg.CpuCores = Math.Clamp(Environment.ProcessorCount / 2, 2, 6);
        if (cfg.CpuCores > Environment.ProcessorCount) cfg.CpuCores = Environment.ProcessorCount;
        (cfg.AdbPort, cfg.VncPort, cfg.MonitorPort) = VmHostSafety.NormalizeLoopbackPorts(cfg.AdbPort, cfg.VncPort, cfg.MonitorPort);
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
        if (cfg.GpuBackend is not ("auto" or "virtio-2d" or "virgl" or "venus"))
            cfg.GpuBackend = "auto";
        if (cfg.AudioBackend is not ("auto" or "pipewire" or "pa" or "alsa" or "dsound" or "coreaudio" or "none"))
            cfg.AudioBackend = "auto";
        if (cfg.DeviceSpoofProfile is not ("default" or "pixel9" or "rog8" or "tabs9"))
            cfg.DeviceSpoofProfile = "default";
        if (cfg.PrivateDnsMode is not ("off" or "adguard" or "cloudflare" or "custom"))
            cfg.PrivateDnsMode = "off";
        if (cfg.DisplayRefreshHz is not (60 or 90 or 120 or 144))
            cfg.DisplayRefreshHz = 60;
        if (cfg.AutoBackupIntervalHours < 0)
            cfg.AutoBackupIntervalHours = 0;
        cfg.ActiveInstanceName = VmInstanceManager.SanitizeName(cfg.ActiveInstanceName);
        cfg.CustomPrivateDnsHost ??= string.Empty;
        cfg.LastHostFingerprint ??= string.Empty;
        cfg.UsbPassthroughDevices ??= new List<string>();
        if (cfg.NetworkThrottleProfile is not ("unlimited" or "4g" or "3g" or "restricted" or "offline"))
            cfg.NetworkThrottleProfile = "restricted";
        if (cfg.VncScaleQuality is not ("high" or "balanced" or "fast"))
            cfg.VncScaleQuality = "high";
        cfg.GuestHttpProxy ??= string.Empty;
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
