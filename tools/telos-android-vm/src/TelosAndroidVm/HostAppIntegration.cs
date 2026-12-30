using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

public sealed class GuestAndroidApp
{
    public string PackageName { get; set; } = string.Empty;
    public string DisplayName { get; set; } = string.Empty;
    public bool ShortcutInstalled { get; set; }
    public string? IconPath { get; set; }
    public string IconSource { get; set; } = "Telos Fallback";
}

/// <summary>
/// Waydroid-style OS integration: creates/removes native Start Menu, Applications, or macOS .app
/// shortcuts for apps installed inside the Android VM, resolving icons with priority:
/// Telos Launcher generated / active icon pack -> user-selected icon pack -> Android app default -> Telos fallback.
/// </summary>
public static class HostAppIntegration
{
    private static readonly Regex SafePackageRegex = new(@"^[a-zA-Z0-9._]{2,150}$", RegexOptions.Compiled);
    private const long MaxIconEntryBytes = 4 * 1024 * 1024;

    public static bool IsValidPackageName(string? pkg) =>
        !string.IsNullOrWhiteSpace(pkg) && SafePackageRegex.IsMatch(pkg.Trim());

    public static string GetShortcutDir()
    {
        if (PlatformInfo.IsWindows)
            return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs", "Telos Android Apps");
        if (PlatformInfo.IsMacOS)
            return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Applications", "Telos Android Apps");
        return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "share", "applications");
    }

    public static string GetIconCacheDir(VmConfig cfg)
    {
        var dir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "app-icons");
        Directory.CreateDirectory(dir);
        return dir;
    }

    public static string GetTelosExportedIconDir(VmConfig cfg)
    {
        var dir = Path.Combine(GetIconCacheDir(cfg), "telos");
        Directory.CreateDirectory(dir);
        return dir;
    }

    public static string GetDefaultAppIconDir(VmConfig cfg)
    {
        var dir = Path.Combine(GetIconCacheDir(cfg), "default");
        Directory.CreateDirectory(dir);
        return dir;
    }

    public static string GetWindowsIcoDir(VmConfig cfg)
    {
        var dir = Path.Combine(GetIconCacheDir(cfg), "ico");
        Directory.CreateDirectory(dir);
        return dir;
    }

    public static int CountInstalledShortcuts()
    {
        try
        {
            var dir = GetShortcutDir();
            if (!Directory.Exists(dir)) return 0;
            if (PlatformInfo.IsWindows) return Directory.GetFiles(dir, "*.lnk").Length;
            if (PlatformInfo.IsMacOS) return Directory.GetDirectories(dir, "*.app").Length;
            return Directory.GetFiles(dir, "telos-vm-*.desktop").Length;
        }
        catch
        {
            return 0;
        }
    }

    public static List<string> ListInstalledShortcutPackages()
    {
        var list = new List<string>();
        try
        {
            var dir = GetShortcutDir();
            if (!Directory.Exists(dir)) return list;
            if (PlatformInfo.IsLinux)
            {
                foreach (var f in Directory.GetFiles(dir, "telos-vm-*.desktop"))
                {
                    var name = Path.GetFileNameWithoutExtension(f);
                    if (name.StartsWith("telos-vm-", StringComparison.Ordinal))
                        list.Add(name["telos-vm-".Length..]);
                }
            }
            else if (PlatformInfo.IsWindows)
            {
                foreach (var f in Directory.GetFiles(dir, "*.lnk"))
                    list.Add(Path.GetFileNameWithoutExtension(f));
            }
            else if (PlatformInfo.IsMacOS)
            {
                foreach (var d in Directory.GetDirectories(dir, "*.app"))
                    list.Add(Path.GetFileNameWithoutExtension(d));
            }
        }
        catch { }
        return list;
    }

    public static string FriendlyNameFromPackage(string pkg)
    {
        if (pkg.Equals("com.dimitris.telos", StringComparison.OrdinalIgnoreCase)) return "Telos Launcher";
        var parts = pkg.Split('.', StringSplitOptions.RemoveEmptyEntries);
        var tail = parts.Length > 0 ? parts[^1] : pkg;
        tail = tail.Replace('_', ' ').Replace('-', ' ');
        return tail.Length == 0 ? pkg : char.ToUpperInvariant(tail[0]) + tail[1..];
    }

    public static string SanitizeFileName(string name)
    {
        var sb = new StringBuilder();
        foreach (var ch in name)
        {
            if (char.IsLetterOrDigit(ch) || ch is ' ' or '-' or '_' or '.') sb.Append(ch);
        }
        var res = sb.ToString().Trim();
        return string.IsNullOrEmpty(res) ? "TelosApp" : res;
    }

    public static string? FindHostIconPackMatch(VmConfig cfg, string pkg)
    {
        if (string.IsNullOrWhiteSpace(cfg.HostIconPackPath) || !Directory.Exists(cfg.HostIconPackPath))
            return null;
        if (!IsValidPackageName(pkg)) return null;

        var tail = pkg.Split('.', StringSplitOptions.RemoveEmptyEntries).LastOrDefault() ?? pkg;
        var names = new[]
        {
            $"{pkg}.png",
            $"{pkg}.ico",
            $"{pkg.Replace('.', '_')}.png",
            $"{pkg.Replace('.', '_')}.ico",
            $"{tail.ToLowerInvariant()}.png",
            $"{tail.ToLowerInvariant()}.ico"
        };
        foreach (var n in names)
        {
            var full = Path.Combine(cfg.HostIconPackPath, n);
            if (File.Exists(full)) return full;
        }
        return null;
    }

    /// <summary>
    /// Resolves the best icon for a guest app according to configured priority:
    /// - "telos-first" (default): Telos-generated / active Telos pack -> Host icon pack -> App default -> Telos fallback
    /// - "pack-first": Host icon pack -> Telos-generated / active Telos pack -> App default -> Telos fallback
    /// - "default-only": App default -> Telos-generated -> Telos fallback
    /// </summary>
    public static (string? Path, string Source) ResolveBestIcon(VmConfig cfg, string pkg)
    {
        var telosFile = IsValidPackageName(pkg) ? Path.Combine(GetTelosExportedIconDir(cfg), $"{pkg}.png") : null;
        var hasTelos = telosFile != null && File.Exists(telosFile) && new FileInfo(telosFile).Length > 0;

        var packFile = FindHostIconPackMatch(cfg, pkg);
        var hasPack = packFile != null && File.Exists(packFile);

        var defaultFile = IsValidPackageName(pkg) ? Path.Combine(GetDefaultAppIconDir(cfg), $"{pkg}.png") : null;
        var hasDefault = defaultFile != null && File.Exists(defaultFile) && new FileInfo(defaultFile).Length > 0;

        var fallback = Path.Combine(ConfigStore.AppBaseDir, PlatformInfo.IsWindows ? "telos.ico" : "telos.png");
        var hasFallback = File.Exists(fallback);

        var mode = (cfg.IconPriority ?? "telos-first").Trim().ToLowerInvariant();
        if (mode == "pack-first")
        {
            if (hasPack) return (packFile, "Icon Pack");
            if (hasTelos) return (telosFile, "Telos Icon");
            if (hasDefault) return (defaultFile, "App Default");
        }
        else if (mode == "default-only")
        {
            if (hasDefault) return (defaultFile, "App Default");
            if (hasTelos) return (telosFile, "Telos Icon");
            if (hasPack) return (packFile, "Icon Pack");
        }
        else // telos-first (default)
        {
            if (hasTelos) return (telosFile, "Telos / Pack");
            if (hasPack) return (packFile, "Icon Pack");
            if (hasDefault) return (defaultFile, "App Default");
        }

        return (hasFallback ? fallback : null, "Telos Fallback");
    }

    /// <summary>
    /// Extracts the highest-resolution raster icon PNG/WebP from an Android APK using pure C# ZipArchive.
    /// Prefers ic_launcher / ic_launcher_round mipmaps over foreground/drawable icons.
    /// </summary>
    public static bool ExtractBestIconFromApk(string apkPath, string outputPngPath)
    {
        if (!File.Exists(apkPath)) return false;
        try
        {
            using var zip = ZipFile.OpenRead(apkPath);
            ZipArchiveEntry? best = null;
            int bestScore = int.MinValue;

            foreach (var entry in zip.Entries)
            {
                if (entry.Length <= 0 || entry.Length > MaxIconEntryBytes) continue;
                var name = entry.FullName.Replace('\\', '/');
                if (!name.StartsWith("res/", StringComparison.OrdinalIgnoreCase)) continue;
                if (!name.EndsWith(".png", StringComparison.OrdinalIgnoreCase)) continue;

                var lower = name.ToLowerInvariant();
                if (lower.Contains("monochrome") || lower.Contains("background") || lower.Contains("notification") || lower.Contains("stat_notify"))
                    continue;

                int score = 0;
                if (lower.Contains("/mipmap")) score += 50;
                else if (lower.Contains("/drawable")) score += 10;
                else continue;

                if (lower.Contains("ic_launcher_round")) score += 45;
                else if (lower.Contains("ic_launcher.")) score += 42;
                else if (lower.Contains("ic_launcher_foreground")) score += 30;
                else if (lower.Contains("ic_launcher")) score += 20;
                else if (lower.Contains("app_icon") || lower.Contains("/icon.") || lower.Contains("logo")) score += 18;
                else continue;

                if (lower.Contains("xxxhdpi")) score += 25;
                else if (lower.Contains("xxhdpi")) score += 20;
                else if (lower.Contains("xhdpi")) score += 15;
                else if (lower.Contains("hdpi")) score += 10;
                else if (lower.Contains("mdpi")) score += 5;

                // Tie-breaker: slightly larger file is usually higher resolution
                score += (int)Math.Min(entry.Length / 4096, 12);

                if (score > bestScore)
                {
                    bestScore = score;
                    best = entry;
                }
            }

            if (best == null) return false;
            Directory.CreateDirectory(Path.GetDirectoryName(outputPngPath)!);
            using var inStream = best.Open();
            using var outStream = File.Create(outputPngPath);
            inStream.CopyTo(outStream);
            return new FileInfo(outputPngPath).Length > 0;
        }
        catch
        {
            return false;
        }
    }

    /// <summary>
    /// Wraps a PNG file inside a valid Windows Vista+ PNG-compressed .ico container (no external libs).
    /// </summary>
    public static bool WritePngAsIco(string pngPath, string icoPath)
    {
        try
        {
            if (!File.Exists(pngPath)) return false;
            var png = File.ReadAllBytes(pngPath);
            // Minimal PNG signature + IHDR width/height validation
            if (png.Length < 24 || png[0] != 0x89 || png[1] != 0x50 || png[2] != 0x4E || png[3] != 0x47)
                return false;

            int width = (png[16] << 24) | (png[17] << 16) | (png[18] << 8) | png[19];
            int height = (png[20] << 24) | (png[21] << 16) | (png[22] << 8) | png[23];
            byte bWidth = width >= 256 || width <= 0 ? (byte)0 : (byte)width;
            byte bHeight = height >= 256 || height <= 0 ? (byte)0 : (byte)height;

            Directory.CreateDirectory(Path.GetDirectoryName(icoPath)!);
            using var fs = File.Create(icoPath);
            using var bw = new BinaryWriter(fs);
            // ICONDIR (6 bytes)
            bw.Write((ushort)0); // reserved
            bw.Write((ushort)1); // type = 1 (icon)
            bw.Write((ushort)1); // count = 1 image
            // ICONDIRENTRY (16 bytes)
            bw.Write(bWidth);
            bw.Write(bHeight);
            bw.Write((byte)0);   // color palette count
            bw.Write((byte)0);   // reserved
            bw.Write((ushort)1); // planes
            bw.Write((ushort)32);// bpp
            bw.Write((uint)png.Length);
            bw.Write((uint)22);  // offset to image bytes
            bw.Write(png);
            return true;
        }
        catch
        {
            return false;
        }
    }

    public static void InstallShortcuts(IEnumerable<GuestAndroidApp> apps, bool windowedDefault, VmConfig? cfg = null)
    {
        var exePath = Environment.ProcessPath ?? Path.Combine(ConfigStore.AppBaseDir, PlatformInfo.IsWindows ? "TelosAndroidVm.exe" : "TelosAndroidVm");
        var defaultIconPath = Path.Combine(ConfigStore.AppBaseDir, PlatformInfo.IsWindows ? "telos.ico" : "telos.png");
        var dir = GetShortcutDir();
        Directory.CreateDirectory(dir);

        foreach (var app in apps)
        {
            if (!IsValidPackageName(app.PackageName)) continue;
            var safeLabel = SanitizeFileName(string.IsNullOrWhiteSpace(app.DisplayName) ? FriendlyNameFromPackage(app.PackageName) : app.DisplayName);
            var launchArgs = $"--launch-app {app.PackageName}" + (windowedDefault ? " --windowed" : "");

            var resolvedIcon = app.IconPath;
            if (string.IsNullOrEmpty(resolvedIcon) && cfg != null)
            {
                var r = ResolveBestIcon(cfg, app.PackageName);
                resolvedIcon = r.Path;
                app.IconPath = r.Path;
                app.IconSource = r.Source;
            }
            if (string.IsNullOrEmpty(resolvedIcon) || !File.Exists(resolvedIcon))
                resolvedIcon = File.Exists(defaultIconPath) ? defaultIconPath : null;

            if (PlatformInfo.IsLinux)
            {
                var entry = new StringBuilder();
                entry.AppendLine("[Desktop Entry]");
                entry.AppendLine("Type=Application");
                entry.AppendLine($"Name={safeLabel} (Telos)");
                entry.AppendLine($"Comment=Run {app.PackageName} inside Telos Android VM");
                entry.AppendLine($"Exec=\"{exePath}\" {launchArgs}");
                if (resolvedIcon != null) entry.AppendLine($"Icon={resolvedIcon}");
                entry.AppendLine("Terminal=false");
                entry.AppendLine("Categories=TelosAndroid;X-Telos-VM;");
                var desktopFile = Path.Combine(dir, $"telos-vm-{app.PackageName}.desktop");
                File.WriteAllText(desktopFile, entry.ToString(), Encoding.UTF8);
                try { File.SetUnixFileMode(desktopFile, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute | UnixFileMode.GroupRead | UnixFileMode.OtherRead); } catch { }
            }
            else if (PlatformInfo.IsWindows)
            {
                var lnk = Path.Combine(dir, $"{safeLabel}.lnk");
                var iconLoc = exePath;
                if (resolvedIcon != null)
                {
                    if (resolvedIcon.EndsWith(".ico", StringComparison.OrdinalIgnoreCase))
                        iconLoc = resolvedIcon;
                    else if (resolvedIcon.EndsWith(".png", StringComparison.OrdinalIgnoreCase) && cfg != null)
                    {
                        var icoOut = Path.Combine(GetWindowsIcoDir(cfg), $"{app.PackageName}.ico");
                        if (WritePngAsIco(resolvedIcon, icoOut)) iconLoc = icoOut;
                    }
                }
                var ps =
                    $"$s=(New-Object -COM WScript.Shell).CreateShortcut('{EscPs(lnk)}');" +
                    $"$s.TargetPath='{EscPs(exePath)}';" +
                    $"$s.Arguments='{EscPs(launchArgs)}';" +
                    $"$s.WorkingDirectory='{EscPs(ConfigStore.AppBaseDir)}';" +
                    $"$s.IconLocation='{EscPs(iconLoc)},0';" +
                    $"$s.Description='Telos Android App: {EscPs(app.PackageName)}';$s.Save();";
                RunQuiet("powershell.exe", new[] { "-NoProfile", "-NonInteractive", "-Command", ps });
            }
            else if (PlatformInfo.IsMacOS)
            {
                var bundle = Path.Combine(dir, $"{safeLabel}.app");
                var macOsDir = Path.Combine(bundle, "Contents", "MacOS");
                var resDir = Path.Combine(bundle, "Contents", "Resources");
                Directory.CreateDirectory(macOsDir);
                Directory.CreateDirectory(resDir);
                var launcher = Path.Combine(macOsDir, "launch");
                var escapedExe = exePath.Replace("\"", "\\\"");
                var sh = $"#!/bin/sh\nexec \"{escapedExe}\" {launchArgs}\n";
                File.WriteAllText(launcher, sh, Encoding.UTF8);
                try { File.SetUnixFileMode(launcher, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute | UnixFileMode.GroupRead | UnixFileMode.GroupExecute | UnixFileMode.OtherRead | UnixFileMode.OtherExecute); } catch { }

                string iconPlist = "";
                if (resolvedIcon != null && resolvedIcon.EndsWith(".png", StringComparison.OrdinalIgnoreCase))
                {
                    var dstPng = Path.Combine(resDir, "AppIcon.png");
                    try
                    {
                        File.Copy(resolvedIcon, dstPng, overwrite: true);
                        var icnsPath = BuildMacIcns(dstPng, resDir);
                        var iconFile = icnsPath != null ? "AppIcon.icns" : "AppIcon.png";
                        iconPlist = $"<key>CFBundleIconFile</key><string>{iconFile}</string>";
                    }
                    catch { }
                }

                var plist =
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                    "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n" +
                    "<plist version=\"1.0\"><dict>" +
                    "<key>CFBundleExecutable</key><string>launch</string>" +
                    $"<key>CFBundleIdentifier</key><string>com.dimitris.telos.vmapp.{app.PackageName}</string>" +
                    $"<key>CFBundleName</key><string>{System.Security.SecurityElement.Escape(safeLabel)}</string>" +
                    iconPlist +
                    "<key>CFBundlePackageType</key><string>APPL</string>" +
                    "</dict></plist>\n";
                File.WriteAllText(Path.Combine(bundle, "Contents", "Info.plist"), plist, Encoding.UTF8);
            }
        }
    }

    private static string? BuildMacIcns(string srcPng, string resDir)
    {
        try
        {
            var iconset = Path.Combine(resDir, "AppIcon.iconset");
            Directory.CreateDirectory(iconset);
            foreach (var sz in new[] { 128, 256, 512 })
            {
                var outPng = Path.Combine(iconset, $"icon_{sz}x{sz}.png");
                RunQuiet("sips", new[] { "-z", sz.ToString(), sz.ToString(), srcPng, "--out", outPng });
            }
            var icns = Path.Combine(resDir, "AppIcon.icns");
            RunQuiet("iconutil", new[] { "-c", "icns", iconset, "-o", icns });
            try { Directory.Delete(iconset, recursive: true); } catch { }
            return File.Exists(icns) ? icns : null;
        }
        catch { return null; }
    }

    public static int RemoveAllShortcuts()
    {
        int removed = 0;
        try
        {
            var dir = GetShortcutDir();
            if (!Directory.Exists(dir)) return 0;

            if (PlatformInfo.IsLinux)
            {
                foreach (var f in Directory.GetFiles(dir, "telos-vm-*.desktop"))
                {
                    try { File.Delete(f); removed++; } catch { }
                }
            }
            else if (PlatformInfo.IsWindows)
            {
                foreach (var f in Directory.GetFiles(dir, "*.lnk"))
                {
                    try { File.Delete(f); removed++; } catch { }
                }
                if (!Directory.EnumerateFileSystemEntries(dir).Any())
                    try { Directory.Delete(dir); } catch { }
            }
            else if (PlatformInfo.IsMacOS)
            {
                foreach (var d in Directory.GetDirectories(dir, "*.app"))
                {
                    try { Directory.Delete(d, recursive: true); removed++; } catch { }
                }
                if (!Directory.EnumerateFileSystemEntries(dir).Any())
                    try { Directory.Delete(dir); } catch { }
            }
        }
        catch { }
        return removed;
    }

    private static string EscPs(string s) => s.Replace("'", "''");

    private static void RunQuiet(string exe, string[] args)
    {
        try
        {
            var psi = new ProcessStartInfo { FileName = exe, CreateNoWindow = true, UseShellExecute = false };
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            p?.WaitForExit(15_000);
        }
        catch { }
    }
}
