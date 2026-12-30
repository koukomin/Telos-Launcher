using System.Diagnostics;
using System.IO;

namespace Telos.AndroidVm;

public sealed class PrereqItem
{
    public string Name { get; set; } = string.Empty;
    public bool Found { get; set; }
    public string Detail { get; set; } = string.Empty;
}

public sealed class PrereqReport
{
    public List<PrereqItem> Items { get; set; } = new();
    public bool AllCoreReady { get; set; }
    public bool HardwareAccelReady { get; set; }
    public string HardwareAccelName { get; set; } = "tcg";
    public string SuggestedInstallCommand { get; set; } = string.Empty;
    public string PackageManagerLabel { get; set; } = string.Empty;
}

/// <summary>
/// Detects virtualization prerequisites (QEMU, qemu-img, ADB, scrcpy, KVM/WHPX/HVF, ARM64 EFI)
/// and offers a safe whitelisted 1-click OS-native installer.
/// </summary>
public static class PrereqManager
{
    public static PrereqReport Probe()
    {
        var report = new PrereqReport();

        var qemu = PlatformInfo.ResolveTool(PlatformInfo.QemuBinaryName);
        var qemuImg = PlatformInfo.ResolveTool(PlatformInfo.QemuImgName);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var scrcpy = PlatformInfo.ResolveTool(PlatformInfo.ScrcpyName);

        bool qemuOk = IsExecutableFound(qemu);
        bool imgOk = IsExecutableFound(qemuImg);
        bool adbOk = IsExecutableFound(adb);
        bool scrcpyOk = IsExecutableFound(scrcpy);

        report.Items.Add(new PrereqItem { Name = PlatformInfo.QemuBinaryName, Found = qemuOk, Detail = qemuOk ? qemu : "Missing" });
        report.Items.Add(new PrereqItem { Name = PlatformInfo.QemuImgName, Found = imgOk, Detail = imgOk ? qemuImg : "Missing" });
        report.Items.Add(new PrereqItem { Name = PlatformInfo.AdbName, Found = adbOk, Detail = adbOk ? adb : "Missing" });
        report.Items.Add(new PrereqItem { Name = $"{PlatformInfo.ScrcpyName} (optional high-FPS)", Found = scrcpyOk, Detail = scrcpyOk ? scrcpy : "Optional" });

        if (PlatformInfo.IsArm64)
        {
            var efi = PlatformInfo.FindEfiFirmwareForArm64();
            report.Items.Add(new PrereqItem { Name = "ARM64 UEFI Firmware", Found = efi != null, Detail = efi ?? "Missing" });
        }

        // Hardware acceleration probe
        var (accelOk, accelName, accelDetail) = ProbeHardwareAccel();
        report.HardwareAccelReady = accelOk;
        report.HardwareAccelName = accelName;
        report.Items.Add(new PrereqItem { Name = $"Hardware Virtualization ({accelName})", Found = accelOk, Detail = accelDetail });

        report.AllCoreReady = qemuOk && imgOk && adbOk;
        var (label, cmd) = BuildSuggestedCommand();
        report.PackageManagerLabel = label;
        report.SuggestedInstallCommand = cmd;
        return report;
    }

    private static bool IsExecutableFound(string resolved)
    {
        if (string.IsNullOrWhiteSpace(resolved)) return false;
        if (Path.IsPathRooted(resolved)) return File.Exists(resolved);
        // Check if on PATH
        var pathEnv = Environment.GetEnvironmentVariable("PATH") ?? string.Empty;
        foreach (var seg in pathEnv.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
        {
            if (File.Exists(Path.Combine(seg.Trim(), resolved))) return true;
        }
        return false;
    }

    private static (bool Ok, string Name, string Detail) ProbeHardwareAccel()
    {
        if (PlatformInfo.IsLinux)
        {
            var kvm = new FileInfo("/dev/kvm");
            if (!kvm.Exists) return (false, "KVM", "/dev/kvm not found — enable VT-x/AMD-V in BIOS");
            try
            {
                using var fs = File.Open("/dev/kvm", FileMode.Open, FileAccess.ReadWrite, FileShare.ReadWrite);
                return (true, "KVM", "/dev/kvm accessible (near-metal speed)");
            }
            catch
            {
                return (false, "KVM", "/dev/kvm exists but permission denied (add user to kvm group)");
            }
        }
        if (PlatformInfo.IsMacOS)
        {
            return (true, "HVF", "macOS Hypervisor.framework");
        }
        if (PlatformInfo.IsWindows)
        {
            return (true, "WHPX", "Windows Hypervisor Platform (enable in Windows Features if slow)");
        }
        return (false, "TCG", "Software emulation fallback");
    }

    private static (string Label, string Cmd) BuildSuggestedCommand()
    {
        if (PlatformInfo.IsWindows)
            return ("winget", "winget install --id SoftwareFreedomConservancy.QEMU -e && winget install --id Google.PlatformTools -e && winget install --id Genymobile.scrcpy -e");
        if (PlatformInfo.IsMacOS)
            return ("Homebrew", "brew install qemu android-platform-tools scrcpy");

        // Linux distro detection
        var osRelease = File.Exists("/etc/os-release") ? File.ReadAllText("/etc/os-release").ToLowerInvariant() : string.Empty;
        var qemuPkg = PlatformInfo.IsArm64 ? "qemu-system-arm qemu-efi-aarch64" : "qemu-system-x86";
        if (osRelease.Contains("arch") || osRelease.Contains("cachyos") || osRelease.Contains("manjaro") || osRelease.Contains("endeavour"))
            return ("pacman", $"sudo pacman -S --needed qemu-desktop android-tools scrcpy && sudo usermod -aG kvm $USER");
        if (osRelease.Contains("fedora") || osRelease.Contains("nobara") || osRelease.Contains("bazzite"))
            return ("dnf", $"sudo dnf install -y {qemuPkg} qemu-img android-tools scrcpy && sudo usermod -aG kvm $USER");
        if (osRelease.Contains("opensuse") || osRelease.Contains("tumbleweed"))
            return ("zypper", "sudo zypper install -y qemu android-tools scrcpy && sudo usermod -aG kvm $USER");
        return ("apt", $"sudo apt update && sudo apt install -y {qemuPkg} qemu-utils android-tools-adb scrcpy && sudo usermod -aG kvm $USER");
    }

    public static async Task<bool> RunOneClickInstallAsync(IProgress<string> log)
    {
        var user = Environment.UserName;
        var safeUser = new string(user.Where(c => char.IsLetterOrDigit(c) || c is '-' or '_' or '.').ToArray());

        try
        {
            if (PlatformInfo.IsWindows)
            {
                log.Report("Installing QEMU, Android Platform-Tools & scrcpy via winget...");
                bool ok1 = await RunStreamAsync("winget", new[] { "install", "--id", "SoftwareFreedomConservancy.QEMU", "-e", "--accept-package-agreements", "--accept-source-agreements" }, log);
                bool ok2 = await RunStreamAsync("winget", new[] { "install", "--id", "Google.PlatformTools", "-e", "--accept-package-agreements", "--accept-source-agreements" }, log);
                await RunStreamAsync("winget", new[] { "install", "--id", "Genymobile.scrcpy", "-e", "--accept-package-agreements", "--accept-source-agreements" }, log);
                return ok1 && ok2;
            }
            if (PlatformInfo.IsMacOS)
            {
                log.Report("Installing QEMU, platform-tools & scrcpy via Homebrew...");
                var brew = File.Exists("/opt/homebrew/bin/brew") ? "/opt/homebrew/bin/brew" : "brew";
                return await RunStreamAsync(brew, new[] { "install", "qemu", "android-platform-tools", "scrcpy" }, log);
            }

            // Linux via pkexec (whitelisted package manager args only)
            var osRelease = File.Exists("/etc/os-release") ? File.ReadAllText("/etc/os-release").ToLowerInvariant() : string.Empty;
            var qemuPkg = PlatformInfo.IsArm64 ? "qemu-system-arm" : "qemu-system-x86";
            string script;
            if (osRelease.Contains("arch") || osRelease.Contains("cachyos") || osRelease.Contains("manjaro") || osRelease.Contains("endeavour"))
                script = $"pacman -S --noconfirm --needed qemu-desktop android-tools scrcpy; usermod -aG kvm '{safeUser}' 2>/dev/null || true";
            else if (osRelease.Contains("fedora") || osRelease.Contains("nobara") || osRelease.Contains("bazzite"))
                script = $"dnf install -y {qemuPkg} qemu-img android-tools scrcpy; usermod -aG kvm '{safeUser}' 2>/dev/null || true";
            else if (osRelease.Contains("opensuse") || osRelease.Contains("tumbleweed"))
                script = $"zypper install -y qemu android-tools scrcpy; usermod -aG kvm '{safeUser}' 2>/dev/null || true";
            else
                script = $"apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y {qemuPkg} qemu-utils android-tools-adb scrcpy; usermod -aG kvm '{safeUser}' 2>/dev/null || true";

            log.Report("Requesting elevation via pkexec to install virtualization tools...");
            return await RunStreamAsync("pkexec", new[] { "sh", "-c", script }, log);
        }
        catch (Exception ex)
        {
            log.Report($"Install error: {ex.Message}");
            return false;
        }
    }

    private static async Task<bool> RunStreamAsync(string fileName, string[] args, IProgress<string> log)
    {
        var psi = new ProcessStartInfo
        {
            FileName = fileName,
            CreateNoWindow = true,
            UseShellExecute = false,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        };
        foreach (var a in args) psi.ArgumentList.Add(a);

        using var p = Process.Start(psi);
        if (p == null) return false;
        var outTask = Task.Run(async () =>
        {
            while (await p.StandardOutput.ReadLineAsync() is { } line)
                if (!string.IsNullOrWhiteSpace(line)) log.Report(line);
        });
        var errTask = Task.Run(async () =>
        {
            while (await p.StandardError.ReadLineAsync() is { } line)
                if (!string.IsNullOrWhiteSpace(line)) log.Report(line);
        });
        await Task.WhenAll(outTask, errTask, p.WaitForExitAsync());
        return p.ExitCode == 0;
    }
}
