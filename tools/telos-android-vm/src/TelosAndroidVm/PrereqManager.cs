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
    public string HypervisorHint { get; set; } = string.Empty;
    public string MissingSummary { get; set; } = string.Empty;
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
        var (accelOk, accelName, accelDetail, hvHint) = ProbeHardwareAccel(qemuOk ? qemu : null);
        report.HardwareAccelReady = accelOk;
        report.HardwareAccelName = accelName;
        report.HypervisorHint = hvHint;
        report.Items.Add(new PrereqItem { Name = $"Hardware Virtualization ({accelName})", Found = accelOk, Detail = accelDetail });

        report.AllCoreReady = qemuOk && imgOk && adbOk;
        var missing = new List<string>();
        if (!qemuOk) missing.Add("QEMU");
        if (!imgOk) missing.Add("qemu-img");
        if (!adbOk) missing.Add("ADB");
        if (!accelOk) missing.Add($"{accelName} Hypervisor");
        report.MissingSummary = missing.Count == 0
            ? string.Empty
            : $"Missing backend: {string.Join(", ", missing)}";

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

    private static (bool Ok, string Name, string Detail, string Hint) ProbeHardwareAccel(string? qemuPath)
    {
        if (PlatformInfo.IsLinux)
        {
            var kvm = new FileInfo("/dev/kvm");
            if (!kvm.Exists)
                return (false, "KVM", "/dev/kvm not found — enable VT-x/AMD-V/SVM in BIOS", "Enable virtualization (Intel VT-x / AMD SVM) in BIOS/UEFI and load kvm_intel or kvm_amd.");
            try
            {
                using var fs = File.Open("/dev/kvm", FileMode.Open, FileAccess.ReadWrite, FileShare.ReadWrite);
                return (true, "KVM", "/dev/kvm accessible (near-metal speed)", string.Empty);
            }
            catch
            {
                return (false, "KVM", "/dev/kvm permission denied — add user to kvm group", "Run: sudo usermod -aG kvm $USER  (then sign out & back in)");
            }
        }
        if (PlatformInfo.IsMacOS)
        {
            var outText = RunQuickProbe("/usr/sbin/sysctl", new[] { "-n", "kern.hv_support" }, 2000);
            if (outText.Trim() == "1")
                return (true, "HVF", "macOS Hypervisor.framework active", string.Empty);
            return (false, "HVF", "Hypervisor.framework unavailable (kern.hv_support != 1)", "Nested virtualization or unsupported CPU; VM will fall back to slow software emulation (TCG).");
        }
        if (PlatformInfo.IsWindows)
        {
            if (!string.IsNullOrEmpty(qemuPath))
            {
                var (code, output) = RunQuickProbeWithCode(qemuPath, new[] { "-accel", "whpx", "-machine", "none", "-version" }, 3500);
                if (code == 0 && !output.Contains("not supported", StringComparison.OrdinalIgnoreCase))
                {
                    return (true, "WHPX", "Windows Hypervisor Platform active", string.Empty);
                }
            }
            var psOut = RunQuickProbe("powershell.exe", new[] { "-NoProfile", "-NonInteractive", "-Command", "try { (Get-WindowsOptionalFeature -Online -FeatureName HypervisorPlatform).State } catch { (Get-CimInstance Win32_ComputerSystem).HypervisorPresent }" }, 4000);
            if (psOut.Contains("Enabled", StringComparison.OrdinalIgnoreCase) || psOut.Trim().Equals("True", StringComparison.OrdinalIgnoreCase))
                return (true, "WHPX", "Windows Hypervisor Platform enabled", string.Empty);
            return (false, "WHPX", "Windows Hypervisor Platform is OFF (enable for fast VM)", "Run as Admin: Enable-WindowsOptionalFeature -Online -FeatureName HypervisorPlatform -All -NoRestart  (or enable in Windows Features & reboot).");
        }
        return (false, "TCG", "Software emulation fallback", "Hardware hypervisor not detected on this OS.");
    }

    private static string RunQuickProbe(string exe, string[] args, int timeoutMs)
        => RunQuickProbeWithCode(exe, args, timeoutMs).Output;

    private static (int ExitCode, string Output) RunQuickProbeWithCode(string exe, string[] args, int timeoutMs)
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
            if (p == null) return (-1, string.Empty);
            var stdout = p.StandardOutput.ReadToEndAsync();
            var stderr = p.StandardError.ReadToEndAsync();
            if (!p.WaitForExit(timeoutMs)) { try { p.Kill(true); } catch { } return (-1, string.Empty); }
            var combined = (stdout.Result + "\n" + stderr.Result).Trim();
            return (p.ExitCode, combined);
        }
        catch { return (-1, string.Empty); }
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
