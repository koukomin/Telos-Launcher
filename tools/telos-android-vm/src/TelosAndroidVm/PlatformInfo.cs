using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;

namespace Telos.AndroidVm;

public static class PlatformInfo
{
    public static bool IsWindows => RuntimeInformation.IsOSPlatform(OSPlatform.Windows);
    public static bool IsMacOS => RuntimeInformation.IsOSPlatform(OSPlatform.OSX);
    public static bool IsLinux => RuntimeInformation.IsOSPlatform(OSPlatform.Linux);

    public static Architecture ProcessArch => RuntimeInformation.ProcessArchitecture;
    public static bool IsArm64 => ProcessArch == Architecture.Arm64;

    public static string OsKey => IsWindows ? "win" : IsMacOS ? "osx" : "linux";
    public static string ArchKey => IsArm64 ? "arm64" : "x64";
    public static string HostRid => $"{OsKey}-{ArchKey}";

    /// <summary>Matches the host CPU natively for near-metal virtualization speed.</summary>
    public static string GuestArch => IsArm64 ? "arm64" : "x86_64";

    public static string QemuBinaryName => IsWindows
        ? (IsArm64 ? "qemu-system-aarch64.exe" : "qemu-system-x86_64.exe")
        : (IsArm64 ? "qemu-system-aarch64" : "qemu-system-x86_64");

    public static string QemuImgName => IsWindows ? "qemu-img.exe" : "qemu-img";
    public static string ScrcpyName => IsWindows ? "scrcpy.exe" : "scrcpy";
    public static string AdbName => IsWindows ? "adb.exe" : "adb";

    public static string PreferredApkAssetName => IsArm64 ? "telos-arm64-v8a.apk" : "telos-x86_64.apk";

    public static string[] AccelCandidates
    {
        get
        {
            if (IsWindows)
                return IsArm64 ? new[] { "whpx", "tcg" } : new[] { "whpx,kernel-irqchip=off", "hax", "tcg" };
            if (IsMacOS)
                return new[] { "hvf", "tcg" };
            return new[] { "kvm", "tcg" };
        }
    }

    public static string DisplayBadge =>
        $"{(IsWindows ? "Windows" : IsMacOS ? "macOS" : "Linux")} · {ArchKey} · {(IsWindows ? "WHPX" : IsMacOS ? "HVF" : "KVM")}";

    public static string ResolveTool(string fileName)
    {
        // 1. Check bundled vendor folder next to executable
        var vendorDir = Path.Combine(ConfigStore.AppBaseDir, "vendor");
        if (Directory.Exists(vendorDir))
        {
            var found = Directory.GetFiles(vendorDir, fileName, SearchOption.AllDirectories).FirstOrDefault();
            if (found != null) return found;
        }

        // 2. Check common macOS/Linux system locations (Homebrew, /usr/bin, platform-tools)
        var extraDirs = new List<string>();
        if (IsMacOS)
        {
            extraDirs.Add("/opt/homebrew/bin");
            extraDirs.Add("/usr/local/bin");
        }
        else if (IsLinux)
        {
            extraDirs.Add("/usr/bin");
            extraDirs.Add("/usr/local/bin");
            extraDirs.Add(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "bin"));
        }

        foreach (var dir in extraDirs)
        {
            var candidate = Path.Combine(dir, fileName);
            if (File.Exists(candidate)) return candidate;
        }

        // 3. Fallback to PATH
        var pathEnv = Environment.GetEnvironmentVariable("PATH") ?? string.Empty;
        foreach (var seg in pathEnv.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
        {
            var candidate = Path.Combine(seg.Trim(), fileName);
            if (File.Exists(candidate)) return candidate;
        }

        return fileName;
    }

    public static string? FindEfiFirmwareForArm64()
    {
        var candidates = new[]
        {
            Path.Combine(ConfigStore.AppBaseDir, "vendor", "qemu", "share", "edk2-aarch64-code.fd"),
            Path.Combine(ConfigStore.AppBaseDir, "vendor", "qemu", "edk2-aarch64-code.fd"),
            "/opt/homebrew/share/qemu/edk2-aarch64-code.fd",
            "/usr/local/share/qemu/edk2-aarch64-code.fd",
            "/usr/share/qemu-efi-aarch64/QEMU_EFI.fd",
            "/usr/share/AAVMF/AAVMF_CODE.fd",
        };
        return candidates.FirstOrDefault(File.Exists);
    }

    public static void OpenFolder(string path)
    {
        Directory.CreateDirectory(path);
        if (IsWindows)
            Process.Start(new ProcessStartInfo { FileName = "explorer.exe", Arguments = $"\"{path}\"", UseShellExecute = true });
        else if (IsMacOS)
            Process.Start(new ProcessStartInfo { FileName = "open", Arguments = $"\"{path}\"", UseShellExecute = false });
        else
            Process.Start(new ProcessStartInfo { FileName = "xdg-open", Arguments = $"\"{path}\"", UseShellExecute = false });
    }

    public static void InstallShortcuts(bool desktop, bool appMenu)
    {
        var exePath = Environment.ProcessPath ?? Path.Combine(ConfigStore.AppBaseDir, IsWindows ? "TelosAndroidVm.exe" : "TelosAndroidVm");

        if (IsWindows)
        {
            var iconPath = Path.Combine(ConfigStore.AppBaseDir, "telos.ico");
            if (!File.Exists(iconPath)) iconPath = exePath;
            var targets = new List<string>();
            if (desktop)
                targets.Add(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Telos Android.lnk"));
            if (appMenu)
            {
                var sm = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs", "Telos");
                Directory.CreateDirectory(sm);
                targets.Add(Path.Combine(sm, "Telos Android.lnk"));
            }
            foreach (var lnk in targets)
            {
                var ps =
                    $"$s=(New-Object -COM WScript.Shell).CreateShortcut('{EscPs(lnk)}');" +
                    $"$s.TargetPath='{EscPs(exePath)}';" +
                    $"$s.WorkingDirectory='{EscPs(ConfigStore.AppBaseDir)}';" +
                    $"$s.IconLocation='{EscPs(iconPath)},0';" +
                    "$s.Description='Telos Android VM (Encrypted)';$s.Save();";
                RunQuiet("powershell.exe", $"-NoProfile -NonInteractive -Command \"{ps}\"");
            }
            return;
        }

        if (IsLinux)
        {
            var iconPath = Path.Combine(ConfigStore.AppBaseDir, "telos.png");
            var desktopEntry =
                "[Desktop Entry]\n" +
                "Type=Application\n" +
                "Name=Telos Android\n" +
                "Comment=Encrypted Android VM powered by Telos\n" +
                $"Exec=\"{exePath}\"\n" +
                (File.Exists(iconPath) ? $"Icon={iconPath}\n" : "") +
                "Terminal=false\n" +
                "Categories=System;Emulator;\n";

            if (appMenu)
            {
                var appsDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".local", "share", "applications");
                Directory.CreateDirectory(appsDir);
                var entryPath = Path.Combine(appsDir, "telos-android-vm.desktop");
                File.WriteAllText(entryPath, desktopEntry);
                RunQuiet("chmod", $"+x \"{entryPath}\"");
            }
            if (desktop)
            {
                var deskDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Desktop");
                if (Directory.Exists(deskDir))
                {
                    var entryPath = Path.Combine(deskDir, "Telos Android.desktop");
                    File.WriteAllText(entryPath, desktopEntry);
                    RunQuiet("chmod", $"+x \"{entryPath}\"");
                }
            }
            return;
        }

        if (IsMacOS && desktop)
        {
            var appBundle = FindContainingAppBundle();
            var target = appBundle ?? exePath;
            var deskAlias = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Desktop", "Telos Android");
            if (!File.Exists(deskAlias) && !Directory.Exists(deskAlias))
                RunQuiet("ln", $"-s \"{target}\" \"{deskAlias}\"");
        }
    }

    public static void RemoveShortcuts()
    {
        if (IsWindows)
        {
            TryDelete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Telos Android.lnk"));
            TryDelete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.StartMenu), "Programs", "Telos", "Telos Android.lnk"));
        }
        else if (IsLinux)
        {
            var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            TryDelete(Path.Combine(home, ".local", "share", "applications", "telos-android-vm.desktop"));
            TryDelete(Path.Combine(home, "Desktop", "Telos Android.desktop"));
        }
        else if (IsMacOS)
        {
            var home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            TryDelete(Path.Combine(home, "Desktop", "Telos Android"));
        }
    }

    private static string? FindContainingAppBundle()
    {
        var dir = new DirectoryInfo(ConfigStore.AppBaseDir);
        while (dir != null)
        {
            if (dir.Name.EndsWith(".app", StringComparison.OrdinalIgnoreCase)) return dir.FullName;
            dir = dir.Parent;
        }
        return null;
    }

    private static void TryDelete(string path)
    {
        try { if (File.Exists(path)) File.Delete(path); } catch { }
    }

    private static string EscPs(string s) => s.Replace("'", "''");

    private static void RunQuiet(string file, string args)
    {
        try
        {
            using var p = Process.Start(new ProcessStartInfo
            {
                FileName = file,
                Arguments = args,
                CreateNoWindow = true,
                UseShellExecute = false
            });
            p?.WaitForExit(15_000);
        }
        catch { }
    }
}
