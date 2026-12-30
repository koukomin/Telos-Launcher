using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.Json;

namespace Telos.AndroidVm;

public sealed class KeymapBinding
{
    public string Key { get; set; } = string.Empty; // e.g. "W", "A", "S", "D", "Space"
    public double NormX { get; set; } = 0.5;        // 0.0 - 1.0 of screen width
    public double NormY { get; set; } = 0.5;        // 0.0 - 1.0 of screen height
}

public sealed class MacroAction
{
    public int DelayMs { get; set; } = 250;
    public string Kind { get; set; } = "tap"; // "tap" | "key"
    public int X { get; set; }
    public int Y { get; set; }
    public int KeyCode { get; set; }
}

/// <summary>
/// Manages custom keyboard-to-touch keymaps, host gamepad detection, touch/key macro recording &amp; playback,
/// and automated encrypted vault backups.
/// </summary>
public static class InputAutomation
{
    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = true, PropertyNameCaseInsensitive = true };

    public static string GetKeymapsPath(VmConfig cfg) => Path.Combine(ConfigStore.ResolveDataRoot(cfg), "keymaps.json");
    public static string GetMacrosPath(VmConfig cfg) => Path.Combine(ConfigStore.ResolveDataRoot(cfg), "macros.json");

    public static List<KeymapBinding> DefaultKeymap() => new()
    {
        new KeymapBinding { Key = "W", NormX = 0.16, NormY = 0.65 },
        new KeymapBinding { Key = "A", NormX = 0.10, NormY = 0.74 },
        new KeymapBinding { Key = "S", NormX = 0.16, NormY = 0.83 },
        new KeymapBinding { Key = "D", NormX = 0.22, NormY = 0.74 },
        new KeymapBinding { Key = "Space", NormX = 0.85, NormY = 0.78 },
        new KeymapBinding { Key = "E", NormX = 0.80, NormY = 0.60 },
        new KeymapBinding { Key = "Q", NormX = 0.90, NormY = 0.60 },
    };

    public static List<KeymapBinding> LoadKeymaps(VmConfig cfg)
    {
        try
        {
            var p = GetKeymapsPath(cfg);
            if (File.Exists(p))
            {
                var list = JsonSerializer.Deserialize<List<KeymapBinding>>(File.ReadAllText(p), JsonOpts);
                if (list != null && list.Count > 0) return list;
            }
        }
        catch { }
        return DefaultKeymap();
    }

    public static void SaveKeymaps(VmConfig cfg, List<KeymapBinding> list)
    {
        var p = GetKeymapsPath(cfg);
        Directory.CreateDirectory(Path.GetDirectoryName(p)!);
        File.WriteAllText(p, JsonSerializer.Serialize(list, JsonOpts), Encoding.UTF8);
    }

    public static List<MacroAction> LoadMacro(VmConfig cfg)
    {
        try
        {
            var p = GetMacrosPath(cfg);
            if (File.Exists(p))
                return JsonSerializer.Deserialize<List<MacroAction>>(File.ReadAllText(p), JsonOpts) ?? new List<MacroAction>();
        }
        catch { }
        return new List<MacroAction>();
    }

    public static void SaveMacro(VmConfig cfg, List<MacroAction> actions)
    {
        var p = GetMacrosPath(cfg);
        Directory.CreateDirectory(Path.GetDirectoryName(p)!);
        File.WriteAllText(p, JsonSerializer.Serialize(actions, JsonOpts), Encoding.UTF8);
    }

    public static async Task PlayMacroAsync(string adb, int port, IReadOnlyList<MacroAction> actions, CancellationToken ct)
    {
        var serial = $"127.0.0.1:{port}";
        foreach (var act in actions)
        {
            if (ct.IsCancellationRequested) break;
            if (act.DelayMs > 0) await Task.Delay(Math.Clamp(act.DelayMs, 20, 15_000), ct);
            if (act.Kind == "key" && act.KeyCode > 0)
                await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "input", "keyevent", act.KeyCode.ToString() });
            else
                await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "input", "tap", Math.Max(0, act.X).ToString(), Math.Max(0, act.Y).ToString() });
        }
    }

    public static List<string> DetectGamepads()
    {
        var list = new List<string>();
        try
        {
            if (PlatformInfo.IsLinux && Directory.Exists("/dev/input"))
            {
                foreach (var js in Directory.GetFiles("/dev/input", "js*"))
                    list.Add($"Joystick: {js}");
            }
            else if (PlatformInfo.IsWindows)
            {
                var ps = "Get-PnpDevice -PresentOnly -Class HIDClass | Where-Object { $_.FriendlyName -match 'Controller|Gamepad|Joystick|Xbox|DualSense' } | ForEach-Object { $_.FriendlyName }";
                var psi = new ProcessStartInfo { FileName = "powershell.exe", CreateNoWindow = true, UseShellExecute = false, RedirectStandardOutput = true };
                foreach (var a in new[] { "-NoProfile", "-NonInteractive", "-Command", ps }) psi.ArgumentList.Add(a);
                using var p = Process.Start(psi);
                if (p != null)
                {
                    var outp = p.StandardOutput.ReadToEnd();
                    p.WaitForExit(5000);
                    foreach (var line in outp.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                        list.Add(line.Trim());
                }
            }
            else if (PlatformInfo.IsMacOS)
            {
                list.Add("macOS: connect USB/Bluetooth gamepad and attach via USB Passthrough if needed.");
            }
        }
        catch { }
        return list;
    }

    public static async Task<string?> RunScheduledBackupIfDueAsync(VmConfig cfg)
    {
        if (cfg.AutoBackupIntervalHours <= 0) return null;
        var src = StorageEngine.GetDiskPath(cfg);
        if (!File.Exists(src)) return null;

        var backupDir = Path.Combine(cfg.SharedFolderPath, "Backups");
        Directory.CreateDirectory(backupDir);
        var existing = Directory.GetFiles(backupDir, "telos-auto-*.qcow2")
            .OrderByDescending(File.GetLastWriteTimeUtc)
            .ToList();

        if (existing.Count > 0 && (DateTime.UtcNow - File.GetLastWriteTimeUtc(existing[0])).TotalHours < cfg.AutoBackupIntervalHours)
            return null;

        var dest = Path.Combine(backupDir, $"telos-auto-{DateTime.Now:yyyyMMdd-HHmm}.qcow2");
        await Task.Run(() => File.Copy(src, dest, overwrite: true));

        // Keep last 3 auto-backups to save disk space
        foreach (var old in existing.Skip(2))
        {
            try { File.Delete(old); } catch { }
        }
        return dest;
    }
}
