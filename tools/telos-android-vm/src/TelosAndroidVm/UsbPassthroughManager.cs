using System.Diagnostics;
using System.IO;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

public sealed class HostUsbDevice
{
    public string VendorId { get; set; } = string.Empty;  // 4-char hex (lowercase)
    public string ProductId { get; set; } = string.Empty; // 4-char hex (lowercase)
    public string Description { get; set; } = string.Empty;
    public bool IsLikelyCamera { get; set; }

    public string Id => $"{VendorId}:{ProductId}";
    public string DisplayLabel => $"{(IsLikelyCamera ? "[CAM] " : "[USB] ")}{Description} ({Id})";
}

/// <summary>
/// Cross-platform USB device discovery (including webcams for Telos Camera) and validated
/// VID:PID helpers for QEMU usb-host static passthrough &amp; live monitor hot-plugging.
/// </summary>
public static class UsbPassthroughManager
{
    private static readonly Regex Hex4Regex = new(@"^[0-9a-fA-F]{4}$", RegexOptions.Compiled);
    private static readonly Regex LsusbRegex = new(@"ID\s+([0-9a-fA-F]{4}):([0-9a-fA-F]{4})\s*(.*)", RegexOptions.Compiled);
    private static readonly Regex WinVidPidRegex = new(@"VID_([0-9a-fA-F]{4})&PID_([0-9a-fA-F]{4})", RegexOptions.Compiled | RegexOptions.IgnoreCase);

    public static bool TryParseId(string raw, out string vid, out string pid)
    {
        vid = string.Empty;
        pid = string.Empty;
        if (string.IsNullOrWhiteSpace(raw)) return false;
        var parts = raw.Trim().Split(':');
        if (parts.Length != 2) return false;
        if (!Hex4Regex.IsMatch(parts[0]) || !Hex4Regex.IsMatch(parts[1])) return false;
        vid = parts[0].ToLowerInvariant();
        pid = parts[1].ToLowerInvariant();
        return true;
    }

    public static string BuildQemuDeviceId(string vid, string pid) => $"telosusb_{vid}_{pid}";

    public static List<HostUsbDevice> EnumerateDevices()
    {
        var list = new List<HostUsbDevice>();
        try
        {
            if (PlatformInfo.IsLinux)
                list = EnumerateLinux();
            else if (PlatformInfo.IsWindows)
                list = EnumerateWindows();
            else if (PlatformInfo.IsMacOS)
                list = EnumerateMacOS();
        }
        catch { }

        return list
            .GroupBy(d => d.Id, StringComparer.OrdinalIgnoreCase)
            .Select(g => g.First())
            .OrderByDescending(d => d.IsLikelyCamera)
            .ThenBy(d => d.Description, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    private static List<HostUsbDevice> EnumerateLinux()
    {
        var result = new List<HostUsbDevice>();
        // Prefer pure sysfs enumeration (zero subprocess forks, works even without usbutils)
        var sysUsb = "/sys/bus/usb/devices";
        if (Directory.Exists(sysUsb))
        {
            foreach (var dir in Directory.GetDirectories(sysUsb))
            {
                var vidFile = Path.Combine(dir, "idVendor");
                var pidFile = Path.Combine(dir, "idProduct");
                if (!File.Exists(vidFile) || !File.Exists(pidFile)) continue;
                var vid = File.ReadAllText(vidFile).Trim().ToLowerInvariant();
                var pid = File.ReadAllText(pidFile).Trim().ToLowerInvariant();
                if (!Hex4Regex.IsMatch(vid) || !Hex4Regex.IsMatch(pid)) continue;
                if (vid == "1d6b") continue; // Linux Foundation root hub

                var prod = ReadSmall(Path.Combine(dir, "product"));
                var mfg = ReadSmall(Path.Combine(dir, "manufacturer"));
                var desc = $"{mfg} {prod}".Trim();
                if (string.IsNullOrEmpty(desc)) desc = $"USB Device {vid}:{pid}";

                bool isCam = LooksLikeCamera(desc) || HasVideoInterface(dir);
                result.Add(new HostUsbDevice { VendorId = vid, ProductId = pid, Description = desc, IsLikelyCamera = isCam });
            }
            if (result.Count > 0) return result;
        }

        // Fallback to lsusb
        var output = RunCapture("lsusb", Array.Empty<string>());
        foreach (var line in output.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            var m = LsusbRegex.Match(line);
            if (!m.Success) continue;
            var vid = m.Groups[1].Value.ToLowerInvariant();
            if (vid == "1d6b") continue;
            var pid = m.Groups[2].Value.ToLowerInvariant();
            var desc = m.Groups[3].Value.Trim();
            result.Add(new HostUsbDevice { VendorId = vid, ProductId = pid, Description = string.IsNullOrEmpty(desc) ? $"USB {vid}:{pid}" : desc, IsLikelyCamera = LooksLikeCamera(desc) });
        }
        return result;
    }

    private static bool HasVideoInterface(string usbDeviceDir)
    {
        try
        {
            foreach (var sub in Directory.GetDirectories(usbDeviceDir))
            {
                var cls = Path.Combine(sub, "bInterfaceClass");
                if (File.Exists(cls) && File.ReadAllText(cls).Trim() == "0e")
                    return true; // USB Video Class (UVC)
            }
        }
        catch { }
        return false;
    }

    private static List<HostUsbDevice> EnumerateWindows()
    {
        var result = new List<HostUsbDevice>();
        var ps = "Get-PnpDevice -PresentOnly -Class Camera,Image,USB | ForEach-Object { \"$($_.Class)|$($_.FriendlyName)|$($_.InstanceId)\" }";
        var output = RunCapture("powershell.exe", new[] { "-NoProfile", "-NonInteractive", "-Command", ps });
        foreach (var line in output.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            var parts = line.Split('|', 3);
            if (parts.Length < 3) continue;
            var m = WinVidPidRegex.Match(parts[2]);
            if (!m.Success) continue;
            var cls = parts[0].Trim();
            var desc = parts[1].Trim();
            bool isCam = cls.Equals("Camera", StringComparison.OrdinalIgnoreCase) || LooksLikeCamera(desc);
            result.Add(new HostUsbDevice
            {
                VendorId = m.Groups[1].Value.ToLowerInvariant(),
                ProductId = m.Groups[2].Value.ToLowerInvariant(),
                Description = string.IsNullOrEmpty(desc) ? "USB Device" : desc,
                IsLikelyCamera = isCam
            });
        }
        return result;
    }

    private static List<HostUsbDevice> EnumerateMacOS()
    {
        var result = new List<HostUsbDevice>();
        var output = RunCapture("system_profiler", new[] { "SPUSBDataType" });
        string curName = "USB Device";
        string? curPid = null;
        string? curVid = null;
        foreach (var raw in output.Split(new[] { '\r', '\n' }))
        {
            var line = raw.Trim();
            if (line.EndsWith(":") && !line.StartsWith("USB "))
                curName = line.TrimEnd(':');
            else if (line.StartsWith("Product ID:", StringComparison.OrdinalIgnoreCase))
            {
                var m = Regex.Match(line, @"0x([0-9a-fA-F]{4})");
                if (m.Success) curPid = m.Groups[1].Value.ToLowerInvariant();
            }
            else if (line.StartsWith("Vendor ID:", StringComparison.OrdinalIgnoreCase))
            {
                var m = Regex.Match(line, @"0x([0-9a-fA-F]{4})");
                if (m.Success) curVid = m.Groups[1].Value.ToLowerInvariant();
                if (curVid != null && curPid != null)
                {
                    result.Add(new HostUsbDevice { VendorId = curVid, ProductId = curPid, Description = curName, IsLikelyCamera = LooksLikeCamera(curName) });
                    curVid = null;
                    curPid = null;
                }
            }
        }
        return result;
    }

    private static bool LooksLikeCamera(string s)
    {
        var l = s.ToLowerInvariant();
        return l.Contains("cam") || l.Contains("video") || l.Contains("uvc") || l.Contains("webcam") || l.Contains("imaging") || l.Contains("brio") || l.Contains("c920") || l.Contains("facetime");
    }

    private static string ReadSmall(string path)
    {
        try { return File.Exists(path) ? File.ReadAllText(path).Trim() : string.Empty; }
        catch { return string.Empty; }
    }

    private static string RunCapture(string exe, string[] args)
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
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            if (p == null) return string.Empty;
            var txt = p.StandardOutput.ReadToEnd();
            p.WaitForExit(6000);
            return txt;
        }
        catch { return string.Empty; }
    }

    public static string PlatformNote()
    {
        if (PlatformInfo.IsWindows)
            return "Windows: USB webcam passthrough works best with an external USB webcam using WinUSB/libusb (Zadig) or UsbDk driver.";
        if (PlatformInfo.IsMacOS)
            return "macOS: external USB webcams pass through best (built-in FaceTime cameras are locked by macOS privacy/SIP).";
        return "Linux: QEMU usb-host supports UVC webcams natively (Bliss OS includes uvcvideo). Ensure your user has access to /dev/bus/usb.";
    }
}
