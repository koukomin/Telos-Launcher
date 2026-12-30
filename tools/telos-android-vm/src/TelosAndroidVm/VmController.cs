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
    private CancellationTokenSource? _bootCts;
    private FileSystemWatcher? _toAndroidWatcher;
    private readonly HashSet<string> _pulledFiles = new(StringComparer.OrdinalIgnoreCase);
    private bool _isLandscape = true;

    public EmbeddedVncClient Vnc { get; } = new();
    public QemuMonitorClient Monitor { get; } = new();

    public bool IsRunning => _qemu != null && !_qemu.HasExited;
    public bool IsPaused { get; private set; }
    public bool AdbReady { get; private set; }
    public string ActiveAccel { get; private set; } = "auto";

    public event Action<string>? Log;
    public event Action<bool>? StateChanged;
    public event Action<bool>? PausedChanged;
    public event Action<bool>? AdbStateChanged;

    public string GetSystemImagePath(VmConfig cfg)
    {
        if (!string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath) && File.Exists(cfg.CustomAndroidImagePath))
            return cfg.CustomAndroidImagePath;

        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var primary = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", $"android-system-{PlatformInfo.GuestArch}{ext}");
        if (File.Exists(primary)) return primary;

        var legacyIso = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", "blissos-x86_64.iso");
        return File.Exists(legacyIso) ? legacyIso : primary;
    }

    public bool HasSystemImage(VmConfig cfg) => File.Exists(GetSystemImagePath(cfg));

    public string? FindLocalTelosApk(VmConfig cfg)
    {
        var apkName = PlatformInfo.PreferredApkAssetName;
        var candidates = new[]
        {
            Path.Combine(ConfigStore.ResolveDataRoot(cfg), "updates", apkName),
            Path.Combine(ConfigStore.AppBaseDir, apkName),
            Path.Combine(ConfigStore.AppBaseDir, "telos-arm64-v8a.apk"),
            Path.Combine(ConfigStore.AppBaseDir, "telos-x86_64.apk"),
        };
        return candidates.FirstOrDefault(File.Exists);
    }

    public async Task StartAsync(VmConfig cfg, string passphrase, IProgress<(double Percent, string Status)>? dlProgress = null)
    {
        if (IsRunning)
        {
            await Vnc.ConnectAsync("127.0.0.1", cfg.VncPort, TimeSpan.FromSeconds(8));
            return;
        }

        var qemu = PlatformInfo.ResolveTool(PlatformInfo.QemuBinaryName);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);

        var disk = StorageEngine.GetDiskPath(cfg);
        if (!File.Exists(disk))
            await StorageEngine.CreateVaultAsync(cfg, passphrase, new Progress<string>(m => Log?.Invoke(m)));

        var sysImage = GetSystemImagePath(cfg);
        var needIso = !cfg.BootFromInstalledDiskOnly;
        if (needIso && !File.Exists(sysImage))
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
                        ? "No ARM64 Android image configured yet. Select your LineageOS ARM64 / Cuttlefish .img in Updates."
                        : "Android system ISO not found and no download URL could be resolved.");
            }
        }

        Monitor.Port = cfg.MonitorPort;
        ActiveAccel = ProbeAccel(qemu);
        var vncDisplay = Math.Clamp(cfg.VncPort - 5900, 0, 99);
        Log?.Invoke($"Starting {PlatformInfo.QemuBinaryName} ({PlatformInfo.HostRid}) · accel={ActiveAccel} · VNC=127.0.0.1:{cfg.VncPort}");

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
                sb.Append("-device virtio-gpu-pci -device qemu-xhci -device usb-kbd -device usb-tablet ");
            }
            else
            {
                sb.Append($"-accel {ActiveAccel} -machine q35 -cpu qemu64 ");
                sb.Append($"-smp {cfg.CpuCores} -m {cfg.RamMb} ");
                sb.Append("-vga virtio -usb -device usb-tablet -device virtio-keyboard-pci ");
            }

            // Built-in loopback display (VNC) + loopback control monitor
            sb.Append($"-display none -vnc 127.0.0.1:{vncDisplay} ");
            sb.Append($"-monitor tcp:127.0.0.1:{cfg.MonitorPort},server,nowait ");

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

            if (needIso && File.Exists(sysImage))
            {
                if (sysImage.EndsWith(".iso", StringComparison.OrdinalIgnoreCase))
                    sb.Append($"-drive file=\"{sysImage}\",media=cdrom,readonly=on -boot order=dc ");
                else
                    sb.Append($"-drive file=\"{sysImage}\",if=virtio,readonly=on ");
            }
            else
            {
                sb.Append("-boot order=c ");
            }

            sb.Append($"-netdev user,id=net0,hostfwd=tcp:127.0.0.1:{cfg.AdbPort}-:5555 ");
            sb.Append("-device virtio-net-pci,netdev=net0 -device virtio-serial-pci -serial null -no-reboot");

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
                StopBackgroundTasks();
                Vnc.Disconnect();
                IsPaused = false;
                AdbReady = false;
                PausedChanged?.Invoke(false);
                AdbStateChanged?.Invoke(false);
                StateChanged?.Invoke(false);
                Log?.Invoke("Android VM stopped.");
            };

            IsPaused = false;
            AdbReady = false;
            StateChanged?.Invoke(true);
            PausedChanged?.Invoke(false);
            AdbStateChanged?.Invoke(false);

            // Immediately attach the built-in display so the user sees BIOS / Bliss OS menu / installer / Android live!
            await Vnc.ConnectAsync("127.0.0.1", cfg.VncPort, TimeSpan.FromSeconds(18));
            Log?.Invoke("Built-in VM display connected.");

            // Give QEMU a moment to read the LUKS key file before wiping it on exit
            await Task.Delay(1200);
        }
        finally
        {
            StorageEngine.WipeSecretFile(secretFile);
        }

        // Wait for Android ADB + auto-install Telos in background without blocking the live screen
        _bootCts?.Cancel();
        _bootCts = new CancellationTokenSource();
        var ct = _bootCts.Token;
        _ = Task.Run(() => PostBootAdbSetupAsync(adb, cfg, ct), ct);
    }

    private async Task PostBootAdbSetupAsync(string adb, VmConfig cfg, CancellationToken ct)
    {
        try
        {
            await WaitForTcpAsync("127.0.0.1", cfg.AdbPort, TimeSpan.FromMinutes(15), ct);
            if (ct.IsCancellationRequested || !IsRunning) return;

            await RunAdbAsync(adb, "start-server");
            await RunAdbAsync(adb, $"connect 127.0.0.1:{cfg.AdbPort}");
            await WaitBootCompletedAsync(adb, cfg.AdbPort, ct);
            if (ct.IsCancellationRequested || !IsRunning) return;

            AdbReady = true;
            AdbStateChanged?.Invoke(true);
            Log?.Invoke("Android ADB connected! Preparing Telos Launcher & TelosShared bridge...");

            await EnsureAndSideloadTelosApkAsync(adb, cfg);
            await EnsureAndSideloadAddonsAsync(adb, cfg);
            StartSharedBridge(adb, cfg);
            Log?.Invoke("Telos Android VM ready (embedded display + drag-in + TelosShared bridge active).");
        }
        catch (OperationCanceledException) { }
        catch (Exception ex)
        {
            Log?.Invoke($"ADB auto-setup note: {ex.Message}");
        }
    }

    public async Task InstallLocalBaseImageAsync(VmConfig cfg, string sourceQcow2)
    {
        if (IsRunning) throw new InvalidOperationException("Stop the VM before importing a base image.");
        if (!File.Exists(sourceQcow2)) throw new FileNotFoundException("Base image not found.", sourceQcow2);
        var dest = StorageEngine.GetDiskPath(cfg);
        Directory.CreateDirectory(Path.GetDirectoryName(dest)!);
        Log?.Invoke($"Importing pre-built base image -> {dest} ...");
        await Task.Run(() => File.Copy(sourceQcow2, dest, overwrite: true));
        cfg.BootFromInstalledDiskOnly = true;
        cfg.VaultEncrypted = false; // Prebuilt raw/qcow2 bases are unencrypted until re-converted
        ConfigStore.Save(cfg);
        Log?.Invoke("Pre-built Android base image ready! 'Boot Installed Disk Only' enabled automatically.");
    }

    private async Task EnsureAndSideloadAddonsAsync(string adb, VmConfig cfg)
    {
        if (cfg.EnableMicroG)
        {
            try
            {
                var apks = AddonManager.ListLocalAddonApks(cfg, "microg");
                if (apks.Count == 0 && cfg.AutoUpdateMicroG)
                {
                    var info = await AddonManager.CheckMicroGAsync(cfg);
                    if (info.ApkAssets.Count > 0)
                    {
                        Log?.Invoke($"Auto-downloading microG v{info.LatestVersion}...");
                        apks = await AddonManager.DownloadAddonApksAsync(cfg, info, new Progress<(double, string)>(p => Log?.Invoke(p.Item2)));
                    }
                }
                foreach (var apk in apks)
                {
                    Log?.Invoke($"Installing microG component: {Path.GetFileName(apk)}");
                    await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r -g \"{apk}\"");
                }
            }
            catch (Exception ex) { Log?.Invoke($"microG auto-install note: {ex.Message}"); }
        }

        if (cfg.EnableRoot)
        {
            try
            {
                var id = string.Equals(cfg.RootProvider, "kernelsu", StringComparison.OrdinalIgnoreCase) ? "kernelsu" : "magisk";
                var apks = AddonManager.ListLocalAddonApks(cfg, id);
                if (apks.Count == 0 && cfg.AutoUpdateRoot)
                {
                    var info = await AddonManager.CheckRootManagerAsync(cfg);
                    if (info.ApkAssets.Count > 0)
                    {
                        Log?.Invoke($"Auto-downloading {id} v{info.LatestVersion}...");
                        apks = await AddonManager.DownloadAddonApksAsync(cfg, info, new Progress<(double, string)>(p => Log?.Invoke(p.Item2)));
                    }
                }
                foreach (var apk in apks)
                {
                    Log?.Invoke($"Installing Root manager: {Path.GetFileName(apk)}");
                    await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r \"{apk}\"");
                }
            }
            catch (Exception ex) { Log?.Invoke($"Root manager auto-install note: {ex.Message}"); }
        }
    }

    public async Task<bool> PauseOrResumeAsync()
    {
        if (!IsRunning) return false;
        if (IsPaused)
        {
            await Monitor.ResumeAsync();
            IsPaused = false;
        }
        else
        {
            await Monitor.PauseAsync();
            IsPaused = true;
        }
        PausedChanged?.Invoke(IsPaused);
        return IsPaused;
    }

    public async Task ResetAsync()
    {
        if (!IsRunning) return;
        IsPaused = false;
        PausedChanged?.Invoke(false);
        await Monitor.ResetAsync();
    }

    public async Task SendCtrlAltDelAsync()
    {
        if (!IsRunning) return;
        await Monitor.SendCtrlAltDelAsync();
    }

    public async Task<string> SaveSnapshotAsync(string tag = "telos-quick")
    {
        if (!IsRunning) return "VM not running.";
        return await Monitor.SaveSnapshotAsync(tag);
    }

    public async Task<string> LoadSnapshotAsync(string tag = "telos-quick")
    {
        if (!IsRunning) return "VM not running.";
        return await Monitor.LoadSnapshotAsync(tag);
    }

    public async Task SendAndroidKeyAsync(VmConfig cfg, int keyCode)
    {
        if (!AdbReady) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell input keyevent {keyCode}");
    }

    public async Task ToggleOrientationAsync(VmConfig cfg)
    {
        if (!AdbReady) return;
        _isLandscape = !_isLandscape;
        var rot = _isLandscape ? 0 : 1;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell settings put system accelerometer_rotation 0");
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell settings put system user_rotation {rot}");
    }

    public string? SaveScreenshot(VmConfig cfg)
    {
        var png = Vnc.CapturePngFrame();
        if (png == null || png.Length == 0) return null;
        var dir = Path.Combine(cfg.SharedFolderPath, "Screenshots");
        Directory.CreateDirectory(dir);
        var path = Path.Combine(dir, $"telos-vm-{DateTime.Now:yyyyMMdd-HHmmss}.png");
        File.WriteAllBytes(path, png);
        return path;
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
            Log?.Invoke($"Installing APK: {Path.GetFileName(localPath)}");
            var res = await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r \"{localPath}\"");
            if (!string.IsNullOrWhiteSpace(res)) Log?.Invoke(res.Trim());
        }
        else
        {
            Log?.Invoke($"Sending to Android: {Path.GetFileName(localPath)}");
            await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell mkdir -p /sdcard/Download/TelosShared");
            await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} push \"{localPath}\" \"/sdcard/Download/TelosShared/{Path.GetFileName(localPath)}\"");
        }
    }

    public async Task StopAsync(VmConfig cfg)
    {
        StopBackgroundTasks();
        Vnc.Disconnect();
        try { if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(entireProcessTree: true); } catch { }
        if (_qemu != null && !_qemu.HasExited)
        {
            try { await Monitor.PowerDownAsync(); } catch { }
            if (AdbReady)
            {
                var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
                try { await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell reboot -p"); } catch { }
            }
            var deadline = DateTime.UtcNow.AddSeconds(10);
            while (!_qemu.HasExited && DateTime.UtcNow < deadline) await Task.Delay(350);
            if (!_qemu.HasExited)
            {
                try { _qemu.Kill(entireProcessTree: true); } catch { }
            }
        }
        IsPaused = false;
        AdbReady = false;
        PausedChanged?.Invoke(false);
        AdbStateChanged?.Invoke(false);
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

    private void StopBackgroundTasks()
    {
        try { _bootCts?.Cancel(); } catch { }
        StopSharedBridge();
    }

    private async Task EnsureAndSideloadTelosApkAsync(string adb, VmConfig cfg)
    {
        var apk = FindLocalTelosApk(cfg);
        if (apk == null && cfg.AutoUpdateTelos)
        {
            try
            {
                var info = await UpdateEngine.CheckTelosUpdateAsync(cfg);
                if (!string.IsNullOrEmpty(info.ApkUrl))
                {
                    var dest = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "updates", PlatformInfo.PreferredApkAssetName);
                    Log?.Invoke($"Auto-downloading Telos Launcher v{info.LatestVersion}...");
                    await UpdateEngine.DownloadFileWithProgressAsync(
                        info.ApkUrl,
                        dest,
                        null,
                        new Progress<(double, string)>(p => { if (p.Item1 % 20 < 1) Log?.Invoke(p.Item2); }));
                    cfg.CurrentTelosVersion = info.LatestVersion;
                    ConfigStore.Save(cfg);
                    apk = dest;
                }
            }
            catch (Exception ex)
            {
                Log?.Invoke($"Could not auto-download Telos APK: {ex.Message}");
            }
        }

        if (apk == null) return;
        Log?.Invoke($"Installing/updating Telos Launcher ({Path.GetFileName(apk)})...");
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r \"{apk}\"");
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell cmd package set-home-activity com.dimitris.telos/de.mm20.launcher2.ui.launcher.LauncherActivity");
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell input keyevent 3");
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

    private async Task WaitForTcpAsync(string host, int port, TimeSpan timeout, CancellationToken ct)
    {
        var deadline = DateTime.UtcNow + timeout;
        while (DateTime.UtcNow < deadline && !ct.IsCancellationRequested)
        {
            if (_qemu == null || _qemu.HasExited)
                throw new InvalidOperationException("QEMU exited early.");
            try
            {
                using var c = new TcpClient();
                await c.ConnectAsync(host, port, ct);
                if (c.Connected) return;
            }
            catch { }
            await Task.Delay(1000, ct);
        }
        throw new TimeoutException($"ADB port {port} did not respond in time.");
    }

    private async Task WaitBootCompletedAsync(string adb, int port, CancellationToken ct)
    {
        var deadline = DateTime.UtcNow.AddMinutes(5);
        while (DateTime.UtcNow < deadline && !ct.IsCancellationRequested)
        {
            if (_qemu == null || _qemu.HasExited)
                throw new InvalidOperationException("QEMU exited during Android boot.");
            await RunAdbAsync(adb, $"connect 127.0.0.1:{port}");
            var prop = await RunAdbAsync(adb, $"-s 127.0.0.1:{port} shell getprop sys.boot_completed");
            if (prop.Trim() == "1") return;
            await Task.Delay(2000, ct);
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
        StopBackgroundTasks();
        Vnc.Dispose();
        try { if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(true); } catch { }
        try { if (_qemu != null && !_qemu.HasExited) _qemu.Kill(true); } catch { }
    }
}
