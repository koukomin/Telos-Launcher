using System.IO;
using System.Security.Cryptography;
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
    public string? ProtectedPassphraseBase64 { get; set; }
    public string SharedFolderPath { get; set; } = string.Empty;
    public string CurrentAndroidId { get; set; } = "Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011";
    public string CurrentAndroidVersion { get; set; } = "16.9.7";
    public string CurrentAndroidSha256 { get; set; } = "735cb962ec6bd92b62eb82a812831a38d79a0dfdf12b7973d2d0f7ab001ba68e";
    public string? PreviousAndroidIso { get; set; }
    public string CurrentTelosVersion { get; set; } = "0.0.0";
    public bool CreateDesktopShortcut { get; set; } = true;
    public bool CreateStartMenuShortcut { get; set; } = true;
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

    public static string ResolveDataRoot(VmConfig? config = null)
    {
        if (IsPortableFlagPresent || string.Equals(config?.InstallMode, "portable", StringComparison.OrdinalIgnoreCase))
            return AppBaseDir;

        var localData = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "TelosAndroidVm");
        return localData;
    }

    public static string ConfigPath()
    {
        var portableCfg = Path.Combine(AppBaseDir, "config.json");
        if (IsPortableFlagPresent || File.Exists(portableCfg))
            return portableCfg;

        var installedCfg = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "TelosAndroidVm",
            "config.json");
        return File.Exists(installedCfg) ? installedCfg : portableCfg;
    }

    public static VmConfig Load()
    {
        try
        {
            var path = ConfigPath();
            if (File.Exists(path))
            {
                var json = File.ReadAllText(path);
                var cfg = JsonSerializer.Deserialize<VmConfig>(json, JsonOpts) ?? new VmConfig();
                EnsureDefaults(cfg);
                return cfg;
            }
        }
        catch
        {
            // Fall back to fresh defaults
        }

        var fresh = new VmConfig
        {
            InstallMode = IsPortableFlagPresent ? "portable" : "installed"
        };
        EnsureDefaults(fresh);
        return fresh;
    }

    public static void Save(VmConfig config)
    {
        EnsureDefaults(config);
        var root = ResolveDataRoot(config);
        Directory.CreateDirectory(root);
        var path = Path.Combine(root, "config.json");
        var tmp = path + ".tmp";
        File.WriteAllText(tmp, JsonSerializer.Serialize(config, JsonOpts), Encoding.UTF8);
        File.Move(tmp, path, overwrite: true);
    }

    private static void EnsureDefaults(VmConfig cfg)
    {
        if (cfg.DiskSizeGb < 8) cfg.DiskSizeGb = 64;
        if (cfg.RamMb < 2048) cfg.RamMb = 4096;
        if (cfg.CpuCores < 1) cfg.CpuCores = Math.Clamp(Environment.ProcessorCount / 2, 2, 6);
        if (cfg.AdbPort < 1024 || cfg.AdbPort > 65535) cfg.AdbPort = 5557;
        if (string.IsNullOrWhiteSpace(cfg.SharedFolderPath))
        {
            var root = ResolveDataRoot(cfg);
            cfg.SharedFolderPath = Path.Combine(root, "TelosShared");
        }
    }

    public static string? ProtectPassphrase(string plain)
    {
        if (string.IsNullOrEmpty(plain)) return null;
        var bytes = Encoding.UTF8.GetBytes(plain);
        var protectedBytes = ProtectedData.Protect(bytes, null, DataProtectionScope.CurrentUser);
        return Convert.ToBase64String(protectedBytes);
    }

    public static string? UnprotectPassphrase(string? base64)
    {
        if (string.IsNullOrWhiteSpace(base64)) return null;
        try
        {
            var protectedBytes = Convert.FromBase64String(base64);
            var bytes = ProtectedData.Unprotect(protectedBytes, null, DataProtectionScope.CurrentUser);
            return Encoding.UTF8.GetString(bytes);
        }
        catch
        {
            return null;
        }
    }
}
