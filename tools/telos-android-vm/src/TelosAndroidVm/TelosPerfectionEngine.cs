using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Xml.Linq;

using NetText = Telos.AndroidVm.GuestNetworkText;
using NetId = Telos.AndroidVm.GuestNetworkTextId;

namespace Telos.AndroidVm;

/// <summary>
/// Dynamic display resolution &amp; DPI auto-resizer matching Android wm size/density to host window bounds.
/// </summary>
public static class DynamicDisplayResizer
{
    public static (int Width, int Height, int Dpi) ComputeTargetSize(double hostWidth, double hostHeight, double dpiScale)
    {
        double scale = Math.Clamp(dpiScale <= 0 ? 1.0 : dpiScale, 1.0, 2.0);
        int w = (int)Math.Round(hostWidth * scale);
        int h = (int)Math.Round(hostHeight * scale);
        // Clamp to sane Android display bounds & keep even alignment
        w = Math.Clamp(w, 540, 2560);
        h = Math.Clamp(h, 540, 1600);
        w -= w % 2;
        h -= h % 2;

        double diag = Math.Sqrt(w * w + h * h);
        int dpi = (int)Math.Round(Math.Clamp(diag / 7.2, 160, 480));
        dpi = (dpi / 10) * 10;
        return (w, h, dpi);
    }

    public static async Task<string> ApplyAsync(int adbPort, int width, int height, int dpi)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "size", $"{width}x{height}" });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "density", dpi.ToString(CultureInfo.InvariantCulture) });
        return $"Auto-resized display to {width}×{height} @ {dpi} dpi.";
    }

    public static async Task<string> ResetAsync(int adbPort)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "size", "reset" });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "density", "reset" });
        return "Android display size & density reset to default.";
    }
}

/// <summary>
/// Real cross-platform gamepad passthrough bridge (Linux /dev/input/js0 + Windows XInput P/Invoke).
/// Dispatches throttled button/D-pad edges to Android over localhost ADB.
/// </summary>
public sealed class GamepadBridge : IDisposable
{
    private CancellationTokenSource? _cts;
    private Task? _loop;
    public bool IsRunning => _loop != null && !_loop.IsCompleted;
    public string Status { get; private set; } = "Stopped";
    public event Action<string>? StatusChanged;

    [StructLayout(LayoutKind.Sequential)]
    private struct XInputGamepad
    {
        public ushort Buttons;
        public byte LeftTrigger;
        public byte RightTrigger;
        public short ThumbLX;
        public short ThumbLY;
        public short ThumbRX;
        public short ThumbRY;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct XInputState
    {
        public uint PacketNumber;
        public XInputGamepad Gamepad;
    }

    [DllImport("xinput1_4.dll", EntryPoint = "XInputGetState")]
    private static extern uint XInputGetState14(uint dwUserIndex, out XInputState pState);

    [DllImport("xinput9_1_0.dll", EntryPoint = "XInputGetState")]
    private static extern uint XInputGetState91(uint dwUserIndex, out XInputState pState);

    private static bool TryReadXInput(out XInputGamepad pad)
    {
        pad = default;
        try
        {
            if (XInputGetState14(0, out var st) == 0) { pad = st.Gamepad; return true; }
            return false;
        }
        catch (DllNotFoundException)
        {
            try
            {
                if (XInputGetState91(0, out var st) == 0) { pad = st.Gamepad; return true; }
            }
            catch { }
            return false;
        }
        catch { return false; }
    }

    public void Start(int adbPort)
    {
        Stop();
        var cts = new CancellationTokenSource();
        _cts = cts;
        SetStatus("Scanning controller...");
        _loop = Task.Run(() =>
        {
            if (PlatformInfo.IsLinux) return RunLinuxLoopAsync(adbPort, cts.Token);
            if (PlatformInfo.IsWindows) return RunWindowsLoopAsync(adbPort, cts.Token);
            SetStatus("Gamepad bridge requires Linux (/dev/input/js0) or Windows (XInput).");
            return Task.CompletedTask;
        }, cts.Token);
    }

    public void Stop()
    {
        try { _cts?.Cancel(); } catch { }
        _cts = null;
        SetStatus("Stopped");
    }

    private void SetStatus(string s)
    {
        Status = s;
        StatusChanged?.Invoke(s);
    }

    private async Task RunWindowsLoopAsync(int adbPort, CancellationToken ct)
    {
        ushort prevButtons = 0;
        int prevDx = 0, prevDy = 0;
        bool connectedReported = false;
        var map = new (ushort Mask, int KeyCode)[]
        {
            (0x0001, 19),  // DPAD_UP
            (0x0002, 20),  // DPAD_DOWN
            (0x0004, 21),  // DPAD_LEFT
            (0x0008, 22),  // DPAD_RIGHT
            (0x0010, 108), // START -> BUTTON_START
            (0x0020, 109), // BACK -> BUTTON_SELECT
            (0x0100, 102), // LB -> BUTTON_L1
            (0x0200, 103), // RB -> BUTTON_R1
            (0x1000, 96),  // A -> BUTTON_A
            (0x2000, 97),  // B -> BUTTON_B
            (0x4000, 99),  // X -> BUTTON_X
            (0x8000, 100), // Y -> BUTTON_Y
        };

        while (!ct.IsCancellationRequested)
        {
            if (TryReadXInput(out var pad))
            {
                if (!connectedReported)
                {
                    connectedReported = true;
                    SetStatus("XInput Controller #1 active");
                }
                foreach (var (mask, kc) in map)
                {
                    bool nowDown = (pad.Buttons & mask) != 0;
                    bool wasDown = (prevButtons & mask) != 0;
                    if (nowDown && !wasDown)
                        _ = AdbTcpClient.SendShellAsync(adbPort, $"input keyevent {kc}", 900);
                }
                prevButtons = pad.Buttons;

                int dx = pad.ThumbLX > 16000 ? 1 : pad.ThumbLX < -16000 ? -1 : 0;
                int dy = pad.ThumbLY > 16000 ? -1 : pad.ThumbLY < -16000 ? 1 : 0;
                if (dx != 0 && dx != prevDx)
                    _ = AdbTcpClient.SendShellAsync(adbPort, $"input keyevent {(dx > 0 ? 22 : 21)}", 900);
                if (dy != 0 && dy != prevDy)
                    _ = AdbTcpClient.SendShellAsync(adbPort, $"input keyevent {(dy > 0 ? 20 : 19)}", 900);
                prevDx = dx;
                prevDy = dy;
                await Task.Delay(25, ct);
            }
            else
            {
                if (connectedReported)
                {
                    connectedReported = false;
                    SetStatus("Waiting for XInput controller...");
                }
                await Task.Delay(1200, ct);
            }
        }
    }

    private async Task RunLinuxLoopAsync(int adbPort, CancellationToken ct)
    {
        var btnMap = new Dictionary<byte, int>
        {
            [0] = 96,  // A
            [1] = 97,  // B
            [2] = 99,  // X
            [3] = 100, // Y
            [4] = 102, // L1
            [5] = 103, // R1
            [6] = 109, // Select
            [7] = 108, // Start
        };

        while (!ct.IsCancellationRequested)
        {
            var jsPath = Directory.Exists("/dev/input")
                ? Directory.GetFiles("/dev/input", "js*").OrderBy(p => p).FirstOrDefault()
                : null;
            if (string.IsNullOrEmpty(jsPath))
            {
                SetStatus("No /dev/input/js* gamepad detected.");
                await Task.Delay(1500, ct);
                continue;
            }

            try
            {
                using var fs = new FileStream(jsPath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite, 8, useAsync: true);
                SetStatus($"Active: {Path.GetFileName(jsPath)}");
                var buf = new byte[8];
                int lastAxX = 0, lastAxY = 0;
                while (!ct.IsCancellationRequested)
                {
                    int read = await fs.ReadAsync(buf.AsMemory(0, 8), ct);
                    if (read < 8) break;
                    short val = BitConverter.ToInt16(buf, 4);
                    byte type = (byte)(buf[6] & 0x7F);
                    byte num = buf[7];
                    if (type == 1 && val == 1 && btnMap.TryGetValue(num, out var kc))
                    {
                        _ = AdbTcpClient.SendShellAsync(adbPort, $"input keyevent {kc}", 900);
                    }
                    else if (type == 2)
                    {
                        if (num == 0 || num == 6)
                        {
                            int dir = val > 16000 ? 1 : val < -16000 ? -1 : 0;
                            if (dir != 0 && dir != lastAxX)
                                _ = AdbTcpClient.SendShellAsync(adbPort, $"input keyevent {(dir > 0 ? 22 : 21)}", 900);
                            lastAxX = dir;
                        }
                        else if (num == 1 || num == 7)
                        {
                            int dir = val > 16000 ? 1 : val < -16000 ? -1 : 0;
                            if (dir != 0 && dir != lastAxY)
                                _ = AdbTcpClient.SendShellAsync(adbPort, $"input keyevent {(dir > 0 ? 20 : 19)}", 900);
                            lastAxY = dir;
                        }
                    }
                }
            }
            catch (Exception ex) when (ex is not OperationCanceledException)
            {
                SetStatus($"Gamepad unavailable ({ex.GetType().Name})");
                await Task.Delay(1800, ct);
            }
        }
    }

    public void Dispose() => Stop();
}

/// <summary>
/// Drag-and-drop media push with automatic Android MediaScanner indexing and 1-click pull-back to Desktop.
/// </summary>
public static class MediaDropAndPullHelper
{
    private static readonly HashSet<string> MediaExts = new(StringComparer.OrdinalIgnoreCase)
    {
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp",
        ".mp4", ".mkv", ".webm", ".mov", ".mp3", ".wav", ".ogg", ".flac", ".m4a"
    };

    public static bool IsMediaFile(string path) => MediaExts.Contains(Path.GetExtension(path));

    public static string SanitizeFileName(string name)
    {
        var baseName = Path.GetFileName(name);
        if (string.IsNullOrWhiteSpace(baseName)) return "file.bin";
        var cleaned = Regex.Replace(baseName, @"[^A-Za-z0-9._\- ]", "_").Trim();
        return string.IsNullOrWhiteSpace(cleaned) ? "file.bin" : cleaned;
    }

    public static async Task<string> PushAndScanAsync(VmConfig cfg, string localPath)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var safeName = SanitizeFileName(localPath);
        bool isMedia = IsMediaFile(localPath);
        var remoteDir = isMedia ? "/sdcard/DCIM/Telos" : "/sdcard/Download";
        var remotePath = $"{remoteDir}/{safeName}";

        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "mkdir", "-p", remoteDir });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "push", localPath, remotePath });
        if (isMedia)
        {
            await GuestPowerTools.RunAdbAsync(adb, new[]
            {
                "-s", serial, "shell", "am", "broadcast",
                "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                "-d", $"file://{remotePath}"
            });
            return $"Sent to Gallery ({remotePath}) & indexed.";
        }
        return $"Sent to Android Downloads ({remotePath}).";
    }

    public static async Task<string> PullLatestGuestFileAsync(VmConfig cfg)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var probe = await GuestPowerTools.RunAdbAsync(adb, new[]
        {
            "-s", serial, "shell",
            "ls -1t /sdcard/DCIM/Camera/* /sdcard/DCIM/Telos/* /sdcard/Download/* 2>/dev/null | head -n 1"
        });
        var remote = probe.Trim().Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries).FirstOrDefault();
        if (string.IsNullOrWhiteSpace(remote) || !remote.StartsWith("/sdcard/", StringComparison.Ordinal))
            return "No recent photo or download found inside Android.";

        var outDir = Path.Combine(cfg.SharedFolderPath, "FromAndroid");
        Directory.CreateDirectory(outDir);
        var localDest = Path.Combine(outDir, SanitizeFileName(remote));
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "pull", remote, localDest });
        if (File.Exists(localDest))
            return $"Pulled to host: FromAndroid/{Path.GetFileName(localDest)}";
        return $"Could not pull {remote}.";
    }
}

/// <summary>
/// Hardware-style Privacy Shutter toggle disabling guest camera &amp; microphone via Android sensor_privacy.
/// </summary>
public static class PrivacyShutterHelper
{
    public static async Task<string> SetShutterAsync(int adbPort, bool shutterActive)
    {
        var action = shutterActive ? "enable" : "disable";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "cmd", "sensor_privacy", action, "0", "camera" });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "cmd", "sensor_privacy", action, "0", "microphone" });
        return shutterActive
            ? "Privacy Shutter ON — Camera & Microphone blocked inside VM."
            : "Privacy Shutter OFF — Camera & Microphone restored.";
    }
}

/// <summary>
/// Automatically mutes VM media audio when an active conferencing call is detected on the host.
/// </summary>
public sealed class HostAudioFocusWatcher : IDisposable
{
    private CancellationTokenSource? _cts;
    private bool _autoMuted;
    private int _savedVolume = 10;
    public bool Enabled { get; set; }
    public bool IsHostCallDetected { get; private set; }
    public event Action<bool>? CallFocusChanged;

    public void Start(Func<int> adbPortProvider, Func<bool> adbReadyProvider)
    {
        Stop();
        var cts = new CancellationTokenSource();
        _cts = cts;
        _ = Task.Run(async () =>
        {
            while (!cts.IsCancellationRequested)
            {
                try
                {
                    await Task.Delay(4000, cts.Token);
                    if (!Enabled || !adbReadyProvider()) continue;
                    bool inCall = DetectHostCallActive();
                    if (inCall != IsHostCallDetected)
                    {
                        IsHostCallDetected = inCall;
                        CallFocusChanged?.Invoke(inCall);
                        int port = adbPortProvider();
                        if (inCall && !_autoMuted)
                        {
                            _autoMuted = true;
                            var volOut = await AdbTcpClient.SendShellAsync(port, "cmd media_session volume --stream 3 --get", 1500);
                            var m = Regex.Match(volOut ?? "", @"volume is (\d+)");
                            if (m.Success && int.TryParse(m.Groups[1].Value, out var v)) _savedVolume = Math.Clamp(v, 1, 15);
                            await AdbTcpClient.SendShellAsync(port, "cmd media_session volume --stream 3 --set 0", 1500);
                        }
                        else if (!inCall && _autoMuted)
                        {
                            _autoMuted = false;
                            await AdbTcpClient.SendShellAsync(port, $"cmd media_session volume --stream 3 --set {_savedVolume}", 1500);
                        }
                    }
                }
                catch (OperationCanceledException) { break; }
                catch { }
            }
        }, cts.Token);
    }

    public static bool DetectHostCallActive()
    {
        try
        {
            if (PlatformInfo.IsLinux)
            {
                var psi = new ProcessStartInfo { FileName = "pactl", CreateNoWindow = true, UseShellExecute = false, RedirectStandardOutput = true };
                psi.ArgumentList.Add("list");
                psi.ArgumentList.Add("source-outputs");
                using var p = Process.Start(psi);
                if (p != null)
                {
                    var outp = p.StandardOutput.ReadToEnd();
                    p.WaitForExit(1500);
                    if (Regex.IsMatch(outp, @"(zoom|teams|discord|slack|meet|skype|signal|whatsapp)", RegexOptions.IgnoreCase))
                        return true;
                }
            }
            else if (PlatformInfo.IsWindows)
            {
                var callApps = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { "zoom", "teams", "ms-teams", "discord", "skype" };
                foreach (var proc in Process.GetProcesses())
                {
                    try
                    {
                        if (callApps.Contains(proc.ProcessName) && proc.MainWindowTitle.Length > 0 &&
                            Regex.IsMatch(proc.MainWindowTitle, @"(Meeting|Call|Huddle|Zoom Meeting)", RegexOptions.IgnoreCase))
                            return true;
                    }
                    catch { }
                }
            }
        }
        catch { }
        return false;
    }

    public void Stop()
    {
        try { _cts?.Cancel(); } catch { }
        _cts = null;
        _autoMuted = false;
        IsHostCallDetected = false;
    }

    public void Dispose() => Stop();
}

/// <summary>
/// Virtual hardware sensors: battery/charging simulator, rotation lock, and GPX route mock GPS playback.
/// </summary>
public static class VirtualSensorsHelper
{
    public static async Task<string> SetBatteryChargingAsync(int adbPort, int percent, bool charging)
    {
        int pct = Math.Clamp(percent, 1, 100);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "battery", "set", "level", pct.ToString(CultureInfo.InvariantCulture) });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "battery", "set", "ac", charging ? "1" : "0" });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "battery", "set", "status", charging ? "2" : "3" });
        return $"Battery set to {pct}% ({(charging ? "Charging" : "Discharging")}).";
    }

    public static async Task<string> SetRotationLockAsync(int adbPort, bool locked, int rotationIndex)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "system", "accelerometer_rotation", locked ? "0" : "1" });
        if (locked)
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "system", "user_rotation", Math.Clamp(rotationIndex, 0, 3).ToString(CultureInfo.InvariantCulture) });
        return locked ? $"Rotation locked (angle {rotationIndex * 90}°)." : "Auto-rotation unlocked.";
    }

    public static List<(double Lat, double Lon)> ParseGpxRoute(string gpxPath)
    {
        var pts = new List<(double Lat, double Lon)>();
        var doc = XDocument.Load(gpxPath);
        foreach (var el in doc.Descendants())
        {
            var ln = el.Name.LocalName;
            if (ln is not ("trkpt" or "rtept" or "wpt")) continue;
            var latA = el.Attribute("lat")?.Value;
            var lonA = el.Attribute("lon")?.Value;
            if (double.TryParse(latA, NumberStyles.Float, CultureInfo.InvariantCulture, out var lat) &&
                double.TryParse(lonA, NumberStyles.Float, CultureInfo.InvariantCulture, out var lon) &&
                lat is >= -90 and <= 90 && lon is >= -180 and <= 180)
            {
                pts.Add((lat, lon));
            }
        }
        return pts;
    }

    public static async Task PlayGpxRouteAsync(int adbPort, IReadOnlyList<(double Lat, double Lon)> pts, double speedMultiplier, Action<string>? onStep, CancellationToken ct)
    {
        if (pts.Count == 0) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        int delayMs = (int)Math.Clamp(1200 / Math.Max(0.5, speedMultiplier), 200, 3000);
        for (int i = 0; i < pts.Count && !ct.IsCancellationRequested; i++)
        {
            var (lat, lon) = pts[i];
            await GuestPowerTools.SetMockLocationAsync(adb, adbPort, lat, lon);
            onStep?.Invoke($"GPX {i + 1}/{pts.Count}: {lat:F4}, {lon:F4}");
            if (i + 1 < pts.Count) await Task.Delay(delayMs, ct);
        }
    }
}

public sealed class NamedSnapshotEntry
{
    public string Tag { get; set; } = string.Empty;
    public string CreatedUtc { get; set; } = DateTime.UtcNow.ToString("O");
    public string Note { get; set; } = string.Empty;
    public string ThumbFile { get; set; } = string.Empty;
    public override string ToString() => $"{Tag} · {CreatedUtc[..Math.Min(16, CreatedUtc.Length)].Replace('T', ' ')}" + (string.IsNullOrWhiteSpace(Note) ? "" : $" ({Note})");
}

/// <summary>
/// Named snapshot metadata with PNG thumbnails + portable .tvm profile bundle export/import (zip-slip safe).
/// </summary>
public static class NamedSnapshotManager
{
    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = true, PropertyNameCaseInsensitive = true };
    private static readonly HashSet<string> AllowedTvmEntries = new(StringComparer.OrdinalIgnoreCase)
    {
        "config.json", "keymaps.json", "macros.json", "app-net-rules.json", "profiles.json", "manifest.json"
    };

    public static string GetDir(VmConfig cfg) => Path.Combine(ConfigStore.ResolveDataRoot(cfg), "snapshots");

    public static string SanitizeTag(string tag)
    {
        var clean = Regex.Replace(tag.Trim(), @"[^A-Za-z0-9._\-]", "-");
        return string.IsNullOrWhiteSpace(clean) ? $"snap-{DateTime.Now:yyyyMMdd-HHmm}" : clean;
    }

    public static void SaveMetaAndThumb(VmConfig cfg, string tag, byte[]? pngBytes, string note = "")
    {
        var safe = SanitizeTag(tag);
        var dir = GetDir(cfg);
        Directory.CreateDirectory(dir);
        string thumbName = string.Empty;
        if (pngBytes != null && pngBytes.Length > 0)
        {
            thumbName = $"{safe}.png";
            File.WriteAllBytes(Path.Combine(dir, thumbName), pngBytes);
        }
        var entry = new NamedSnapshotEntry { Tag = safe, CreatedUtc = DateTime.UtcNow.ToString("O"), Note = note, ThumbFile = thumbName };
        File.WriteAllText(Path.Combine(dir, $"{safe}.json"), JsonSerializer.Serialize(entry, JsonOpts), Encoding.UTF8);
    }

    public static List<NamedSnapshotEntry> List(VmConfig cfg)
    {
        var list = new List<NamedSnapshotEntry>();
        var dir = GetDir(cfg);
        if (!Directory.Exists(dir)) return list;
        foreach (var f in Directory.GetFiles(dir, "*.json").OrderByDescending(File.GetLastWriteTimeUtc))
        {
            try
            {
                var item = JsonSerializer.Deserialize<NamedSnapshotEntry>(File.ReadAllText(f), JsonOpts);
                if (item != null && !string.IsNullOrWhiteSpace(item.Tag)) list.Add(item);
            }
            catch { }
        }
        return list;
    }

    public static string? GetThumbPath(VmConfig cfg, NamedSnapshotEntry entry)
    {
        if (string.IsNullOrWhiteSpace(entry.ThumbFile)) return null;
        var p = Path.Combine(GetDir(cfg), Path.GetFileName(entry.ThumbFile));
        return File.Exists(p) ? p : null;
    }

    public static void DeleteMeta(VmConfig cfg, string tag)
    {
        var safe = SanitizeTag(tag);
        var dir = GetDir(cfg);
        try { File.Delete(Path.Combine(dir, $"{safe}.json")); } catch { }
        try { File.Delete(Path.Combine(dir, $"{safe}.png")); } catch { }
    }

    public static string ExportPortableTvm(VmConfig cfg, string outPath)
    {
        var root = ConfigStore.ResolveDataRoot(cfg);
        Directory.CreateDirectory(Path.GetDirectoryName(outPath)!);
        if (File.Exists(outPath)) File.Delete(outPath);

        using var zip = ZipFile.Open(outPath, ZipArchiveMode.Create);
        // Sanitize config before exporting (never include credential reference)
        var sanitized = JsonSerializer.Deserialize<VmConfig>(JsonSerializer.Serialize(cfg)) ?? new VmConfig();
        sanitized.StoredSecretRef = null;
        ConfigStore.ClearSharingConfirmations(sanitized);
        VmImagePolicy.ClearCustom(sanitized); // local path, digest and consent never travel in profiles
        WriteTextEntry(zip, "config.json", JsonSerializer.Serialize(sanitized, JsonOpts));
        WriteTextEntry(zip, "manifest.json", JsonSerializer.Serialize(new
        {
            format = "telos-tvm",
            version = 1,
            exportedUtc = DateTime.UtcNow.ToString("O"),
            platform = PlatformInfo.HostRid
        }, JsonOpts));

        foreach (var rel in new[] { "keymaps.json", "macros.json", "app-net-rules.json", "profiles.json" })
        {
            var fp = Path.Combine(root, rel);
            if (File.Exists(fp)) zip.CreateEntryFromFile(fp, rel);
        }
        return $"Exported portable bundle: {outPath}";
    }

    public static string ImportPortableTvm(VmConfig cfg, string tvmPath)
    {
        if (!cfg.ActiveInstanceName.Equals("default", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Import profiles from the stopped primary instance.");
        var root = Path.GetFullPath(ConfigStore.ResolveDataRoot(cfg));
        using var lease = VmHostSafety.AcquireVaultLease(root);
        var staged = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        var backups = new Dictionary<string, string?>(StringComparer.OrdinalIgnoreCase);
        try
        {
            using var zip = ZipFile.OpenRead(tvmPath);
            if (zip.Entries.Count > AllowedTvmEntries.Count) throw new InvalidDataException("Too many profile entries.");
            var names = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (var entry in zip.Entries)
            {
                string name = entry.FullName;
                if (!AllowedTvmEntries.Contains(name) || !names.Add(name) || entry.Length <= 0 ||
                    entry.Length > 4 * 1024 * 1024)
                    throw new InvalidDataException("Unexpected, duplicate or oversized profile entry.");
                var dest = Path.Combine(root, name.ToLowerInvariant());
                var temp = VmHostSafety.TemporarySibling(dest);
                staged[dest] = temp;
                using (var input = entry.Open())
                using (var output = new FileStream(temp, FileMode.CreateNew, FileAccess.Write, FileShare.None))
                {
                    byte[] buffer = new byte[65536]; long bytes = 0; int n;
                    while ((n = input.Read(buffer, 0, buffer.Length)) != 0)
                    {
                        bytes += n;
                        if (bytes > entry.Length || bytes > 4 * 1024 * 1024) throw new InvalidDataException("Profile entry exceeds declared size.");
                        output.Write(buffer, 0, n);
                    }
                    if (bytes != entry.Length) throw new InvalidDataException("Incomplete profile entry.");
                    output.Flush(true);
                }
                using (var json = JsonDocument.Parse(File.ReadAllBytes(temp), new JsonDocumentOptions { MaxDepth = 64 }))
                {
                    if (name.Equals("manifest.json", StringComparison.OrdinalIgnoreCase))
                    {
                        if (json.RootElement.GetProperty("format").GetString() != "telos-tvm" || json.RootElement.GetProperty("version").GetInt32() != 1)
                            throw new InvalidDataException("Unsupported profile format.");
                        continue;
                    }
                    if (name.Equals("config.json", StringComparison.OrdinalIgnoreCase))
                    {
                        var imported = JsonSerializer.Deserialize<VmConfig>(json.RootElement.GetRawText(), JsonOpts)
                            ?? throw new InvalidDataException("Invalid imported settings.");
                        // Profile transfer may change presentation/preferences, never
                        // the current vault identity, host paths or authentication.
                        imported.ActiveInstanceName = cfg.ActiveInstanceName;
                        imported.InstallMode = cfg.InstallMode;
                        imported.VaultEncrypted = cfg.VaultEncrypted;
                        imported.DiskSizeGb = cfg.DiskSizeGb;
                        imported.StoredSecretRef = cfg.StoredSecretRef;
                        imported.SharedFolderPath = cfg.SharedFolderPath;
                        imported.CustomAndroidImagePath = cfg.CustomAndroidImagePath;
                        imported.CustomAndroidImageSha256 = cfg.CustomAndroidImageSha256;
                        imported.CustomAndroidExpectedSha256 = cfg.CustomAndroidExpectedSha256;
                        imported.CustomAndroidImageConsent = cfg.CustomAndroidImageConsent;
                        imported.CurrentAndroidId = cfg.CurrentAndroidId;
                        imported.CurrentAndroidVersion = cfg.CurrentAndroidVersion;
                        imported.CurrentAndroidSha256 = cfg.CurrentAndroidSha256;
                        imported.PreviousAndroidImage = cfg.PreviousAndroidImage;
                        imported.PreviousAndroidId = cfg.PreviousAndroidId;
                        imported.PreviousAndroidVersion = cfg.PreviousAndroidVersion;
                        imported.PreviousAndroidSha256 = cfg.PreviousAndroidSha256;
                        imported.AdbPort = cfg.AdbPort; imported.VncPort = cfg.VncPort; imported.MonitorPort = cfg.MonitorPort;
                        imported.BootFromInstalledDiskOnly = cfg.BootFromInstalledDiskOnly;
                        imported.CurrentTelosVersionConfirmed = cfg.CurrentTelosVersionConfirmed;
                        imported.CurrentTelosVersion = cfg.CurrentTelosVersion;
                        imported.PendingTelosVersion = cfg.PendingTelosVersion;
                        imported.PendingTelosSha256 = cfg.PendingTelosSha256;
                        imported.EnableRoot = cfg.EnableRoot;
                        imported.EnableMicroG = cfg.EnableMicroG;
                        imported.RootProvider = cfg.RootProvider;
                        imported.UsbPassthroughDevices = cfg.UsbPassthroughDevices;
                        imported.EnableMicPassthrough = cfg.EnableMicPassthrough;
                        imported.EnableClipboardSync = cfg.EnableClipboardSync;
                        imported.EnableNotificationForwarding = cfg.EnableNotificationForwarding;
                        imported.AutoBidirectionalClipboard = cfg.AutoBidirectionalClipboard;
                        imported.UseFastSharedFolder = cfg.UseFastSharedFolder;
                        imported.EnableSharedBridge = cfg.EnableSharedBridge;
                        imported.SharingConsentVersion = cfg.SharingConsentVersion;
                        imported.ClipboardSendConsent = cfg.ClipboardSendConsent;
                        imported.ClipboardReceiveConsent = cfg.ClipboardReceiveConsent;
                        imported.NotificationForwardingConsent = cfg.NotificationForwardingConsent;
                        imported.SharedBridgeConsent = cfg.SharedBridgeConsent;
                        imported.FastSharedFolderConsent = cfg.FastSharedFolderConsent;
                        imported.HostIconPackPath = cfg.HostIconPackPath;
                        using var output = new FileStream(temp, FileMode.Truncate, FileAccess.Write, FileShare.None);
                        JsonSerializer.Serialize(output, imported, JsonOpts);
                        output.Flush(true);
                    }
                }
            }
            if (!names.Contains("manifest.json")) throw new InvalidDataException("Profile manifest is missing.");
            foreach (var (dest, temp) in staged)
            {
                if (Path.GetFileName(dest) == "manifest.json") continue;
                if (File.Exists(dest))
                {
                    var backup = VmHostSafety.TemporarySibling(dest, "backup");
                    VmHostSafety.ReplaceWithBackup(dest, temp, backup);
                    backups[dest] = backup;
                }
                else
                {
                    File.Move(temp, dest);
                    backups[dest] = null;
                }
            }
            int count = backups.Count;
            foreach (var backup in backups.Values) if (backup != null) VmHostSafety.TryDelete(backup);
            return $"Imported {count} profile file(s) from {Path.GetFileName(tvmPath)}. Restart app or reload settings.";
        }
        catch
        {
            foreach (var (dest, backup) in backups.Reverse())
            {
                try { if (backup == null) File.Delete(dest); else File.Move(backup, dest, overwrite: true); }
                catch { /* retain backup if restoration fails */ }
            }
            throw;
        }
        finally { foreach (var temp in staged.Values) VmHostSafety.TryDelete(temp); }
    }

    private static void WriteTextEntry(ZipArchive zip, string name, string content)
    {
        var e = zip.CreateEntry(name, CompressionLevel.Optimal);
        using var sw = new StreamWriter(e.Open(), Encoding.UTF8);
        sw.Write(content);
    }
}

public sealed record BootPrecheckResult(bool Ok, string Summary, List<string> Warnings);

/// <summary>
/// Pre-boot safety checks (free space, port conflicts, disk lock) &amp; atomic offline qcow2 compact.
/// </summary>
public static class DiskCompactAndPrecheck
{
    public static BootPrecheckResult RunBootPrecheck(VmConfig cfg, bool checkAdb)
    {
        var warnings = new List<string>();
        var root = ConfigStore.ResolveDataRoot(cfg);
        try
        {
            Directory.CreateDirectory(root);
            var di = new DriveInfo(Path.GetPathRoot(Path.GetFullPath(root)) ?? root);
            double freeGb = di.AvailableFreeSpace / (1024.0 * 1024 * 1024);
            if (freeGb < 2.0)
                warnings.Add($"Low disk space ({freeGb:F1} GB free). At least 2 GB recommended.");
        }
        catch { }

        foreach (var (label, port) in checkAdb ? new[] { ("ADB", cfg.AdbPort), ("VNC", cfg.VncPort) } : new[] { ("VNC", cfg.VncPort) })
        {
            if (!IsLoopbackPortFree(port))
                warnings.Add($"Port {port} ({label}) is already in use by another process.");
        }

        var disk = StorageEngine.GetActiveDiskPath(cfg);
        if (File.Exists(disk))
        {
            try
            {
                using var fs = new FileStream(disk, FileMode.Open, FileAccess.ReadWrite, FileShare.None);
            }
            catch (IOException)
            {
                warnings.Add($"Disk image appears locked by another running VM: {Path.GetFileName(disk)}");
            }
            catch { }
        }

        return new BootPrecheckResult(
            warnings.Count == 0,
            warnings.Count == 0 ? "Pre-check OK (disk, ports & free space ready)." : string.Join(" | ", warnings),
            warnings);
    }

    private static bool IsLoopbackPortFree(int port)
    {
        try
        {
            var l = new TcpListener(IPAddress.Loopback, port);
            l.Start();
            l.Stop();
            return true;
        }
        catch { return false; }
    }

    public static async Task<string> CompactDiskOfflineAsync(VmConfig cfg)
    {
        try
        {
            var stats = StorageEngine.GetStats(cfg);
            if (!stats.Exists) return "No disk image found to compact.";
            if (!stats.MetadataVerified) return "Disk metadata could not be verified.";
            if (stats.Encrypted) return "Encrypted LUKS vault compaction requires passphrase unlock in Storage.";
            string result = "";
            var log = new SynchronousProgress(msg => result = msg);
            await StorageEngine.CompactAndShrinkAsync(cfg, (int)Math.Ceiling(stats.VirtualGb), "", log);
            return result;
        }
        catch (Exception ex) { return $"Compact failed: {ex.Message}"; }
    }
    private sealed class SynchronousProgress(Action<string> report) : IProgress<string>
    {
        public void Report(string value) => report(value);
    }

}

/// <summary>
/// Android UI Soft-Restart &amp; crash diagnostic ZIP exporter.
/// </summary>
public static class VmWatchdog
{
    public static async Task<string> SoftRestartAndroidUiAsync(int adbPort)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "setprop ctl.restart zygote || killall system_server" });
        return "Requested soft Android UI restart (zygote/system_server). Screen will refresh in ~5–10s.";
    }

    public static async Task<string> ExportCrashBundleZipAsync(VmConfig cfg, string vmLogText, string outZipPath, bool adbReady)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(outZipPath)!);
        if (File.Exists(outZipPath)) File.Delete(outZipPath);

        string logcatTail = "ADB not ready.";
        string memInfo = "ADB not ready.";
        if (adbReady)
        {
            var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
            logcatTail = await GuestPowerTools.CaptureLogcatTailAsync(adb, cfg.AdbPort, 250);
            memInfo = await AdbTcpClient.SendShellAsync(cfg.AdbPort, "dumpsys meminfo | head -n 40", 3000) ?? "Unavailable";
        }

        var sanitized = JsonSerializer.Deserialize<VmConfig>(JsonSerializer.Serialize(cfg)) ?? new VmConfig();
        sanitized.StoredSecretRef = null;

        using var zip = ZipFile.Open(outZipPath, ZipArchiveMode.Create);
        WriteEntry(zip, "host-info.txt",
            $"OS: {RuntimeInformation.OSDescription}\nArch: {RuntimeInformation.OSArchitecture}\nCPUs: {Environment.ProcessorCount}\nRID: {PlatformInfo.HostRid}\nUTC: {DateTime.UtcNow:O}\n");
        WriteEntry(zip, "config-sanitized.json", JsonSerializer.Serialize(sanitized, new JsonSerializerOptions { WriteIndented = true }));
        WriteEntry(zip, "vm-log.txt", vmLogText);
        WriteEntry(zip, "logcat-tail.txt", logcatTail);
        WriteEntry(zip, "dumpsys-meminfo.txt", memInfo);

        return $"Crash bundle exported: {outZipPath}";
    }

    private static void WriteEntry(ZipArchive zip, string name, string text)
    {
        var e = zip.CreateEntry(name, CompressionLevel.Optimal);
        using var sw = new StreamWriter(e.Open(), Encoding.UTF8);
        sw.Write(text ?? string.Empty);
    }
}

/// <summary>
/// Live streaming Logcat client with level filtering, search, crash counter &amp; stacktrace extraction.
/// </summary>
public sealed class LiveLogcatStreamer : IDisposable
{
    private Process? _proc;
    private readonly List<string> _ring = new();
    private readonly object _lock = new();
    public bool IsStreaming => _proc != null && !_proc.HasExited;
    public int CrashCount { get; private set; }
    public event Action? Updated;

    public void Start(int adbPort)
    {
        Stop();
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var psi = new ProcessStartInfo
        {
            FileName = adb,
            CreateNoWindow = true,
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        };
        foreach (var a in new[] { "-s", $"127.0.0.1:{adbPort}", "logcat", "-v", "time", "*:V" }) psi.ArgumentList.Add(a);
        try
        {
            var proc = Process.Start(psi);
            if (proc == null) return;
            _proc = proc;
            _ = Task.Run(async () =>
            {
                try
                {
                    while (!proc.HasExited)
                    {
                        var line = await proc.StandardOutput.ReadLineAsync();
                        if (line == null) break;
                        lock (_lock)
                        {
                            _ring.Add(line);
                            if (_ring.Count > 800) _ring.RemoveAt(0);
                            if (line.Contains("FATAL EXCEPTION", StringComparison.Ordinal) || line.Contains("ANR in ", StringComparison.Ordinal))
                                CrashCount++;
                        }
                        Updated?.Invoke();
                    }
                }
                catch { }
            });
        }
        catch { }
    }

    public string GetFiltered(string level, string search, int maxLines = 120)
    {
        lock (_lock)
        {
            IEnumerable<string> q = _ring;
            if (!string.IsNullOrEmpty(level) && level != "ALL")
                q = q.Where(l => l.Contains($" {level}/", StringComparison.Ordinal));
            if (!string.IsNullOrWhiteSpace(search))
                q = q.Where(l => l.Contains(search.Trim(), StringComparison.OrdinalIgnoreCase));
            var items = q.TakeLast(maxLines).ToList();
            return items.Count == 0 ? "(No matching logcat lines)" : string.Join(Environment.NewLine, items);
        }
    }

    public string ExtractLatestStacktrace()
    {
        lock (_lock)
        {
            int idx = _ring.FindLastIndex(l => l.Contains("FATAL EXCEPTION", StringComparison.Ordinal) || l.Contains("AndroidRuntime", StringComparison.Ordinal));
            if (idx < 0) return "No crash stacktrace found in current logcat buffer.";
            return string.Join(Environment.NewLine, _ring.Skip(idx).Take(40));
        }
    }

    public void Clear()
    {
        lock (_lock) { _ring.Clear(); CrashCount = 0; }
        Updated?.Invoke();
    }

    public void Stop()
    {
        try { if (_proc != null && !_proc.HasExited) _proc.Kill(entireProcessTree: true); } catch { }
        try { _proc?.Dispose(); } catch { }
        _proc = null;
    }

    public void Dispose() => Stop();
}

/// <summary>
/// Guest HTTP/HTTPS debugging proxy toggle and CA certificate helper.
/// </summary>
public static class GuestProxyAndVpnHelper
{
    private static readonly Regex HostPortRegex = new(@"^[A-Za-z0-9.\-]{1,120}:\d{2,5}$", RegexOptions.Compiled);

    public static async Task<string> ApplyHttpProxyAsync(int adbPort, string hostPort)
    {
        var trimmed = hostPort?.Trim() ?? string.Empty;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        if (string.IsNullOrEmpty(trimmed) || trimmed == ":0")
        {
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "http_proxy", ":0" });
            return "Guest HTTP proxy cleared.";
        }
        if (!HostPortRegex.IsMatch(trimmed))
            return "Invalid proxy format. Use host:port (e.g. 10.0.2.2:8080).";

        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "http_proxy", trimmed });
        return $"Guest HTTP/HTTPS proxy set to {trimmed}.";
    }

    public static async Task<string> PushCaCertAsync(int adbPort, string localCertPath)
    {
        if (!File.Exists(localCertPath)) return "Certificate file not found.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        var safeName = MediaDropAndPullHelper.SanitizeFileName(localCertPath);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "push", localCertPath, $"/sdcard/Download/{safeName}" });
        return $"CA cert pushed to /sdcard/Download/{safeName}. Install via Settings → Security → Encryption & credentials.";
    }


}

// ============================================================================
// TELOS VM APEX PACK (strictly inside existing file to stay at 35/35 cap)
// ============================================================================

/// <summary>
/// Dual-pane guest file explorer strictly scoped under /sdcard/ (upload+scan, pull, rename, delete).
/// </summary>
public static class GuestFileExplorerHelper
{
    public static string NormalizeSdcardPath(string? raw)
    {
        var p = (raw ?? "/sdcard").Replace('\\', '/').Trim();
        if (string.IsNullOrEmpty(p) || !p.StartsWith("/sdcard", StringComparison.Ordinal))
            return "/sdcard";
        while (p.Contains("//", StringComparison.Ordinal)) p = p.Replace("//", "/", StringComparison.Ordinal);
        if (p.Contains("..", StringComparison.Ordinal)) return "/sdcard";
        return p.Length > 1 ? p.TrimEnd('/') : p;
    }

    public static async Task<List<string>> ListAsync(int adbPort, string folder)
    {
        var safeDir = NormalizeSdcardPath(folder);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var outp = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "ls", "-1p", safeDir });
        return outp
            .Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
            .Select(l => l.Trim())
            .Where(l => l.Length > 0 && !l.StartsWith("ls:", StringComparison.OrdinalIgnoreCase))
            .OrderByDescending(l => l.EndsWith("/", StringComparison.Ordinal))
            .ThenBy(l => l, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    public static async Task<string> PullAsync(VmConfig cfg, string remoteDir, string itemName)
    {
        var clean = itemName.Trim().TrimEnd('/');
        if (string.IsNullOrEmpty(clean) || clean.Contains('/') || clean.Contains("..", StringComparison.Ordinal))
            return "Select a file (not a folder) to pull.";
        var remote = $"{NormalizeSdcardPath(remoteDir)}/{clean}";
        var outDir = Path.Combine(cfg.SharedFolderPath, "FromAndroid");
        Directory.CreateDirectory(outDir);
        var local = Path.Combine(outDir, MediaDropAndPullHelper.SanitizeFileName(clean));
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{cfg.AdbPort}", "pull", remote, local });
        return File.Exists(local) ? $"Pulled to FromAndroid/{Path.GetFileName(local)}" : $"Failed to pull {remote}";
    }

    public static async Task<string> DeleteAsync(int adbPort, string remoteDir, string itemName)
    {
        var clean = itemName.Trim().TrimEnd('/');
        if (string.IsNullOrEmpty(clean) || clean.Contains('/') || clean.Contains("..", StringComparison.Ordinal))
            return "Invalid item name.";
        var remote = $"{NormalizeSdcardPath(remoteDir)}/{clean}";
        if (remote == "/sdcard") return "Refusing to delete /sdcard root.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "rm", "-rf", remote });
        return $"Deleted guest item: {remote}";
    }

    public static async Task<string> RenameAsync(int adbPort, string remoteDir, string oldName, string newName)
    {
        var dir = NormalizeSdcardPath(remoteDir);
        var o = oldName.Trim().TrimEnd('/');
        var n = MediaDropAndPullHelper.SanitizeFileName(newName);
        if (string.IsNullOrEmpty(o) || o.Contains('/') || string.IsNullOrEmpty(n))
            return "Invalid file name.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "mv", $"{dir}/{o}", $"{dir}/{n}" });
        return $"Renamed {o} → {n}";
    }
}

/// <summary>
/// Dual-account App Cloner via native Android Managed Work Profile inside the same VM (zero extra RAM overhead).
/// </summary>
public static class WorkProfileClonerHelper
{
    public static async Task<(int? UserId, string Summary)> FindWorkProfileAsync(int adbPort)
    {
        var raw = await AdbTcpClient.SendShellAsync(adbPort, "pm list users", 2500) ?? string.Empty;
        foreach (var line in raw.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            if (line.Contains("TelosWork", StringComparison.OrdinalIgnoreCase) || line.Contains("Work profile", StringComparison.OrdinalIgnoreCase))
            {
                var m = Regex.Match(line, @"UserInfo\{(\d+):");
                if (m.Success && int.TryParse(m.Groups[1].Value, out var id) && id > 0)
                    return (id, $"Work Profile ready (user {id})");
            }
        }
        return (null, "No Work Profile created yet.");
    }

    public static async Task<string> EnsureWorkProfileAsync(int adbPort)
    {
        var (existing, _) = await FindWorkProfileAsync(adbPort);
        if (existing.HasValue) return $"Work Profile already active (user {existing.Value}).";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        var res = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "pm", "create-user", "--profileOf", "0", "--managed", "TelosWork" });
        var m = Regex.Match(res, @"id (\d+)");
        if (m.Success)
        {
            var id = m.Groups[1].Value;
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "am", "start-user", id });
            return $"Created & started Work Profile (user {id}).";
        }
        return $"Work Profile result: {res.Trim()}";
    }

    public static async Task<string> CloneAndLaunchAsync(int adbPort, string packageName)
    {
        if (!AutoProfileStore.IsValidPackage(packageName)) return "Enter a valid package name.";
        var (uid, _) = await FindWorkProfileAsync(adbPort);
        if (!uid.HasValue)
        {
            var createMsg = await EnsureWorkProfileAsync(adbPort);
            (uid, _) = await FindWorkProfileAsync(adbPort);
            if (!uid.HasValue) return createMsg;
        }
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "am", "start-user", uid.Value.ToString(CultureInfo.InvariantCulture) });
        var inst = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "pm", "install-existing", "--user", uid.Value.ToString(CultureInfo.InvariantCulture), packageName });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "monkey", "--user", uid.Value.ToString(CultureInfo.InvariantCulture), "-p", packageName, "-c", "android.intent.category.LAUNCHER", "1" });
        return $"Cloned & launched {packageName} in Work Profile (user {uid.Value}): {inst.Trim()}";
    }

    public static async Task<string> RemoveWorkProfileAsync(int adbPort)
    {
        var (uid, _) = await FindWorkProfileAsync(adbPort);
        if (!uid.HasValue) return "No Work Profile found.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "pm", "remove-user", uid.Value.ToString(CultureInfo.InvariantCulture) });
        return $"Removed Work Profile (user {uid.Value}).";
    }
}

public sealed record GuestTelemetrySnapshot(double RamUsedPct, double RamUsedMb, double RamTotalMb, double Load1m, double NetRxKbTotal);
public sealed record GuestTaskItem(string PackageName, int RamMb)
{
    public override string ToString() => $"{PackageName}  ·  {RamMb} MB";
}

/// <summary>
/// Live guest RAM / CPU / Network telemetry sampler and Android app task manager / cache trimmer.
/// </summary>
public static class GuestTelemetryHelper
{
    public static async Task<GuestTelemetrySnapshot?> SampleAsync(int adbPort)
    {
        try
        {
            var raw = await AdbTcpClient.SendShellAsync(adbPort,
                "grep -E 'MemTotal|MemAvailable' /proc/meminfo; cat /proc/loadavg; grep -E 'eth0|wlan0' /proc/net/dev | head -n 1", 2000);
            if (string.IsNullOrWhiteSpace(raw)) return null;

            double totalKb = 0, availKb = 0, load = 0, rxKb = 0;
            foreach (var line in raw.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
            {
                if (line.StartsWith("MemTotal:", StringComparison.Ordinal))
                {
                    var m = Regex.Match(line, @"(\d+)");
                    if (m.Success) totalKb = double.Parse(m.Groups[1].Value, CultureInfo.InvariantCulture);
                }
                else if (line.StartsWith("MemAvailable:", StringComparison.Ordinal))
                {
                    var m = Regex.Match(line, @"(\d+)");
                    if (m.Success) availKb = double.Parse(m.Groups[1].Value, CultureInfo.InvariantCulture);
                }
                else if (line.Contains(':') && (line.Contains("eth0", StringComparison.Ordinal) || line.Contains("wlan0", StringComparison.Ordinal)))
                {
                    var after = line[(line.IndexOf(':') + 1)..].Trim();
                    var parts = Regex.Split(after, @"\s+");
                    if (parts.Length >= 1 && double.TryParse(parts[0], NumberStyles.Float, CultureInfo.InvariantCulture, out var bytes))
                        rxKb = bytes / 1024.0;
                }
                else
                {
                    var first = line.Trim().Split(' ', StringSplitOptions.RemoveEmptyEntries).FirstOrDefault();
                    if (first != null && double.TryParse(first, NumberStyles.Float, CultureInfo.InvariantCulture, out var lv) && lv < 100)
                        load = lv;
                }
            }
            if (totalKb <= 0) return null;
            double usedMb = Math.Max(0, (totalKb - availKb) / 1024.0);
            double totalMb = totalKb / 1024.0;
            return new GuestTelemetrySnapshot(Math.Clamp(usedMb / totalMb * 100.0, 0, 100), usedMb, totalMb, load, rxKb);
        }
        catch { return null; }
    }

    public static async Task<List<GuestTaskItem>> ListTopAppsAsync(int adbPort)
    {
        var list = new List<GuestTaskItem>();
        var raw = await AdbTcpClient.SendShellAsync(adbPort, "dumpsys meminfo | sed -n '/Total PSS by process:/,/Total PSS by OOM/p' | head -n 22", 3500) ?? string.Empty;
        foreach (var line in raw.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            var m = Regex.Match(line, @"^\s*([\d,]+)K:\s*([A-Za-z][A-Za-z0-9._]+)");
            if (m.Success && int.TryParse(m.Groups[1].Value.Replace(",", ""), out var kb))
            {
                var pkg = m.Groups[2].Value;
                if (pkg.Contains('.') && !pkg.StartsWith("system", StringComparison.OrdinalIgnoreCase))
                    list.Add(new GuestTaskItem(pkg, Math.Max(1, kb / 1024)));
            }
        }
        return list.OrderByDescending(i => i.RamMb).Take(14).ToList();
    }

    public static async Task<string> ForceStopAsync(int adbPort, string pkg)
    {
        if (!AutoProfileStore.IsValidPackage(pkg)) return "Invalid package.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "am", "force-stop", pkg });
        return $"Force-stopped {pkg}.";
    }

    public static async Task<string> ClearCacheAsync(int adbPort, string pkg)
    {
        if (!AutoProfileStore.IsValidPackage(pkg)) return "Invalid package.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "pm", "clear", "--cache-only", pkg });
        return $"Cleared cache for {pkg}.";
    }

    public static async Task<string> TrimAllCachesAsync(int adbPort)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "pm", "trim-caches", "4096M" });
        return "Trimmed Android app caches across guest storage.";
    }
}

/// <summary>
/// Physical Phone-to-VM App Cloner &amp; Wi-Fi ADB Pairing (strictly validated host:port &amp; 6-digit code).
/// </summary>
public static class PhoneBridgeHelper
{
    private static readonly Regex HostPortRe = new(@"^[A-Za-z0-9.\-]{1,100}:\d{2,5}$", RegexOptions.Compiled);
    private static readonly Regex CodeRe = new(@"^\d{6}$", RegexOptions.Compiled);

    public static async Task<string> PairWifiAsync(string hostPort, string pairingCode)
    {
        var hp = hostPort?.Trim() ?? string.Empty;
        var code = pairingCode?.Trim() ?? string.Empty;
        if (!HostPortRe.IsMatch(hp)) return "Use IP:PORT (e.g. 192.168.1.40:37123).";
        if (!CodeRe.IsMatch(code)) return "Pairing code must be 6 digits.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var res = await GuestPowerTools.RunAdbAsync(adb, new[] { "pair", hp, code });
        return res.Trim();
    }

    public static async Task<string> ConnectWifiAsync(string hostPort)
    {
        var hp = hostPort?.Trim() ?? string.Empty;
        if (!HostPortRe.IsMatch(hp)) return "Use IP:PORT (e.g. 192.168.1.40:5555).";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var res = await GuestPowerTools.RunAdbAsync(adb, new[] { "connect", hp });
        return res.Trim();
    }

    public static async Task<List<string>> ListExternalPhonesAsync(int vmAdbPort)
    {
        var vmSerial = $"127.0.0.1:{vmAdbPort}";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var raw = await GuestPowerTools.RunAdbAsync(adb, new[] { "devices" });
        var phones = new List<string>();
        foreach (var line in raw.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            if (line.StartsWith("List of", StringComparison.OrdinalIgnoreCase)) continue;
            var parts = line.Split('\t', StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length >= 2 && parts[1].Trim() == "device" && !string.Equals(parts[0].Trim(), vmSerial, StringComparison.OrdinalIgnoreCase))
                phones.Add(parts[0].Trim());
        }
        return phones;
    }

    public static async Task<List<string>> ListPhoneAppsAsync(string phoneSerial)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var raw = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", phoneSerial, "shell", "pm", "list", "packages", "-3" });
        return raw.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
            .Select(l => l.Replace("package:", "").Trim())
            .Where(AutoProfileStore.IsValidPackage)
            .OrderBy(p => p, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    public static async Task<string> CloneApkFromPhoneToVmAsync(VmConfig cfg, string phoneSerial, string packageName)
    {
        if (!AutoProfileStore.IsValidPackage(packageName)) return "Invalid package name.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var pathOut = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", phoneSerial, "shell", "pm", "path", packageName });
        var apkRemote = pathOut.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
            .Select(l => l.Replace("package:", "").Trim())
            .FirstOrDefault(l => l.EndsWith("base.apk", StringComparison.OrdinalIgnoreCase) || l.EndsWith(".apk", StringComparison.OrdinalIgnoreCase));
        if (string.IsNullOrEmpty(apkRemote)) return $"Could not locate APK on phone for {packageName}.";

        var tmpDir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "temp-clones");
        Directory.CreateDirectory(tmpDir);
        var tmpApk = Path.Combine(tmpDir, $"{packageName}.apk");
        try
        {
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", phoneSerial, "pull", apkRemote, tmpApk });
            if (!File.Exists(tmpApk)) return "Failed to pull APK from phone.";
            var scan = ApkPreflightScanner.Inspect(tmpApk);
            var install = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{cfg.AdbPort}", "install", "-r", tmpApk });
            return $"{scan.ToSummaryLine()} · Install: {install.Trim()}";
        }
        finally
        {
            try { if (File.Exists(tmpApk)) File.Delete(tmpApk); } catch { }
        }
    }
}

public sealed record VmHealthBenchmark(int Score, string Grade, double DiskWriteMbSec, double DiskReadMbSec, long LastBootMs, string Summary);

/// <summary>
/// Measures real host disk throughput, records cold/warm VM boot timing, and computes a VM Health Score (0-100).
/// </summary>
public static class VmBenchmarkHelper
{
    public static async Task<VmHealthBenchmark> RunAsync(VmConfig cfg, long lastBootMs, string activeAccel)
    {
        var root = ConfigStore.ResolveDataRoot(cfg);
        Directory.CreateDirectory(root);
        var tmp = Path.Combine(root, ".telos-bench.tmp");
        double writeMbSec = 0, readMbSec = 0;
        try
        {
            const int totalBytes = 16 * 1024 * 1024;
            var block = new byte[1024 * 1024];
            new Random(42).NextBytes(block);

            var sw = Stopwatch.StartNew();
            await Task.Run(() =>
            {
                using var fs = new FileStream(tmp, FileMode.Create, FileAccess.Write, FileShare.None);
                for (int i = 0; i < 16; i++) fs.Write(block, 0, block.Length);
                fs.Flush(true);
            });
            sw.Stop();
            writeMbSec = totalBytes / (1024.0 * 1024.0) / Math.Max(0.01, sw.Elapsed.TotalSeconds);

            sw.Restart();
            await Task.Run(() =>
            {
                using var fs = new FileStream(tmp, FileMode.Open, FileAccess.Read, FileShare.None);
                while (fs.Read(block, 0, block.Length) > 0) { }
            });
            sw.Stop();
            readMbSec = totalBytes / (1024.0 * 1024.0) / Math.Max(0.01, sw.Elapsed.TotalSeconds);
        }
        finally
        {
            try { if (File.Exists(tmp)) File.Delete(tmp); } catch { }
        }

        int score = 35;
        if (!activeAccel.StartsWith("tcg", StringComparison.OrdinalIgnoreCase)) score += 25;
        if (writeMbSec >= 250) score += 20;
        else if (writeMbSec >= 100) score += 12;
        else score += 5;
        if (cfg.RamMb >= 4096) score += 10;
        if (cfg.EnableVncZlib) score += 10;
        score = Math.Clamp(score, 0, 100);
        var grade = score >= 90 ? "S" : score >= 75 ? "A" : score >= 60 ? "B" : "C";
        var bootStr = lastBootMs > 0 ? $"{lastBootMs / 1000.0:F1}s" : "not measured yet";
        var summary = $"Score: {score}/100 ({grade}) · Accel: {activeAccel} · Disk W/R: {writeMbSec:F0}/{readMbSec:F0} MB/s · Last Boot: {bootStr}";
        return new VmHealthBenchmark(score, grade, writeMbSec, readMbSec, lastBootMs, summary);
    }
}

public sealed record CommandPaletteItem(string Id, string Title, string Category, Action Execute)
{
    public override string ToString() => $"[{Category}]  {Title}";
}

/// <summary>
/// Launches scrcpy in low-latency borderless H.264 + Opus audio mode snapped to the display panel region.
/// </summary>
public static class ScrcpyProHelper
{
    public static Process? LaunchProOverlay(VmConfig cfg, int x, int y, int width, int height, Action<string>? reportFailure = null)
    {
        var scrcpy = PlatformInfo.ResolveTool(PlatformInfo.ScrcpyName);
        var psi = new ProcessStartInfo { FileName = scrcpy, CreateNoWindow = true, UseShellExecute = false };
        psi.ArgumentList.Add("-s");
        psi.ArgumentList.Add($"127.0.0.1:{cfg.AdbPort}");
        psi.ArgumentList.Add("--video-codec=h264");
        psi.ArgumentList.Add("--video-bit-rate=12M");
        psi.ArgumentList.Add($"--max-fps={Math.Clamp(cfg.DisplayRefreshHz, 30, 144)}");
        psi.ArgumentList.Add("--window-borderless");
        psi.ArgumentList.Add("--always-on-top");
        psi.ArgumentList.Add("--window-title=Telos H.264 Pro Stream");
        if (width >= 200 && height >= 200)
        {
            psi.ArgumentList.Add($"--window-x={Math.Max(0, x)}");
            psi.ArgumentList.Add($"--window-y={Math.Max(0, y)}");
            psi.ArgumentList.Add($"--window-width={width}");
            psi.ArgumentList.Add($"--window-height={height}");
        }
        return VmDataSharingPolicy.StartPrivateScrcpy(psi, reportFailure);
    }
}

// ============================================================================
// TELOS VM NOVA PACK (strictly inside existing file to stay at 35/35 cap)
// ============================================================================

/// <summary>
/// Interactive guest ADB shell runner with command history.
/// </summary>
public static class GuestShellHelper
{
    public static async Task<string> RunCommandAsync(int adbPort, string command)
    {
        var cmd = command?.Trim() ?? string.Empty;
        if (string.IsNullOrEmpty(cmd)) return string.Empty;
        var res = await AdbTcpClient.SendShellAsync(adbPort, cmd, 5000);
        return string.IsNullOrWhiteSpace(res) ? "(no output)" : res.TrimEnd();
    }
}

internal sealed record VmFleetRow(string Name, VmFleetOwnership Status, double SizeMb)
{
    internal bool Running => Status == VmFleetOwnership.OwnedRunning;
    public override string ToString()
    {
        string key = Status switch
        {
            VmFleetOwnership.OwnedRunning => "fleet_owned_running",
            VmFleetOwnership.MatchingProcessNotOwned => "fleet_matching_not_owned",
            VmFleetOwnership.PendingOrUnverified => "fleet_reservation_unknown",
            VmFleetOwnership.StaleReservation => "fleet_stale_reservation",
            _ => "fleet_not_owned_unknown"
        };
        return $"{Localization.T(key)} · {Name} · {SizeMb:F0} MB";
    }
}

/// <summary>Fleet status uses an exact locally owned process or a read-only reservation observation.</summary>
internal static class VmFleetHelper
{
    internal static List<VmFleetRow> ListFleet(VmConfig cfg, VmController controller)
    {
        var rows = new List<VmFleetRow>();
        string root = ConfigStore.ResolveDataRoot(cfg);
        string? ownedName = controller.OwnedFleetInstance(root);
        var comparison = OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal;
        VmFleetOwnership Status(string name, string? cloneDisk) =>
            VmRuntimeReservation.ObserveFleet(root, cloneDisk, string.Equals(name, ownedName, comparison));
        var mainDisk = StorageEngine.GetDiskPath(cfg);
        long mainBytes = File.Exists(mainDisk) ? new FileInfo(mainDisk).Length : 0;
        rows.Add(new VmFleetRow("default", Status("default", null), mainBytes / (1024.0 * 1024.0)));

        foreach (var inst in VmInstanceManager.ListInstances(cfg))
        {
            if (string.Equals(inst.Name, "default", StringComparison.OrdinalIgnoreCase)) continue;
            rows.Add(new VmFleetRow(inst.Name, Status(inst.Name, inst.DiskPath), inst.SizeBytes / (1024.0 * 1024.0)));
        }
        return rows;
    }
}

/// <summary>
/// Bounded rolling clipboard history (last 20 items) with safe smart-paste into Android.
/// </summary>
public sealed class ClipboardHistoryStore
{
    private readonly List<(string Text, bool Guest)> _items = new();
    private const int MaxItems = 20;
    public IReadOnlyList<string> Items => _items.Select(x => x.Text).ToArray();

    public bool Add(string? text, bool fromGuest = false)
    {
        if (!VmDataSharingPolicy.AcceptClipboard(text)) return false;
        string value = text!;
        bool manual = _items.Any(x => !x.Guest && string.Equals(x.Text, value, StringComparison.Ordinal));
        _items.RemoveAll(x => string.Equals(x.Text, value, StringComparison.Ordinal));
        _items.Insert(0, (value, fromGuest && !manual));
        if (_items.Count > MaxItems) _items.RemoveRange(MaxItems, _items.Count - MaxItems);
        return true;
    }

    public void Clear() => _items.Clear();
    public void ClearGuestItems() => _items.RemoveAll(x => x.Guest);

    public static Task<string> SmartPasteToGuestAsync(int adbPort, string text) =>
        GuestPowerTools.PushClipboardToGuestAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), adbPort, text);
}

/// <summary>
/// One-click Android Quick Control Center toggles (Dark Mode, Wi-Fi, Airplane, DND, Font Scale, Animation Speed).
/// </summary>
public static class AndroidQuickControlsHelper
{
    public static async Task<string> SetDarkModeAsync(int adbPort, bool enable)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "cmd", "uimode", "night", enable ? "yes" : "no" });
        return enable ? "Android Dark Mode ON." : "Android Dark Mode OFF.";
    }

    public static async Task<string> SetWifiAsync(int adbPort, bool enable)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "svc", "wifi", enable ? "enable" : "disable" });
        return enable ? "Guest Wi-Fi enabled." : "Guest Wi-Fi disabled.";
    }

    public static async Task<string> SetAirplaneModeAsync(int adbPort, bool enable)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "airplane_mode_on", enable ? "1" : "0" });
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "am", "broadcast", "-a", "android.intent.action.AIRPLANE_MODE", "--ez", "state", enable ? "true" : "false" });
        return enable ? "Airplane Mode ON." : "Airplane Mode OFF.";
    }

    public static async Task<string> SetDndAsync(int adbPort, bool enable)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "cmd", "notification", "set_dnd", enable ? "priority" : "off" });
        return enable ? "Do Not Disturb ON." : "Do Not Disturb OFF.";
    }

    public static async Task<string> SetFontScaleAsync(int adbPort, double scale)
    {
        var val = Math.Clamp(scale, 0.75, 1.5).ToString("F2", CultureInfo.InvariantCulture);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "settings", "put", "system", "font_scale", val });
        return $"Android font scale set to {val}x.";
    }

    public static async Task<string> SetAnimationScaleAsync(int adbPort, double scale)
    {
        var val = Math.Clamp(scale, 0.0, 1.5).ToString("F1", CultureInfo.InvariantCulture);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        foreach (var k in new[] { "window_animation_scale", "transition_animation_scale", "animator_duration_scale" })
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", k, val });
        return scale == 0.0 ? "Animations OFF (instant UI speed)." : $"Animation scale set to {val}x.";
    }
}

/// <summary>
/// Batch APK installer (multi-select with pre-flight scan) &amp; 1-click backup of all user-installed APKs.
/// </summary>
public static class BatchApkHelper
{
    public static async Task<string> InstallBatchAsync(int adbPort, IReadOnlyList<string> apkPaths, Action<string>? onProgress)
    {
        if (apkPaths.Count == 0) return "No APKs selected.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{adbPort}";
        int ok = 0, fail = 0;
        for (int i = 0; i < apkPaths.Count; i++)
        {
            var apk = apkPaths[i];
            if (!File.Exists(apk) || !apk.EndsWith(".apk", StringComparison.OrdinalIgnoreCase)) continue;
            var scan = ApkPreflightScanner.Inspect(apk);
            onProgress?.Invoke($"[{i + 1}/{apkPaths.Count}] {Path.GetFileName(apk)} · {scan.ToSummaryLine()}");
            var res = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "install", "-r", apk });
            if (res.Contains("Success", StringComparison.OrdinalIgnoreCase)) ok++; else fail++;
        }
        return $"Batch install complete: {ok} succeeded, {fail} failed.";
    }

    public static async Task<string> BackupAllUserApksAsync(VmConfig cfg, Action<string>? onProgress)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var raw = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "pm", "list", "packages", "-3" });
        var pkgs = raw.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
            .Select(l => l.Replace("package:", "").Trim())
            .Where(AutoProfileStore.IsValidPackage)
            .ToList();
        if (pkgs.Count == 0) return "No user-installed APKs found to back up.";

        var outDir = Path.Combine(cfg.SharedFolderPath, "ApkBackups", DateTime.Now.ToString("yyyyMMdd-HHmm"));
        Directory.CreateDirectory(outDir);
        int saved = 0;
        long totalBytes = 0;
        for (int i = 0; i < pkgs.Count; i++)
        {
            var pkg = pkgs[i];
            onProgress?.Invoke($"Backing up {i + 1}/{pkgs.Count}: {pkg}");
            var pathOut = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "shell", "pm", "path", pkg });
            var remote = pathOut.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
                .Select(l => l.Replace("package:", "").Trim())
                .FirstOrDefault(l => l.EndsWith("base.apk", StringComparison.OrdinalIgnoreCase) || l.EndsWith(".apk", StringComparison.OrdinalIgnoreCase));
            if (string.IsNullOrEmpty(remote)) continue;
            var local = Path.Combine(outDir, $"{pkg}.apk");
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", serial, "pull", remote, local });
            if (File.Exists(local)) { saved++; totalBytes += new FileInfo(local).Length; }
        }
        return $"Backed up {saved}/{pkgs.Count} APK(s) ({totalBytes / (1024.0 * 1024.0):F1} MB) → ApkBackups/{Path.GetFileName(outDir)}";
    }
}

public sealed record FormFactorPreset(string Id, string Label, int Width, int Height, int Dpi);

/// <summary>
/// One-click device form-factor &amp; aspect-ratio presets (Phone, Foldable, Tablet, Desktop, Ultrawide).
/// </summary>
public static class FormFactorHelper
{
    public static readonly IReadOnlyList<FormFactorPreset> Presets = new[]
    {
        new FormFactorPreset("phone", "Phone 9:20", 1080, 2400, 420),
        new FormFactorPreset("fold", "Foldable", 1812, 2176, 400),
        new FormFactorPreset("tablet", "Tablet 4:3", 1920, 1440, 280),
        new FormFactorPreset("desktop", "Desktop 16:9", 1920, 1080, 240),
        new FormFactorPreset("ultrawide", "Ultrawide 21:9", 2560, 1080, 240),
    };

    public static async Task<string> ApplyPresetAsync(int adbPort, string presetId)
    {
        var preset = Presets.FirstOrDefault(p => string.Equals(p.Id, presetId, StringComparison.OrdinalIgnoreCase));
        if (preset == null) return await DynamicDisplayResizer.ResetAsync(adbPort);
        return await DynamicDisplayResizer.ApplyAsync(adbPort, preset.Width, preset.Height, preset.Dpi);
    }
}

public sealed record DiagnosticsCheckItem(string Category, string Name, string Status, string Detail);

public sealed class DiagnosticsReport
{
    public List<DiagnosticsCheckItem> Items { get; set; } = new();
    public int PassCount => Items.Count(i => i.Status == "PASS");
    public int WarnCount => Items.Count(i => i.Status == "WARN");
    public int FailCount => Items.Count(i => i.Status == "FAIL");
    public string SummaryLine => $"Self-Test: {PassCount} PASS · {WarnCount} WARN · {FailCount} FAIL";

    public string FormatReport()
    {
        var sb = new StringBuilder();
        sb.AppendLine($"Telos Android VM Diagnostics — {DateTime.Now:yyyy-MM-dd HH:mm:ss}");
        sb.AppendLine($"Host: {PlatformInfo.HostRid} | App v{UpdateEngine.GetRunningAppVersion()} | {SummaryLine}");
        sb.AppendLine(new string('-', 62));
        foreach (var item in Items)
            sb.AppendLine($"[{item.Status,-4}] {item.Category,-10} | {item.Name,-24} | {item.Detail}");
        return sb.ToString();
    }
}

/// <summary>
/// One-click system diagnostics self-test covering QEMU, hypervisor, ADB, disk space,
/// folder writability, local port conflicts, GitHub API reachability, and VM images.
/// </summary>
public static class DiagnosticsRunner
{
    public static async Task<DiagnosticsReport> RunFullSelfTestAsync(VmConfig cfg)
    {
        var report = new DiagnosticsReport();

        // 1. OS & App writability
        var (ro, roReason) = ConfigStore.CheckPortableWritability();
        bool isPortable = string.Equals(cfg.InstallMode, "portable", StringComparison.OrdinalIgnoreCase);
        if (ro && isPortable)
            report.Items.Add(new DiagnosticsCheckItem("Storage", "Portable Folder", "FAIL", roReason));
        else if (ro)
            report.Items.Add(new DiagnosticsCheckItem("Storage", "App Folder", "WARN", "Read-only app folder (safe because Installed mode is active)"));
        else
            report.Items.Add(new DiagnosticsCheckItem("Storage", "App Folder", "PASS", $"Writable ({ConfigStore.AppBaseDir})"));

        var dataRoot = ConfigStore.ResolveDataRoot(cfg);
        bool dataWritable = ConfigStore.IsDirectoryWritable(dataRoot);
        report.Items.Add(new DiagnosticsCheckItem("Storage", "Data Directory", dataWritable ? "PASS" : "FAIL",
            dataWritable ? $"Writable ({dataRoot})" : $"NOT writable ({dataRoot})"));

        // 2. Free disk space
        try
        {
            var rootPath = Path.GetPathRoot(Path.GetFullPath(dataRoot));
            if (!string.IsNullOrEmpty(rootPath))
            {
                var drive = new DriveInfo(rootPath);
                var freeGb = drive.AvailableFreeSpace / (1024.0 * 1024.0 * 1024.0);
                var status = freeGb >= 20 ? "PASS" : freeGb >= 8 ? "WARN" : "FAIL";
                report.Items.Add(new DiagnosticsCheckItem("Storage", "Free Disk Space", status, $"{freeGb:F1} GB free on {drive.Name}"));
            }
        }
        catch (Exception ex)
        {
            report.Items.Add(new DiagnosticsCheckItem("Storage", "Free Disk Space", "WARN", ex.Message));
        }

        // 3. Prerequisites (QEMU, qemu-img, ADB, scrcpy, Hypervisor)
        var prereq = await Task.Run(PrereqManager.Probe);
        foreach (var item in prereq.Items)
        {
            bool optional = item.Name.Contains("optional", StringComparison.OrdinalIgnoreCase);
            var st = item.Found ? "PASS" : optional ? "WARN" : "FAIL";
            report.Items.Add(new DiagnosticsCheckItem("Backend", item.Name, st, item.Detail));
        }

        // 4. Binary version checks
        var qemu = PlatformInfo.ResolveTool(PlatformInfo.QemuBinaryName);
        if (File.Exists(qemu) || !Path.IsPathRooted(qemu))
        {
            var qVer = await RunVersionLineAsync(qemu, "--version");
            report.Items.Add(new DiagnosticsCheckItem("Version", "QEMU Version",
                string.IsNullOrWhiteSpace(qVer) ? "WARN" : "PASS",
                string.IsNullOrWhiteSpace(qVer) ? "Could not query --version" : qVer));
        }

        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var aVer = await RunVersionLineAsync(adb, "version");
        report.Items.Add(new DiagnosticsCheckItem("Version", "ADB Version",
            string.IsNullOrWhiteSpace(aVer) ? "WARN" : "PASS",
            string.IsNullOrWhiteSpace(aVer) ? "Could not query adb version" : aVer));

        // 5. Local TCP port checks (warn if already occupied by another process)
        bool checkAdbPort = GuestNetworkPolicy.AllowsAdb(GuestNetworkPolicy.Resolve(cfg.NetworkThrottleProfile, cfg.VpnKillSwitchEnabled));
        foreach (var (label, port) in checkAdbPort ? new[] { ("ADB Port", cfg.AdbPort), ("VNC Port", cfg.VncPort) } : new[] { ("VNC Port", cfg.VncPort) })
        {
            bool free = IsLocalPortFree(port);
            report.Items.Add(new DiagnosticsCheckItem("Network", label, free ? "PASS" : "WARN",
                free ? $"127.0.0.1:{port} available" : $"127.0.0.1:{port} currently in use (VM may be running)"));
        }

        // 6. DNS + GitHub Releases HTTPS reachability
        try
        {
            var ips = await System.Net.Dns.GetHostAddressesAsync("api.github.com");
            report.Items.Add(new DiagnosticsCheckItem("Network", "DNS (api.github.com)", ips.Length > 0 ? "PASS" : "FAIL",
                ips.Length > 0 ? $"Resolved ({ips[0]})" : "No addresses returned"));
        }
        catch (Exception ex)
        {
            report.Items.Add(new DiagnosticsCheckItem("Network", "DNS (api.github.com)", "FAIL", ex.Message));
        }

        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(6) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("TelosAndroidVm-Diagnostics/2.0");
            using var resp = await http.GetAsync("https://api.github.com/rate_limit");
            report.Items.Add(new DiagnosticsCheckItem("Network", "GitHub HTTPS", resp.IsSuccessStatusCode ? "PASS" : "WARN",
                $"HTTP {(int)resp.StatusCode} {resp.ReasonPhrase}"));
        }
        catch (Exception ex)
        {
            report.Items.Add(new DiagnosticsCheckItem("Network", "GitHub HTTPS", "FAIL", ex.Message));
        }

        // 7. VM Disk & Android image presence
        var vaultPath = Path.Combine(dataRoot, "instances", cfg.ActiveInstanceName, "android-vault.qcow2");
        if (!File.Exists(vaultPath)) vaultPath = Path.Combine(dataRoot, "vault", "android-vault.qcow2");
        bool vaultOk = File.Exists(vaultPath);
        report.Items.Add(new DiagnosticsCheckItem("VM", "Encrypted Vault Disk", vaultOk ? "PASS" : "WARN",
            vaultOk ? $"{vaultPath} ({new FileInfo(vaultPath).Length / (1024.0 * 1024.0):F1} MB)" : "Not created yet (run Auto-Setup on Home)"));

        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var sysImg = Path.Combine(dataRoot, "images", $"android-system-{PlatformInfo.GuestArch}{ext}");
        bool imgOk = File.Exists(sysImg) || (!string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath) && File.Exists(cfg.CustomAndroidImagePath));
        report.Items.Add(new DiagnosticsCheckItem("VM", "Android System Image", "WARN",
            Localization.T(cfg.BootFromInstalledDiskOnly ? "image_disk_only" :
                imgOk ? "image_present_pending" : "image_missing")));

        return report;
    }

    private static bool IsLocalPortFree(int port)
    {
        try
        {
            var listener = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, port);
            listener.Start();
            listener.Stop();
            return true;
        }
        catch
        {
            return false;
        }
    }

    private static async Task<string> RunVersionLineAsync(string exe, string arg)
    {
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = exe,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            psi.ArgumentList.Add(arg);
            using var p = Process.Start(psi);
            if (p == null) return string.Empty;
            var stdout = await p.StandardOutput.ReadToEndAsync();
            using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(4));
            await p.WaitForExitAsync(cts.Token);
            return stdout.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries).FirstOrDefault()?.Trim() ?? string.Empty;
        }
        catch
        {
            return string.Empty;
        }
    }
}

// =====================================================================
// SUPER PACK: Browser Remote View (LAN/QR), Disposable Sandbox,
// Shareable .tpreset Profiles, Smart RAM Guard & Snapshot Rotation,
// App Continuity Media Suite, and Built-in QA & Testing Lab.
// =====================================================================

/// <summary>
/// Serves a token-authenticated LAN/Wi-Fi web remote for viewing and controlling the running Android VM
/// from any phone, tablet, or smart TV browser with zero client installation.
/// </summary>
public sealed class BrowserRemoteViewServer : IDisposable
{
    private LanSessionSafety? _session;
    private readonly SemaphoreSlim _clientSlots = new(8, 8);
    private string _activeUrl = string.Empty;
    public bool IsRunning => _session?.IsRunning == true;
    public string ActiveUrl => IsRunning ? _activeUrl : string.Empty;
    internal event Action? Ended;

    internal (string Url, Avalonia.Media.Imaging.WriteableBitmap? QrBitmap) Start(LanGuestLease guest, bool lan)
    {
        Stop();
        if (!guest.IsReady) throw new InvalidOperationException("The selected VM is not ready.");
        var address = LanSessionSafety.SelectAddress(lan);
        var sessionToken = Convert.ToHexString(System.Security.Cryptography.RandomNumberGenerator.GetBytes(16)).ToLowerInvariant();
        string language = LanLocalization.LanguageCode(Localization.CurrentCode);
        var listener = new TcpListener(address, 0);
        try
        {
            listener.Start();
            var session = new LanSessionSafety(listener, guest);
            _session = session;
            int port = ((IPEndPoint)listener.LocalEndpoint).Port;
            _activeUrl = $"http://{address}:{port}/?token={sessionToken}";
            _ = Task.Run(() => MonitorAsync(session, guest));
            _ = Task.Run(() => AcceptLoopAsync(listener, sessionToken, session, language));
            return (_activeUrl, TelosQrEncoder.RenderBitmap(_activeUrl, scale: 5));
        }
        catch { listener.Stop(); Stop(); throw; }
    }

    private async Task MonitorAsync(LanSessionSafety session, LanGuestLease guest)
    {
        await session.MonitorAsync(async ct =>
        {
            var run = GuestTelosInstaller.ForPort(PlatformInfo.ResolveTool(PlatformInfo.AdbName), guest.Port);
            var result = await run(["get-state"], TimeSpan.FromSeconds(3), ct);
            return result.ExitCode == 0 && result.Stdout.Trim() == "device";
        });
        Ended?.Invoke();
    }

    public void Stop()
    {
        var old = Interlocked.Exchange(ref _session, null);
        _activeUrl = string.Empty;
        old?.Dispose();
    }

    public void Dispose() => Stop();

    private async Task AcceptLoopAsync(TcpListener listener, string sessionToken, LanSessionSafety session, string language)
    {
        var ct = session.Token;
        while (!ct.IsCancellationRequested)
        {
            TcpClient? client = null;
            try
            {
                client = await listener.AcceptTcpClientAsync(ct);
                if (!_clientSlots.Wait(0)) { client.Dispose(); continue; }
                _ = ServeClientAsync(client, sessionToken, session, language);
            }
            catch (OperationCanceledException) { client?.Dispose(); break; }
            catch { client?.Dispose(); session.Stop(); break; }
        }
    }

    private async Task ServeClientAsync(TcpClient client, string sessionToken, LanSessionSafety session, string language)
    {
        try
        {
            using var deadline = CancellationTokenSource.CreateLinkedTokenSource(session.Token);
            deadline.CancelAfter(TimeSpan.FromSeconds(20));
            await HandleClientAsync(client, sessionToken, session, language, deadline.Token);
        }
        catch (Exception ex) when (ex is IOException or SocketException or OperationCanceledException or ObjectDisposedException or UriFormatException) { }
        finally { client.Dispose(); _clientSlots.Release(); }
    }

    private async Task HandleClientAsync(TcpClient client, string sessionToken, LanSessionSafety session, string language, CancellationToken ct)
    {
        session.EnsureReady();
        string T(string key) => LanLocalization.Get(language, key);
        int adbPort = session.Port;
        using (client)
        {
            client.ReceiveTimeout = 5000;
            client.SendTimeout = 8000;
            await using var stream = client.GetStream();
            using var headerDeadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
            headerDeadline.CancelAfter(TimeSpan.FromSeconds(5));
            var request = await LanSessionSafety.ReadEmptyBodyRequestAsync(stream, headerDeadline.Token);
            if (request == null) return;
            var (method, rawTarget) = request.Value;
            var path = rawTarget.Split('?', 2)[0];
            if (!LanSessionSafety.TryParseQuery(rawTarget, out var query)) return;

            // Constant-time session token validation on every route
            if (!VmHostSafety.QueryTokenMatches(rawTarget, "token", sessionToken))
            {
                await WriteResponseAsync(stream, "403 Forbidden", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes(T("lan_remote_forbidden")), ct);
                return;
            }

            session.EnsureReady();
            ct.ThrowIfCancellationRequested();
            // State-changing remote actions are explicit POST requests, never GET/prefetch.
            if ((path is "/tap" or "/key" or "/text") && method != "POST")
            {
                await WriteResponseAsync(stream, "405 Method Not Allowed", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes(T("lan_remote_post")), ct);
                return;
            }
            if (path == "/frame.png" && method == "GET")
            {
                var png = await CaptureGuestPngAsync(adbPort, ct);
                if (png.Length > 0)
                    await WriteResponseAsync(stream, "200 OK", "image/png", png, ct);
                else
                {
                    await WriteResponseAsync(stream, "503 Service Unavailable", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes(T("lan_remote_no_frame")), ct);
                    session.Stop();
                }
                return;
            }

            if (path == "/tap")
            {
                if (!TryReadRange(query, "x", 0, 4096, out int x) || !TryReadRange(query, "y", 0, 4096, out int y))
                { await BadActionAsync(stream, ct); return; }
                bool ok = await SendRemoteInputAsync(adbPort, ["shell", "input", "tap", x.ToString(), y.ToString()], ct);
                await WriteActionResultAsync(stream, ok, ct);
                if (!ok) session.Stop();
                return;
            }

            if (path == "/key")
            {
                if (!TryReadRange(query, "code", 1, 300, out int code))
                { await BadActionAsync(stream, ct); return; }
                bool ok = await SendRemoteInputAsync(adbPort, ["shell", "input", "keyevent", code.ToString()], ct);
                await WriteActionResultAsync(stream, ok, ct);
                if (!ok) session.Stop();
                return;
            }

            if (path == "/text")
            {
                string text;
                try { text = query.TryGetValue("v", out var rawV) ? Uri.UnescapeDataString(rawV) : string.Empty; }
                catch (UriFormatException) { text = string.Empty; }
                if (text.Length > 160 || !LanSessionSafety.TryGuestText(text, out var safe))
                {
                    await WriteResponseAsync(stream, "400 Bad Request", "application/json", Encoding.UTF8.GetBytes("{\"ok\":false}"), ct);
                    return;
                }
                bool ok = await SendRemoteInputAsync(adbPort, ["shell", "input", "text", VmHostSafety.AdbShellQuote(safe)], ct);
                await WriteActionResultAsync(stream, ok, ct);
                if (!ok) session.Stop();
                return;
            }

            if (path == "/" && method == "GET")
            {
                var html = BuildRemoteHtml(sessionToken, language);
                await WriteResponseAsync(stream, "200 OK", "text/html; charset=utf-8", Encoding.UTF8.GetBytes(html), ct);
            }
            else await WriteResponseAsync(stream, "404 Not Found", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes(T("lan_not_found")), ct);
        }
    }

    private static async Task<bool> SendRemoteInputAsync(int adbPort, IReadOnlyList<string> args, CancellationToken ct)
    {
        var run = GuestTelosInstaller.ForPort(PlatformInfo.ResolveTool(PlatformInfo.AdbName), adbPort);
        var result = await run(args, TimeSpan.FromSeconds(10), ct);
        return result.ExitCode == 0;
    }

    private static Task WriteActionResultAsync(NetworkStream stream, bool ok, CancellationToken ct) =>
        WriteResponseAsync(stream, ok ? "200 OK" : "503 Service Unavailable", "application/json",
            Encoding.UTF8.GetBytes(ok ? "{\"ok\":true}" : "{\"ok\":false}"), ct);

    private static bool TryReadRange(Dictionary<string, string> q, string key, int min, int max, out int value)
    {
        value = 0;
        return q.TryGetValue(key, out var raw) && int.TryParse(raw,
            System.Globalization.NumberStyles.None, System.Globalization.CultureInfo.InvariantCulture, out value)
            && value >= min && value <= max;
    }

    private static Task BadActionAsync(NetworkStream stream, CancellationToken ct) =>
        WriteResponseAsync(stream, "400 Bad Request", "application/json", Encoding.UTF8.GetBytes("{\"ok\":false}"), ct);

    private static async Task<byte[]> CaptureGuestPngAsync(int adbPort, CancellationToken ct)
    {
        try
        {
            var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
            var psi = new ProcessStartInfo
            {
                FileName = adb,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            foreach (var a in new[] { "-s", $"127.0.0.1:{adbPort}", "exec-out", "screencap", "-p" })
                psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            if (p == null) return Array.Empty<byte>();
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(TimeSpan.FromSeconds(4));
            var stderr = p.StandardError.ReadToEndAsync(cts.Token);
            try
            {
                using var ms = new MemoryStream();
                var buffer = new byte[64 * 1024];
                while (true)
                {
                    int n = await p.StandardOutput.BaseStream.ReadAsync(buffer, cts.Token);
                    if (n == 0) break;
                    if (ms.Length + n > 32L * 1024 * 1024) throw new IOException("Guest screenshot exceeds the safe frame size.");
                    ms.Write(buffer, 0, n);
                }
                await p.WaitForExitAsync(cts.Token);
                _ = await stderr;
                return p.ExitCode == 0 ? ms.ToArray() : Array.Empty<byte>();
            }
            catch
            {
                cts.Cancel();
                try { if (!p.HasExited) p.Kill(entireProcessTree: true); } catch { }
                try { _ = await stderr; } catch { }
                return Array.Empty<byte>();
            }
        }
        catch { return Array.Empty<byte>(); }
    }

    private static async Task WriteResponseAsync(NetworkStream s, string status, string contentType, byte[] body, CancellationToken ct)
    {
        var head = $"HTTP/1.1 {status}\r\nContent-Type: {contentType}\r\nContent-Length: {body.Length}\r\nConnection: close\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nCache-Control: no-store\r\nX-Frame-Options: DENY\r\n\r\n";
        var hb = Encoding.ASCII.GetBytes(head);
        await s.WriteAsync(hb, ct);
        await s.WriteAsync(body, ct);
    }

    private static string BuildRemoteHtml(string token, string language)
    {
        string H(string key) => LanLocalization.Html(language, key);
        string J(string key) => LanLocalization.Js(language, key);
        return
        $"<!doctype html><html lang='{language}'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>" +
        $"<title>Telos Android VM · {H("lan_remote_title")}</title>" +
        "<style>body{margin:0;background:#090d16;color:#f3f4f6;font-family:system-ui,sans-serif;text-align:center}" +
        "#bar{display:flex;flex-wrap:wrap;gap:6px;justify-content:center;padding:8px;background:#0f172a;border-bottom:1px solid #1f2937}" +
        "button{background:#1e293b;color:#e2e8f0;border:1px solid #334155;border-radius:8px;padding:7px 11px;font-size:13px}" +
        "input{background:#020617;color:#f3f4f6;border:1px solid #334155;border-radius:8px;padding:7px;width:160px}" +
        "#scr{max-width:100vw;max-height:80vh;margin:8px auto;display:block;border-radius:10px;border:1px solid #1e293b}</style></head><body>" +
        $"<div id='bar'><button onclick='k(4)'>◀ {H("lan_remote_back")}</button><button onclick='k(3)'>● {H("lan_remote_home")}</button><button onclick='k(187)'>■ {H("lan_remote_recents")}</button>" +
        $"<button onclick='k(85)'>⏯ {H("lan_remote_media")}</button><button aria-label='{H("lan_volume_down")}' title='{H("lan_volume_down")}' onclick='k(25)'>🔉</button><button aria-label='{H("lan_volume_up")}' title='{H("lan_volume_up")}' onclick='k(24)'>🔊</button>" +
        $"<input id='tx' maxlength='160' placeholder='{H("lan_send_placeholder")}'><button onclick='st()'>{H("lan_send")}</button></div><p id='status'>{H("lan_remote_notice")}</p>" +
        "<img id='scr' alt='Telos Android VM'/>" +
        "<script>const T='" + token + "';const img=document.getElementById('scr');let live=true,frameUrl=null;" +
        "function stop(){live=false;if(frameUrl)URL.revokeObjectURL(frameUrl);img.removeAttribute('src');document.getElementById('status').textContent=" + J("lan_session_ended") + ";document.querySelectorAll('button,input').forEach(e=>e.disabled=true)}" +
        "async function tick(){if(!live)return;try{const r=await fetch('/frame.png?token='+T,{cache:'no-store'});if(!r.ok){stop();return}const next=URL.createObjectURL(await r.blob());if(!live){URL.revokeObjectURL(next);return}if(frameUrl)URL.revokeObjectURL(frameUrl);frameUrl=next;img.src=next;setTimeout(tick,650)}catch{stop()}}tick();" +
        "async function action(path){if(!live)return false;try{const r=await fetch(path,{method:'POST'});if(r.status===400){document.getElementById('status').textContent=" + J("lan_input_rejected") + ";return false}if(!r.ok){stop();return false}return true}catch{stop();return false}}" +
        "function k(c){action('/key?token='+T+'&code='+c)}" +
        "async function st(){const v=document.getElementById('tx');if(v.value&&await action('/text?token='+T+'&v='+encodeURIComponent(v.value)))v.value=''}" +
        "img.addEventListener('click',e=>{if(!live||!img.naturalWidth)return;const r=img.getBoundingClientRect();" +
        "const x=Math.round((e.clientX-r.left)*img.naturalWidth/r.width),y=Math.round((e.clientY-r.top)*img.naturalHeight/r.height);" +
        "action('/tap?token='+T+'&x='+x+'&y='+y)});</script></body></html>";
    }
}

/// <summary>
/// Manages 1-click ephemeral throwaway Android sandbox sessions that auto-wipe cleanly on destroy.
/// </summary>
public static class DisposableSandboxManager
{
    public static string SandboxBaseRoot => Path.Combine(Path.GetTempPath(), "TelosSandbox");

    public static (string InstanceName, string SandboxDir) CreateEphemeralConfig(VmConfig baseCfg)
    {
        var id = "sbx-" + Convert.ToHexString(System.Security.Cryptography.RandomNumberGenerator.GetBytes(3)).ToLowerInvariant();
        var dir = Path.Combine(SandboxBaseRoot, id);
        Directory.CreateDirectory(dir);
        var cfg = JsonSerializer.Deserialize<VmConfig>(JsonSerializer.Serialize(baseCfg)) ?? new VmConfig();
        cfg.ActiveInstanceName = id;
        ConfigStore.ResetSharingForNewInstance(cfg);
        cfg.IncognitoMode = true;
        cfg.VpnKillSwitchEnabled = true;
        cfg.PrivacyShutterActive = true;
        cfg.PrivateDnsMode = "adguard";
        cfg.SharedFolderPath = Path.Combine(dir, "shared");
        Directory.CreateDirectory(cfg.SharedFolderPath);
        File.WriteAllText(Path.Combine(dir, "sandbox.json"), JsonSerializer.Serialize(cfg, new JsonSerializerOptions { WriteIndented = true }));
        return (id, dir);
    }

    public static string DestroyAllSandboxes()
    {
        try
        {
            var baseFull = Path.GetFullPath(SandboxBaseRoot);
            if (!Directory.Exists(baseFull)) return "No active disposable sandboxes to wipe.";
            int count = 0;
            foreach (var dir in Directory.GetDirectories(baseFull))
            {
                var full = Path.GetFullPath(dir);
                if (!full.StartsWith(baseFull + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase)) continue;
                Directory.Delete(full, recursive: true);
                count++;
            }
            return $"Wiped {count} disposable sandbox folder(s) cleanly.";
        }
        catch (Exception ex)
        {
            return $"Sandbox wipe warning: {ex.Message}";
        }
    }
}

public sealed class TelosPresetProfile
{
    public string Name { get; set; } = "Custom";
    public string PerformanceProfile { get; set; } = "balanced";
    public int RamMb { get; set; } = 4096;
    public int CpuCores { get; set; } = 4;
    public int DisplayRefreshHz { get; set; } = 60;
    public string VncScaleQuality { get; set; } = "balanced";
    public string NetworkThrottleProfile { get; set; } = "unlimited";
    public string PrivateDnsMode { get; set; } = "off";
    public bool EcoModeEnabled { get; set; } = false;
    public bool PrivacyShutterActive { get; set; } = false;
    public bool VpnKillSwitchEnabled { get; set; } = false;
    public bool EnableBalloonReclaim { get; set; } = true;
    public double AnimationScale { get; set; } = 0.0;
    public string FormFactorId { get; set; } = "desktop";
}

/// <summary>
/// Shareable .tpreset profile bundles (Gaming 120Hz, Ultra-Light Laptop, Privacy Hardened, Tablet Productivity).
/// </summary>
public static class PresetProfileManager
{
    public static readonly IReadOnlyList<TelosPresetProfile> BuiltIns = new[]
    {
        new TelosPresetProfile
        {
            Name = "Gaming 120Hz", PerformanceProfile = "gaming", RamMb = 6144, CpuCores = 6,
            DisplayRefreshHz = 120, VncScaleQuality = "fast", NetworkThrottleProfile = "unlimited",
            AnimationScale = 0.0, FormFactorId = "desktop", EnableBalloonReclaim = false
        },
        new TelosPresetProfile
        {
            Name = "Ultra-Light Laptop", PerformanceProfile = "low-ram", RamMb = 3072, CpuCores = 2,
            DisplayRefreshHz = 60, VncScaleQuality = "balanced", EcoModeEnabled = true,
            AnimationScale = 0.0, FormFactorId = "desktop", EnableBalloonReclaim = true
        },
        new TelosPresetProfile
        {
            Name = "Privacy Hardened", PerformanceProfile = "balanced", RamMb = 4096, CpuCores = 4,
            DisplayRefreshHz = 60, VncScaleQuality = "high", PrivateDnsMode = "adguard",
            PrivacyShutterActive = true, VpnKillSwitchEnabled = true, AnimationScale = 0.5, FormFactorId = "phone"
        },
        new TelosPresetProfile
        {
            Name = "Tablet Productivity", PerformanceProfile = "balanced", RamMb = 4096, CpuCores = 4,
            DisplayRefreshHz = 60, VncScaleQuality = "high", AnimationScale = 0.5, FormFactorId = "tablet"
        }
    };

    public static async Task<string> ApplyPresetAsync(VmConfig cfg, TelosPresetProfile p, bool adbReady)
    {
        cfg.PerformanceProfile = p.PerformanceProfile is "gaming" or "balanced" or "low-ram" ? p.PerformanceProfile : "balanced";
        cfg.RamMb = Math.Clamp(p.RamMb, 2048, 32768);
        cfg.CpuCores = Math.Clamp(p.CpuCores, 1, Math.Max(2, Environment.ProcessorCount));
        cfg.DisplayRefreshHz = p.DisplayRefreshHz is 60 or 90 or 120 or 144 ? p.DisplayRefreshHz : 60;
        cfg.VncScaleQuality = p.VncScaleQuality is "high" or "balanced" or "fast" ? p.VncScaleQuality : "balanced";
        cfg.NetworkThrottleProfile = p.NetworkThrottleProfile is "unlimited" or "4g" or "3g" or "restricted" or "offline" ? p.NetworkThrottleProfile : "restricted";
        cfg.PrivateDnsMode = p.PrivateDnsMode is "off" or "adguard" or "cloudflare" or "custom" ? p.PrivateDnsMode : "off";
        cfg.EcoModeEnabled = p.EcoModeEnabled;
        cfg.PrivacyShutterActive = p.PrivacyShutterActive;
        cfg.VpnKillSwitchEnabled = p.VpnKillSwitchEnabled;
        cfg.EnableBalloonReclaim = p.EnableBalloonReclaim;
        ConfigStore.Save(cfg);

        if (adbReady)
        {
            await AndroidQuickControlsHelper.SetAnimationScaleAsync(cfg.AdbPort, p.AnimationScale);
            await FormFactorHelper.ApplyPresetAsync(cfg.AdbPort, p.FormFactorId);
        }
        return NetText.T(NetId.PresetApplied, p.Name, cfg.RamMb, cfg.CpuCores, cfg.DisplayRefreshHz, p.FormFactorId);
    }

    public static void ExportPreset(TelosPresetProfile p, string filePath) =>
        File.WriteAllText(filePath, JsonSerializer.Serialize(p, new JsonSerializerOptions { WriteIndented = true }));

    public static TelosPresetProfile ImportPreset(string filePath)
    {
        var json = File.ReadAllText(filePath);
        if (json.Length > 64 * 1024) throw new InvalidDataException("Preset file too large.");
        return JsonSerializer.Deserialize<TelosPresetProfile>(json, new JsonSerializerOptions { PropertyNameCaseInsensitive = true })
            ?? throw new InvalidDataException("Invalid .tpreset JSON.");
    }
}

/// <summary>
/// Smart RAM Guard (auto-reclaims VM RAM when host free memory runs low) &amp; Snapshot Rotation (keep newest N).
/// </summary>
public static class RamGuardAndRotationHelper
{
    public static double GetHostAvailableRamMb()
    {
        try
        {
            if (PlatformInfo.IsLinux && File.Exists("/proc/meminfo"))
            {
                foreach (var line in File.ReadLines("/proc/meminfo"))
                {
                    if (line.StartsWith("MemAvailable:", StringComparison.Ordinal))
                    {
                        var kb = line.Split(' ', StringSplitOptions.RemoveEmptyEntries).Skip(1).FirstOrDefault();
                        if (long.TryParse(kb, out var val)) return val / 1024.0;
                    }
                }
            }
            var gcInfo = GC.GetGCMemoryInfo();
            if (gcInfo.TotalAvailableMemoryBytes > 0)
                return Math.Max(0, (gcInfo.TotalAvailableMemoryBytes - gcInfo.MemoryLoadBytes) / (1024.0 * 1024.0));
        }
        catch { }
        return 4096;
    }

    public static int RotateOldSnapshots(VmConfig cfg, int keepNewest = 5)
    {
        keepNewest = Math.Clamp(keepNewest, 1, 50);
        var dir = NamedSnapshotManager.GetDir(cfg);
        if (!Directory.Exists(dir)) return 0;
        var baseFull = Path.GetFullPath(dir);
        var files = new DirectoryInfo(baseFull).GetFiles("*.json")
            .OrderByDescending(f => f.LastWriteTimeUtc)
            .ToList();
        int deleted = 0;
        foreach (var oldMeta in files.Skip(keepNewest))
        {
            var stem = Path.GetFileNameWithoutExtension(oldMeta.Name);
            foreach (var ext in new[] { ".json", ".png", ".qcow2" })
            {
                var candidate = Path.GetFullPath(Path.Combine(baseFull, stem + ext));
                if (candidate.StartsWith(baseFull + Path.DirectorySeparatorChar, StringComparison.OrdinalIgnoreCase) && File.Exists(candidate))
                {
                    try { File.Delete(candidate); } catch { }
                }
            }
            deleted++;
        }
        return deleted;
    }
}

/// <summary>
/// PC-to-Android Media Continuity Controls (Play/Pause, Prev/Next, Vol, Mute, Now Playing reader) &amp; File Drop Queue.
/// </summary>
public static class ContinuityMediaHelper
{
    public static async Task<string> SendMediaKeyAsync(int adbPort, int keyEventCode, string label)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "input", "keyevent", keyEventCode.ToString() });
        return $"Sent media key: {label}";
    }

    public static async Task<string> GetNowPlayingAsync(int adbPort)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var raw = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "dumpsys", "media_session" });
        var desc = Regex.Match(raw, @"metadata:[^\n]*description=([^\r\n]+)").Groups[1].Value.Trim();
        var state = Regex.Match(raw, @"state=PlaybackState\s*\{state=(\d)").Groups[1].Value;
        var stLabel = state == "3" ? "Playing" : state == "2" ? "Paused" : "Idle";
        return string.IsNullOrEmpty(desc) ? $"Media status: {stLabel}" : $"{stLabel}: {desc}";
    }
}

/// <summary>
/// Built-in QA &amp; Testing Lab: Monkey crash hunter, validated deep-link launcher, and screenshot before/after diff.
/// </summary>
public static class QaTestingLab
{
    public static async Task<string> RunMonkeyCrashHunterAsync(int adbPort, string packageName, int events = 150)
    {
        if (!AutoProfileStore.IsValidPackage(packageName))
            return "Invalid Android package name (use e.g. com.example.app).";
        events = Math.Clamp(events, 10, 2000);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var output = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "monkey", "-p", packageName, "-v", events.ToString() });
        var crashes = output.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
            .Where(l => l.Contains("CRASH", StringComparison.OrdinalIgnoreCase) || l.Contains("ANR", StringComparison.OrdinalIgnoreCase) || l.Contains("Exception", StringComparison.OrdinalIgnoreCase))
            .Take(8)
            .ToList();
        return crashes.Count == 0
            ? $"PASS: {packageName} survived {events} monkey events with 0 crashes/ANRs."
            : $"FAIL ({crashes.Count} issue lines):\n" + string.Join("\n", crashes);
    }

    public static async Task<string> TestDeepLinkAsync(int adbPort, string uri)
    {
        var trimmed = uri.Trim();
        if (!Uri.TryCreate(trimmed, UriKind.Absolute, out var parsed) ||
            parsed.Scheme is not ("https" or "http" or "telos" or "mailto" or "geo"))
            return "Blocked URI: only https://, http://, telos://, mailto:, and geo: schemes are allowed.";
        if (trimmed.Any(c => char.IsWhiteSpace(c) || c is ';' or '&' or '|' or '`' or '$' or '(' or ')' or '<' or '>' or '\'' or '"' or '\\'))
            return "Blocked URI: contains disallowed shell characters.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var res = await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{adbPort}", "shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", trimmed });
        return string.IsNullOrWhiteSpace(res) ? $"Launched deep link: {trimmed}" : res.Trim();
    }

    public static async Task<string> CaptureAndCompareScreenshotAsync(VmConfig cfg, bool saveAsBaseline)
    {
        var qaDir = Path.Combine(cfg.SharedFolderPath, "QaLab");
        Directory.CreateDirectory(qaDir);
        var basePath = Path.Combine(qaDir, "baseline.png");
        var afterPath = Path.Combine(qaDir, "after.png");
        var target = saveAsBaseline ? basePath : afterPath;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var psi = new ProcessStartInfo
        {
            FileName = adb, CreateNoWindow = true, UseShellExecute = false,
            RedirectStandardOutput = true, RedirectStandardError = true
        };
        foreach (var a in new[] { "-s", $"127.0.0.1:{cfg.AdbPort}", "exec-out", "screencap", "-p" })
            psi.ArgumentList.Add(a);
        using (var p = Process.Start(psi))
        {
            if (p == null) return "Could not start ADB screencap.";
            await using var fs = File.Create(target);
            await p.StandardOutput.BaseStream.CopyToAsync(fs);
            using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(6));
            await p.WaitForExitAsync(cts.Token);
        }
        if (saveAsBaseline) return $"Saved baseline screenshot ({new FileInfo(basePath).Length / 1024.0:F1} KB) → QaLab/baseline.png";
        if (!File.Exists(basePath)) return "Saved after.png — capture a baseline first to compare.";

        var b1 = await File.ReadAllBytesAsync(basePath);
        var b2 = await File.ReadAllBytesAsync(afterPath);
        int len = Math.Min(b1.Length, b2.Length);
        int diff = Math.Abs(b1.Length - b2.Length);
        for (int i = 0; i < len; i++) if (b1[i] != b2[i]) diff++;
        double pct = Math.Max(b1.Length, b2.Length) > 0 ? (diff * 100.0) / Math.Max(b1.Length, b2.Length) : 0;
        return $"Visual diff: {pct:F2}% byte variance (baseline {b1.Length / 1024} KB vs after {b2.Length / 1024} KB). Saved in QaLab/.";
    }
}




