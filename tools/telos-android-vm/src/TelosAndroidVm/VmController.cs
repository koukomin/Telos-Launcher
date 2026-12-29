using System.Diagnostics;
using System.IO;
using System.Net.Sockets;
using System.Text;

namespace Telos.AndroidVm;

public sealed class VmController : IDisposable
{
    private Process? _qemu;
    private Process? _scrcpy;
    private CancellationTokenSource? _bridgeCts;
    private FileSystemWatcher? _toAndroidWatcher;
    private readonly HashSet<string> _pulledFiles = new(StringComparer.OrdinalIgnoreCase);

    public bool IsRunning => _qemu != null && !_qemu.HasExited;
    public string ActiveAccel { get; private set; } = "auto";

    public event Action<string>? Log;
    public event Action<bool>? StateChanged;

    public string GetSystemImagePath(VmConfig cfg)
    {
        if (!string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath) && File.Exists(cfg.CustomAndroidImagePath))
            return cfg.CustomAndroidImagePath;

        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var primary = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", $"android-system-{PlatformInfo.GuestArch}{ext}");
        if (File.Exists(primary)) return primary;

        // Legacy x64 filename compatibility
        var legacyIso = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", "blissos-x86_64.iso");
        return File.Exists(legacyIso) ? legacyIso : primary;
    }

    public async Task StartAsync(VmConfig cfg, string passphrase, IProgress<(double Percent, string Status)>? dlProgress = null)
    {
        if (IsRunning)
        {
            LaunchScrcpyWindow(cfg);
            return;
        }

        var qemu = PlatformInfo.ResolveTool(PlatformInfo.QemuBinaryName);
        var scrcpy = PlatformInfo.ResolveTool(PlatformInfo.ScrcpyName);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);

        var disk = StorageEngine.GetDiskPath(cfg);
        if (!File.Exists(disk))
            await StorageEngine.CreateVaultAsync(cfg, passphrase, new Progress<string>(m => Log?.Invoke(m)));

        var sysImage = GetSystemImagePath(cfg);
        if (!File.Exists(sysImage))
        {
            var update = await UpdateEngine.CheckAndroidUpdateAsync(cfg);
            if (!string.IsNullOrEmpty(update.ImageUrl))
            {
                Log?.Invoke($"Downloading official Android system image ({PlatformInfo.GuestArch})...");
                await UpdateEngine.DownloadFileWithProgressAsync(
                    update.ImageUrl,
                    sysImage,
                    update.ExpectedSha256,
                    dlProgress ?? new Progress<(double, string)>(p => Log?.Invoke(p.Item2)));
                cfg.CurrentAndroidId = update.Id;
                cfg.CurrentAndroidVersion = update.Version;
                ConfigStore.Save(cfg);
            }
            else
            {
                throw new InvalidOperationException(
                    PlatformInfo.IsArm64
                        ? "No ARM64 Android image configured yet. Select your LineageOS ARM64 / Cuttlefish .img in Updates -> Custom System Image."
                        : "Android system ISO not found and no download URL could be resolved.");
            }
        }

        ActiveAccel = ProbeAccel(qemu);
        Log?.Invoke($"Starting {PlatformInfo.QemuBinaryName} ({PlatformInfo.HostRid}) with accel: {ActiveAccel}");

        string? secretFile = null;
        try
        {
            var sb = new StringBuilder();
            if (PlatformInfo.IsArm64)
            {
                var cpuModel = ActiveAccel.StartsWith("tcg") ? "cortex-a72" : "host";
                sb.Append($"-accel {ActiveAccel} -machine virt -cpu {cpuModel} ");
                sb.Append($"-smp {cfg.CpuCores} -m {cfg.RamMb} ");
                var efi = PlatformInfo.FindEfiFirmwareForArm64();
                if (efi != null) sb.Append($"-bios \"{efi}\" ");
                sb.Append("-display none -device virtio-gpu-pci -device qemu-xhci -device usb-kbd -device usb-tablet ");
            }
            else
            {
                sb.Append($"-accel {ActiveAccel} -machine q35 -cpu qemu64 ");
                sb.Append($"-smp {cfg.CpuCores} -m {cfg.RamMb} ");
                sb.Append("-display none -vga virtio -usb -device usb-tablet -device virtio-keyboard-pci ");
            }

            if (cfg.VaultEncrypted)
            {
                if (string.IsNullOrEmpty(passphrase))
                    throw new InvalidOperationException("Enter your Vault password to unlock encrypted Android storage.");
                secretFile = StorageEngine.CreateSecretFile(passphrase);
                sb.Append($"--object secret,id=sec0,file=\"{secretFile}\" ");
                sb.Append($"-drive driver=qcow2,file.filename=\"{disk}\",encrypt.format=luks,encrypt.key-secret=sec0,if=virtio,discard=unmap,detect-zeroes=unmap ");
            }
            else
            {
                sb.Append($"-drive file=\"{disk}\",if=virtio,format=qcow2,discard=unmap,detect-zeroes=unmap ");
            }

            if (sysImage.EndsWith(".iso", StringComparison.OrdinalIgnoreCase))
                sb.Append($"-drive file=\"{sysImage}\",media=cdrom,readonly=on -boot order=dc ");
            else
                sb.Append($"-drive file=\"{sysImage}\",if=virtio,readonly=on ");

            sb.Append($"-netdev user,id=net0,hostfwd=tcp:127.0.0.1:{cfg.AdbPort}-:5555 ");
            sb.Append("-device virtio-net-pci,netdev=net0 -device virtio-serial-pci -monitor none -serial null -no-reboot");

            var psi = new ProcessStartInfo
            {
                FileName = qemu,
                Arguments = sb.ToString(),
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            var qemuDir = Path.GetDirectoryName(qemu);
            if (!string.IsNullOrEmpty(qemuDir)) psi.WorkingDirectory = qemuDir;

            _qemu = Process.Start(psi) ?? throw new InvalidOperationException($"Failed to start {PlatformInfo.QemuBinaryName}.");
            _qemu.EnableRaisingEvents = true;
            _qemu.Exited += (_, _) =>
            {
                StopSharedBridge();
                StateChanged?.Invoke(false);
                Log?.Invoke("Android VM stopped.");
            };

            StateChanged?.Invoke(true);
            await WaitForTcpAsync("127.0.0.1", cfg.AdbPort, TimeSpan.FromMinutes(2));
        }
        finally
        {
            StorageEngine.WipeSecretFile(secretFile);
        }

        await RunAdbAsync(adb, "start-server");
        await RunAdbAsync(adb, $"connect 127.0.0.1:{cfg.AdbPort}");
        await WaitBootCompletedAsync(adb, cfg.AdbPort);

        await SideloadTelosApkIfPresentAsync(adb, cfg);
        StartSharedBridge(adb, cfg);
        LaunchScrcpyWindow(cfg, scrcpy);
        Log?.Invoke("Telos Android VM ready (copy/paste, drag-in & TelosShared bridge active).");
    }

    public void LaunchScrcpyWindow(VmConfig cfg, string? scrcpyPath = null)
    {
        if (_scrcpy != null && !_scrcpy.HasExited) return;
        var scrcpy = scrcpyPath ?? PlatformInfo.ResolveTool(PlatformInfo.ScrcpyName);
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = scrcpy,
                Arguments = $"-s 127.0.0.1:{cfg.AdbPort} --window-title \"Telos Android ({PlatformInfo.GuestArch})\" --stay-awake --push-target /sdcard/Download/TelosShared",
                CreateNoWindow = false,
                UseShellExecute = false
            };
            var dir = Path.GetDirectoryName(scrcpy);
            if (!string.IsNullOrEmpty(dir)) psi.WorkingDirectory = dir;
            _scrcpy = Process.Start(psi);
        }
        catch (Exception ex)
        {
            Log?.Invoke($"Could not open scrcpy window: {ex.Message}");
        }
    }

    public async Task PushFileToAndroidAsync(VmConfig cfg, string localPath)
    {
        if (!File.Exists(localPath)) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        if (localPath.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
        {
            await InstallApkAsync(cfg, localPath);
        }
        else
        {
            Log?.Invoke($"Sending to Android: {Path.GetFileName(localPath)}");
            await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell mkdir -p /sdcard/Download/TelosShared");
            await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} push \"{localPath}\" \"/sdcard/Download/TelosShared/{Path.GetFileName(localPath)}\"");
        }
    }

    public async Task<bool> InstallApkAsync(VmConfig cfg, string apkPath)
    {
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        Log?.Invoke($"Installing APK: {Path.GetFileName(apkPath)}");
        var output = await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r \"{apkPath}\"");
        var ok = output.Contains("Success", StringComparison.Ordinal);
        if (!ok) Log?.Invoke($"APK install failed: {Path.GetFileName(apkPath)}");
        return ok;
    }

    public async Task StopAsync(VmConfig cfg)
    {
        StopSharedBridge();
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        try { if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(entireProcessTree: true); } catch { }
        if (_qemu != null && !_qemu.HasExited)
        {
            try { await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell reboot -p"); } catch { }
            var deadline = DateTime.UtcNow.AddSeconds(12);
            while (!_qemu.HasExited && DateTime.UtcNow < deadline) await Task.Delay(400);
            if (!_qemu.HasExited)
            {
                try { _qemu.Kill(entireProcessTree: true); } catch { }
            }
        }
        StateChanged?.Invoke(false);
    }

    private void StartSharedBridge(string adb, VmConfig cfg)
    {
        StopSharedBridge();
        var toAndroid = Path.Combine(cfg.SharedFolderPath, "ToAndroid");
        var fromAndroid = Path.Combine(cfg.SharedFolderPath, "FromAndroid");
        Directory.CreateDirectory(toAndroid);
        Directory.CreateDirectory(fromAndroid);

        _bridgeCts = new CancellationTokenSource();
        var ct = _bridgeCts.Token;

        _toAndroidWatcher = new FileSystemWatcher(toAndroid)
        {
            NotifyFilter = NotifyFilters.FileName | NotifyFilters.LastWrite,
            EnableRaisingEvents = true
        };
        _toAndroidWatcher.Created += (_, e) => Task.Run(async () =>
        {
            await Task.Delay(600);
            if (File.Exists(e.FullPath)) await PushFileToAndroidAsync(cfg, e.FullPath);
        });

        Task.Run(async () =>
        {
            await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell mkdir -p /sdcard/Download/ToWindows /sdcard/Download/TelosShared");
            while (!ct.IsCancellationRequested && IsRunning)
            {
                try
                {
                    var listing = await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell ls -1 /sdcard/Download/ToWindows");
                    foreach (var line in listing.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                    {
                        var name = line.Trim();
                        if (string.IsNullOrWhiteSpace(name) || name.Contains("No such file") || _pulledFiles.Contains(name)) continue;
                        var dest = Path.Combine(fromAndroid, Path.GetFileName(name));
                        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} pull \"/sdcard/Download/ToWindows/{name}\" \"{dest}\"");
                        if (File.Exists(dest))
                        {
                            _pulledFiles.Add(name);
                            Log?.Invoke($"Received from Android -> TelosShared/FromAndroid/{Path.GetFileName(name)}");
                        }
                    }
                }
                catch { }
                await Task.Delay(3000, ct);
            }
        }, ct);
    }

    private void StopSharedBridge()
    {
        try { _bridgeCts?.Cancel(); } catch { }
        try { _toAndroidWatcher?.Dispose(); } catch { }
        _toAndroidWatcher = null;
        _pulledFiles.Clear();
    }

    private async Task SideloadTelosApkIfPresentAsync(string adb, VmConfig cfg)
    {
        var selected = SelectTelosApk(cfg);
        if (selected == null) return;
        var (apk, version) = selected.Value;

        Log?.Invoke($"Installing/updating Telos Launcher ({Path.GetFileName(apk)})...");
        if (!await InstallApkAsync(cfg, apk)) return;
        if (version != null && UpdateEngine.CompareVersions(version, cfg.CurrentTelosVersion) > 0)
        {
            cfg.CurrentTelosVersion = version;
            ConfigStore.Save(cfg);
        }
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell cmd package set-home-activity com.dimitris.telos/de.mm20.launcher2.ui.launcher.LauncherActivity");
    }

    // A downloaded update wins only when it is newer than the APK bundled with this desktop
    // release; the bundled APK stays the fallback for fresh installations.
    private static (string Path, string? Version)? SelectTelosApk(VmConfig cfg)
    {
        var apkName = PlatformInfo.PreferredApkAssetName;
        var downloaded = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "updates", apkName);
        var bundled = new[]
        {
            Path.Combine(ConfigStore.AppBaseDir, apkName),
            Path.Combine(ConfigStore.AppBaseDir, "telos-arm64-v8a.apk"),
            Path.Combine(ConfigStore.AppBaseDir, "telos-x86_64.apk"),
        }.FirstOrDefault(File.Exists);
        var bundledVersion = BundledTelosVersion;
        var downloadedVersion = cfg.DownloadedTelosVersion;

        if (File.Exists(downloaded) && !string.IsNullOrEmpty(downloadedVersion)
            && (bundled == null || bundledVersion == null || UpdateEngine.CompareVersions(downloadedVersion, bundledVersion) > 0))
            return (downloaded, downloadedVersion);
        if (bundled != null) return (bundled, bundledVersion);
        return File.Exists(downloaded) ? (downloaded, downloadedVersion) : null;
    }

    // Release packages are published with -p:Version set to the tag of the bundled Telos APK.
    private static string? BundledTelosVersion
    {
        get
        {
            var version = typeof(VmController).Assembly.GetName().Version;
            if (version == null || (version.Major == 0 && version.Minor == 0)) return null;
            return $"{version.Major}.{version.Minor}.{Math.Max(version.Build, 0)}";
        }
    }

    private static string ProbeAccel(string qemu)
    {
        foreach (var accel in PlatformInfo.AccelCandidates)
        {
            try
            {
                using var p = Process.Start(new ProcessStartInfo
                {
                    FileName = qemu,
                    Arguments = $"-accel {accel} -machine none -nographic -version",
                    CreateNoWindow = true,
                    UseShellExecute = false,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true
                });
                if (p == null) continue;
                if (!p.WaitForExit(6000)) { try { p.Kill(true); } catch { } continue; }
                if (p.ExitCode == 0) return accel;
            }
            catch { }
        }
        return "tcg";
    }

    private async Task WaitForTcpAsync(string host, int port, TimeSpan timeout)
    {
        var deadline = DateTime.UtcNow + timeout;
        while (DateTime.UtcNow < deadline)
        {
            if (_qemu == null || _qemu.HasExited)
                throw new InvalidOperationException("QEMU exited early. Check your Vault password or virtualization settings (WHPX / HVF / KVM).");
            try
            {
                using var c = new TcpClient();
                await c.ConnectAsync(host, port);
                if (c.Connected) return;
            }
            catch { }
            await Task.Delay(500);
        }
        throw new TimeoutException($"ADB port {port} did not respond in time.");
    }

    private async Task WaitBootCompletedAsync(string adb, int port)
    {
        var deadline = DateTime.UtcNow.AddMinutes(4);
        while (DateTime.UtcNow < deadline)
        {
            if (_qemu == null || _qemu.HasExited)
                throw new InvalidOperationException("QEMU exited during Android boot.");
            await RunAdbAsync(adb, $"connect 127.0.0.1:{port}");
            var prop = await RunAdbAsync(adb, $"-s 127.0.0.1:{port} shell getprop sys.boot_completed");
            if (prop.Trim() == "1") return;
            await Task.Delay(2000);
        }
        throw new TimeoutException("Android boot did not complete in time.");
    }

    private static async Task<string> RunAdbAsync(string adb, string args)
    {
        try
        {
            using var p = Process.Start(new ProcessStartInfo
            {
                FileName = adb,
                Arguments = args,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            });
            if (p == null) return string.Empty;
            var stdoutTask = p.StandardOutput.ReadToEndAsync();
            var stderrTask = p.StandardError.ReadToEndAsync();
            using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(45));
            try { await p.WaitForExitAsync(cts.Token); }
            catch { try { p.Kill(true); } catch { } }
            return await stdoutTask;
        }
        catch
        {
            return string.Empty;
        }
    }

    public void Dispose()
    {
        StopSharedBridge();
        try { if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(true); } catch { }
        try { if (_qemu != null && !_qemu.HasExited) _qemu.Kill(true); } catch { }
    }
}
