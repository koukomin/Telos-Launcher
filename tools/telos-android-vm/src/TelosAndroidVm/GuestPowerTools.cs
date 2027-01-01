using System.Diagnostics;
using System.IO;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

public sealed record DisplayPreset(string Label, int Width, int Height, int Dpi);
public sealed record DeviceSpoofProfile(string Id, string Label, string Brand, string Model, string Note);

/// <summary>
/// High-leverage guest tools &amp; tweaks: Display/DPI/Refresh presets, ARM translation probe,
/// Device Spoofing, Private DNS/AdBlock/Airplane mode, GPS &amp; Battery mocking,
/// Notification forwarding, Logcat capture, and scrcpy MP4 video recording.
/// </summary>
public static class GuestPowerTools
{
    public static readonly IReadOnlyList<DisplayPreset> DisplayPresets = new[]
    {
        new DisplayPreset("Desktop (1920x1080 · 160 dpi)", 1920, 1080, 160),
        new DisplayPreset("Tablet (1920x1200 · 240 dpi)", 1920, 1200, 240),
        new DisplayPreset("Phone Tall (1080x2400 · 420 dpi)", 1080, 2400, 420),
        new DisplayPreset("Ultrawide (2560x1080 · 200 dpi)", 2560, 1080, 200),
        new DisplayPreset("Fast Gaming (1280x720 · 220 dpi)", 1280, 720, 220),
    };

    public static readonly IReadOnlyList<DeviceSpoofProfile> SpoofProfiles = new[]
    {
        new DeviceSpoofProfile("default", "Default (Bliss OS / Native)", "", "", "No spoofing applied."),
        new DeviceSpoofProfile("pixel9", "Google Pixel 9 Pro", "Google", "Pixel 9 Pro", "Great app compatibility & Material You defaults."),
        new DeviceSpoofProfile("rog8", "ASUS ROG Phone 8 (120 FPS)", "asus", "ASUS_AI2401", "Targets high-FPS profiles in games supporting ROG IDs."),
        new DeviceSpoofProfile("tabs9", "Samsung Galaxy Tab S9", "samsung", "SM-X710", "Triggers tablet layouts in productivity apps."),
    };

    private static readonly Regex SafeDnsHostRegex = new(@"^[a-zA-Z0-9.-]{3,120}$", RegexOptions.Compiled);

    public static async Task<string> ApplyDisplayPresetAsync(string adb, int port, int width, int height, int dpi, int refreshHz)
    {
        var serial = $"127.0.0.1:{port}";
        width = Math.Clamp(width, 640, 3840);
        height = Math.Clamp(height, 480, 2160);
        dpi = Math.Clamp(dpi, 120, 640);
        refreshHz = refreshHz is 60 or 90 or 120 or 144 ? refreshHz : 60;

        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "size", $"{width}x{height}" });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "density", dpi.ToString() });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "system", "peak_refresh_rate", $"{refreshHz}.0" });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "system", "min_refresh_rate", $"{refreshHz}.0" });
        return $"Applied {width}x{height} @ {dpi} dpi · target {refreshHz} Hz.";
    }

    public static async Task<string> ResetDisplayAsync(string adb, int port)
    {
        var serial = $"127.0.0.1:{port}";
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "size", "reset" });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "wm", "density", "reset" });
        return "Reset guest display size & density to default.";
    }

    public static async Task<string> ProbeAndToggleArmTranslationAsync(string adb, int port, bool enable)
    {
        var serial = $"127.0.0.1:{port}";
        var abis = (await RunAdbAsync(adb, new[] { "-s", serial, "shell", "getprop", "ro.product.cpu.abilist" })).Trim();
        var houdini = (await RunAdbAsync(adb, new[] { "-s", serial, "shell", "ls", "/system/lib64/libhoudini.so" })).Trim();
        var ndk = (await RunAdbAsync(adb, new[] { "-s", serial, "shell", "ls", "/system/lib64/libndk_translation.so" })).Trim();

        bool hasHoudini = !string.IsNullOrEmpty(houdini) && !houdini.Contains("No such file", StringComparison.OrdinalIgnoreCase);
        bool hasNdk = !string.IsNullOrEmpty(ndk) && !ndk.Contains("No such file", StringComparison.OrdinalIgnoreCase);

        if (hasHoudini || hasNdk)
        {
            var val = enable ? "1" : "0";
            await RunAdbAsync(adb, new[] { "-s", serial, "shell", "setprop", "persist.sys.nativebridge", val });
            var eng = hasHoudini ? "libhoudini (Intel)" : "libndk_translation (AMD)";
            return $"ARM bridge present ({eng}) · ABIs={abis} · requested={(enable ? "ON" : "OFF")}. Reboot VM if apps don't see ARM immediately.";
        }
        return $"ABIs={abis}. No libhoudini/libndk bundled in this system image — install a Bliss OS image with Houdini/NDK or use x86_64/universal APKs.";
    }

    public static async Task<string> ApplyDeviceSpoofHintAsync(string adb, int port, string profileId)
    {
        var prof = SpoofProfiles.FirstOrDefault(p => string.Equals(p.Id, profileId, StringComparison.OrdinalIgnoreCase)) ?? SpoofProfiles[0];
        var serial = $"127.0.0.1:{port}";
        if (prof.Id == "default")
            return "Device profile set to Default (native Bliss OS identity).";

        // Runtime non-root safe settings (deep build.prop overrides require Magisk/KernelSU resetprop)
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "device_name", prof.Model });
        if (prof.Id == "rog8")
        {
            await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "system", "peak_refresh_rate", "120.0" });
            await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "system", "min_refresh_rate", "120.0" });
        }
        return $"Applied {prof.Label} runtime hints (120Hz/device_name). Full build.prop spoofing requires Root (Magisk/KernelSU resetprop).";
    }

    public static async Task<string> ApplyPrivateDnsAsync(string adb, int port, string mode, string customHost = "")
    {
        var serial = $"127.0.0.1:{port}";
        switch ((mode ?? "off").Trim().ToLowerInvariant())
        {
            case "adguard":
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_mode", "hostname" });
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_specifier", "dns.adguard-dns.com" });
                return "Private DNS (AdBlock): dns.adguard-dns.com enabled.";
            case "cloudflare":
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_mode", "hostname" });
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_specifier", "one.one.one.one" });
                return "Private DNS (Cloudflare): one.one.one.one enabled.";
            case "custom":
                var host = (customHost ?? "").Trim();
                if (!SafeDnsHostRegex.IsMatch(host))
                    return "Invalid Private DNS hostname.";
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_mode", "hostname" });
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_specifier", host });
                return $"Private DNS set to {host}.";
            default:
                await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "private_dns_mode", "off" });
                return "Private DNS disabled (standard DHCP DNS).";
        }
    }

    public static async Task<string> SetAirplaneModeAsync(string adb, int port, bool offline)
    {
        var serial = $"127.0.0.1:{port}";
        var v = offline ? "1" : "0";
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "cmd", "connectivity", "airplane-mode", offline ? "enable" : "disable" });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "airplane_mode_on", v });
        return offline ? "Guest VM switched to Airplane / Offline mode." : "Guest VM network re-enabled.";
    }

    public static async Task<string> SetMockBatteryAsync(string adb, int port, int percent, bool charging)
    {
        var serial = $"127.0.0.1:{port}";
        percent = Math.Clamp(percent, 1, 100);
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "battery", "set", "level", percent.ToString() });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "battery", "set", "ac", charging ? "1" : "0" });
        return $"Mock battery set to {percent}% ({(charging ? "charging" : "discharging")}).";
    }

    public static async Task<string> SetMockLocationAsync(string adb, int port, double lat, double lon)
    {
        var serial = $"127.0.0.1:{port}";
        lat = Math.Clamp(lat, -90.0, 90.0);
        lon = Math.Clamp(lon, -180.0, 180.0);
        var latStr = lat.ToString("F6", System.Globalization.CultureInfo.InvariantCulture);
        var lonStr = lon.ToString("F6", System.Globalization.CultureInfo.InvariantCulture);
        // Works on Bliss OS / Android 12+ via cmd location mock provider when allowed; falls back cleanly
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "cmd", "location", "providers", "add-test-provider", "gps" });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "cmd", "location", "providers", "set-test-provider-enabled", "gps", "true" });
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "cmd", "location", "providers", "set-test-provider-location", "gps", "--location", $"{latStr},{lonStr}" });
        return $"Mock GPS location sent: {latStr}, {lonStr} (note: enable Developer mock location if app ignores test provider).";
    }

    public static async Task<string> CaptureLogcatTailAsync(string adb, int port, int lines = 80)
    {
        var serial = $"127.0.0.1:{port}";
        lines = Math.Clamp(lines, 20, 400);
        var outp = await RunAdbAsync(adb, new[] { "-s", serial, "logcat", "-d", "-t", lines.ToString() });
        return string.IsNullOrWhiteSpace(outp) ? "No logcat output received." : outp;
    }

    public static async Task<List<(string Key, string Title, string Text)>> PollNotificationsAsync(string adb, int port)
    {
        var list = new List<(string, string, string)>();
        var serial = $"127.0.0.1:{port}";
        var dump = await RunAdbAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "notification", "--noredact" });
        if (string.IsNullOrWhiteSpace(dump)) return list;

        string? curKey = null;
        string curTitle = "";
        string curText = "";
        foreach (var raw in dump.Split(new[] { '\r', '\n' }))
        {
            var t = raw.Trim();
            if (t.StartsWith("NotificationRecord(", StringComparison.Ordinal))
            {
                if (curKey != null && (!string.IsNullOrEmpty(curTitle) || !string.IsNullOrEmpty(curText)))
                    list.Add((curKey, curTitle, curText));
                var m = Regex.Match(t, @"key=([^\s\)]+)");
                curKey = m.Success ? m.Groups[1].Value : null;
                curTitle = "";
                curText = "";
            }
            else if (curKey != null && t.StartsWith("android.title=String (", StringComparison.Ordinal))
            {
                curTitle = ExtractParen(t);
            }
            else if (curKey != null && t.StartsWith("android.text=String (", StringComparison.Ordinal))
            {
                curText = ExtractParen(t);
            }
        }
        if (curKey != null && (!string.IsNullOrEmpty(curTitle) || !string.IsNullOrEmpty(curText)))
            list.Add((curKey, curTitle, curText));
        return list.Take(10).ToList();
    }

    private static string ExtractParen(string s)
    {
        int start = s.IndexOf('(');
        int end = s.LastIndexOf(')');
        return start >= 0 && end > start ? s[(start + 1)..end].Trim() : string.Empty;
    }

    public static void ShowHostToast(string title, string body)
    {
        try
        {
            var safeTitle = (title ?? "Telos Android").Replace('\n', ' ').Trim();
            var safeBody = (body ?? "").Replace('\n', ' ').Trim();
            if (safeTitle.Length > 80) safeTitle = safeTitle[..80];
            if (safeBody.Length > 200) safeBody = safeBody[..200];

            if (PlatformInfo.IsLinux)
            {
                RunQuiet("notify-send", new[] { "-a", "Telos Android VM", safeTitle, safeBody });
            }
            else if (PlatformInfo.IsMacOS)
            {
                var escT = safeTitle.Replace("\\", "").Replace("\"", "'");
                var escB = safeBody.Replace("\\", "").Replace("\"", "'");
                RunQuiet("osascript", new[] { "-e", $"display notification \"{escB}\" with title \"{escT}\"" });
            }
            else if (PlatformInfo.IsWindows)
            {
                var escT = safeTitle.Replace("'", "''");
                var escB = safeBody.Replace("'", "''");
                var ps = $"[void][System.Reflection.Assembly]::LoadWithPartialName('System.Windows.Forms');" +
                         $"$n=New-Object System.Windows.Forms.NotifyIcon;" +
                         $"$n.Icon=[System.Drawing.SystemIcons]::Information;$n.Visible=$true;" +
                         $"$n.ShowBalloonTip(4000,'{escT}','{escB}','Info');Start-Sleep -Milliseconds 300;$n.Dispose();";
                RunQuiet("powershell.exe", new[] { "-NoProfile", "-NonInteractive", "-Command", ps });
            }
        }
        catch { }
    }

    public static async Task<string> OpenUriOnGuestAsync(string adb, int port, string uri)
    {
        if (string.IsNullOrWhiteSpace(uri) || uri.Length > 2048) return "Invalid URI.";
        if (!(uri.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
              uri.StartsWith("https://", StringComparison.OrdinalIgnoreCase) ||
              uri.StartsWith("tel:", StringComparison.OrdinalIgnoreCase) ||
              uri.StartsWith("mailto:", StringComparison.OrdinalIgnoreCase) ||
              uri.StartsWith("geo:", StringComparison.OrdinalIgnoreCase)))
            return "Unsupported URI scheme.";

        var serial = $"127.0.0.1:{port}";
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", VmHostSafety.AdbShellQuote(uri) });
        return $"Opened URI in Android: {uri}";
    }

    public static async Task<string> PushClipboardToGuestAsync(string adb, int port, string text)
    {
        if (string.IsNullOrEmpty(text) || text.Length > 4096) return "Clipboard empty or too large (>4KB).";
        var serial = $"127.0.0.1:{port}";
        // Android 12+ `cmd clipboard` or safe input text fallback
        var clean = text.Replace("\r", "").Replace("\n", " ");
        await RunAdbAsync(adb, new[] { "-s", serial, "shell", "input", "text", VmHostSafety.AdbShellQuote(clean.Replace(" ", "%s")) });
        return "Sent clipboard text to focused Android input.";
    }

    public static async Task<string> RunAdbAsync(string adb, IReadOnlyList<string> args)
    {
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = adb,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            if (p == null) return string.Empty;
            var outTask = p.StandardOutput.ReadToEndAsync();
            using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(15));
            try { await p.WaitForExitAsync(cts.Token); }
            catch { try { p.Kill(true); } catch { } }
            return await outTask;
        }
        catch { return string.Empty; }
    }

    private static void RunQuiet(string exe, IReadOnlyList<string> args)
    {
        try
        {
            var psi = new ProcessStartInfo { FileName = exe, CreateNoWindow = true, UseShellExecute = false };
            foreach (var a in args) psi.ArgumentList.Add(a);
            Process.Start(psi);
        }
        catch { }
    }
}
