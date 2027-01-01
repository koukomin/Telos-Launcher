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
    private readonly SemaphoreSlim _telosUpdateGate = new(1, 1);
    private FileSystemWatcher? _toAndroidWatcher;
    private readonly HashSet<string> _pulledFiles = new(StringComparer.OrdinalIgnoreCase);
    private bool _isLandscape = true;

    public EmbeddedVncClient Vnc { get; } = new();
    public QemuMonitorClient Monitor { get; } = new();

    public bool IsRunning => _qemu != null && !_qemu.HasExited;
    public bool IsPaused { get; private set; }
    public bool AdbReady { get; private set; }
    public string ActiveAccel { get; private set; } = "auto";

    private readonly List<Process> _appWindows = new();
    private Process? _recorder;
    private string? _lastRecordingPath;
    private readonly HashSet<string> _seenNotifs = new(StringComparer.Ordinal);
    private CancellationTokenSource? _notifCts;
    private CancellationTokenSource? _macroCts;
    private string? _incognitoOverlayPath;
    private string? _lastForegroundPkg;
    private bool _lastBatterySaverActive;
    private volatile bool _windowHiddenOrIdle;

    public bool IsRecording => _recorder != null && !_recorder.HasExited;
    public string ActiveGpuMode { get; private set; } = "virtio-2d";
    public bool IsIncognitoActive => !string.IsNullOrEmpty(_incognitoOverlayPath);
    private readonly Stopwatch _bootWatch = new();
    public long LastBootMs { get; private set; }

    public void SetIdleMode(bool idle)
    {
        _windowHiddenOrIdle = idle;
        Vnc.SetPausedIdle(idle || IsPaused);
    }

    public event Action<string>? Log;
    public event Action<bool>? StateChanged;
    public event Action<bool>? PausedChanged;
    public event Action<bool>? AdbStateChanged;
    public event Action? GuestPostBootReady;
    public event Action<AppAutoProfile>? AppAutoProfileTriggered;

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

    // Setup indication only. The installer always verifies the cached file.
    public string? FindLocalTelosApk(VmConfig cfg)
    {
        try { return TelosGuestApkCache.CachedCandidatePath(ConfigStore.ResolveDataRoot(cfg), PreferredGuestAbi); }
        catch (IOException) { return null; }
        catch (UnauthorizedAccessException) { return null; }
    }

    private static string PreferredGuestAbi => PlatformInfo.IsArm64 ? "arm64-v8a" : "x86_64";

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

        var precheck = DiskCompactAndPrecheck.RunBootPrecheck(cfg);
        if (!precheck.Ok)
            Log?.Invoke($"⚠ Boot pre-check warning: {precheck.Summary}");
        else
            Log?.Invoke(precheck.Summary);

        Monitor.Port = cfg.MonitorPort;
        Vnc.EnableZlibCompression = cfg.EnableVncZlib;
        ActiveAccel = ProbeAccel(qemu);
        var vncDisplay = Math.Clamp(cfg.VncPort - 5900, 0, 99);
        Log?.Invoke($"Starting {PlatformInfo.QemuBinaryName} ({PlatformInfo.HostRid}) · accel={ActiveAccel} · VNC=127.0.0.1:{cfg.VncPort} (zlib={cfg.EnableVncZlib})");

        string? secretFile = null;
        try
        {
            var sb = new StringBuilder();
            var isGaming = string.Equals(cfg.PerformanceProfile, "gaming", StringComparison.OrdinalIgnoreCase);
            var isLowRam = string.Equals(cfg.PerformanceProfile, "low-ram", StringComparison.OrdinalIgnoreCase);
            var hasHwAccel = !ActiveAccel.StartsWith("tcg", StringComparison.OrdinalIgnoreCase);

            var (vgaArgs, gpuMode) = GpuAudioEngine.BuildGraphicsArgs(cfg, qemu);
            ActiveGpuMode = gpuMode;
            var audioArgs = GpuAudioEngine.BuildAudioArgs(cfg, qemu);

            if (PlatformInfo.IsArm64)
            {
                var cpuModel = hasHwAccel ? "host" : "cortex-a72";
                sb.Append($"-accel {ActiveAccel} -machine virt -cpu {cpuModel} ");
                sb.Append($"-smp cores={cfg.CpuCores},threads=1 -m {cfg.RamMb} ");
                var efi = PlatformInfo.FindEfiFirmwareForArm64();
                if (efi != null) sb.Append($"-bios \"{efi}\" ");
                sb.Append(vgaArgs);
                sb.Append("-device qemu-xhci,id=telosxhci -device usb-kbd -device usb-tablet ");
                sb.Append(audioArgs);
            }
            else
            {
                var cpuModel = hasHwAccel
                    ? (string.Equals(ActiveAccel, "kvm", StringComparison.OrdinalIgnoreCase)
                        ? "host,l3-cache=on,migratable=off"
                        : "host")
                    : "qemu64";
                sb.Append($"-accel {ActiveAccel} -machine q35 -cpu {cpuModel} ");
                sb.Append($"-smp cores={cfg.CpuCores},threads=1 -m {cfg.RamMb} ");
                sb.Append(vgaArgs);
                sb.Append("-device qemu-xhci,id=telosxhci -device usb-tablet -device virtio-keyboard-pci ");
                sb.Append(audioArgs);
            }

            // Performance devices: optional Linux memfd zero-copy RAM, fast entropy & dynamic memory ballooning
            var useMemfd = QemuPerfTuningHelper.SupportsLinuxMemfd(cfg);
            if (useMemfd)
                sb.Append(QemuPerfTuningHelper.BuildMemoryArgs(cfg, true));
            sb.Append("-device virtio-rng-pci ");
            if (!isLowRam)
                sb.Append("-device virtio-balloon-pci ");

            // Optional fast 9p shared folder (falls back seamlessly to ADB TelosShared bridge)
            sb.Append(VmInstanceManager.BuildFastSharedArgs(cfg));

            // Static USB Passthrough (e.g., UVC webcam for Telos Camera)
            var usbList = cfg.UsbPassthroughDevices ?? new List<string>();
            foreach (var rawId in usbList)
            {
                if (UsbPassthroughManager.TryParseId(rawId, out var vid, out var pid))
                {
                    var devId = UsbPassthroughManager.BuildQemuDeviceId(vid, pid);
                    sb.Append($"-device usb-host,id={devId},bus=telosxhci.0,vendorid=0x{vid},productid=0x{pid} ");
                }
            }

            // Built-in loopback display (VNC) + loopback control monitor
            sb.Append($"-display none -vnc 127.0.0.1:{vncDisplay} ");
            sb.Append($"-monitor tcp:127.0.0.1:{cfg.MonitorPort},server,nowait ");

            // Respect instance clone disk when launched with --instance <name>
            var activeDisk = disk;
            if (!string.IsNullOrWhiteSpace(cfg.ActiveInstanceName) &&
                !string.Equals(cfg.ActiveInstanceName, "default", StringComparison.OrdinalIgnoreCase))
            {
                var instDisk = Path.Combine(VmInstanceManager.GetInstancesDir(cfg), $"{VmInstanceManager.SanitizeName(cfg.ActiveInstanceName)}.qcow2");
                if (File.Exists(instDisk)) activeDisk = instDisk;
            }

            // Optional disposable Incognito overlay (zero trace on VM exit)
            _incognitoOverlayPath = null;
            if (cfg.IncognitoMode && !cfg.VaultEncrypted)
            {
                var overlay = await IncognitoSession.CreateOverlayAsync(cfg);
                if (!string.IsNullOrEmpty(overlay))
                {
                    _incognitoOverlayPath = overlay;
                    activeDisk = overlay;
                    Log?.Invoke("Incognito disposable session ACTIVE — all writes vanish when VM stops.");
                }
                else
                {
                    Log?.Invoke("Incognito overlay unavailable (check qemu-img); continuing on normal disk.");
                }
            }
            else if (cfg.IncognitoMode && cfg.VaultEncrypted)
            {
                Log?.Invoke("Incognito overlay requires unencrypted base image; starting encrypted vault normally.");
            }

            var diskCacheFlags = isGaming ? ",cache=writeback,aio=threads,l2-cache-size=16M" : ",l2-cache-size=8M";
            if (cfg.VaultEncrypted && activeDisk == disk)
            {
                if (string.IsNullOrEmpty(passphrase))
                    throw new InvalidOperationException("Enter your Vault password to unlock encrypted Android storage.");
                secretFile = StorageEngine.CreateSecretFile(passphrase);
                sb.Append($"--object secret,id=sec0,file=\"{secretFile}\" ");
                sb.Append($"-drive driver=qcow2,file.filename=\"{activeDisk}\",encrypt.format=luks,encrypt.key-secret=sec0,if=virtio,discard=unmap,detect-zeroes=unmap{diskCacheFlags} ");
            }
            else
            {
                var blkQueues = QemuPerfTuningHelper.BuildBlkQueueFlag(cfg);
                sb.Append($"-object iothread,id=io0 ");
                sb.Append($"-drive id=telosdisk,file=\"{activeDisk}\",if=none,format=qcow2,discard=unmap,detect-zeroes=unmap{diskCacheFlags} ");
                sb.Append($"-device virtio-blk-pci,drive=telosdisk,iothread=io0{blkQueues} ");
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

            _bootWatch.Restart();
            _qemu = Process.Start(psi) ?? throw new InvalidOperationException($"Failed to start {PlatformInfo.QemuBinaryName}.");
            _qemu.EnableRaisingEvents = true;
            _qemu.Exited += (_, _) =>
            {
                StopBackgroundTasks();
                Vnc.Disconnect();
                if (!string.IsNullOrEmpty(_incognitoOverlayPath))
                {
                    IncognitoSession.CleanupOverlay(_incognitoOverlayPath);
                    _incognitoOverlayPath = null;
                    Log?.Invoke("Incognito disposable overlay permanently wiped.");
                }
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

            // Optional Warm-Boot instant resume from saved telos-warm state
            if (cfg.WarmBootEnabled && !cfg.IncognitoMode)
            {
                try
                {
                    var snaps = await ListSnapshotsAsync();
                    if (snaps.Any(s => string.Equals(s.Tag, "telos-warm", StringComparison.OrdinalIgnoreCase)))
                    {
                        var res = await Monitor.LoadSnapshotAsync("telos-warm");
                        Log?.Invoke(res.Contains("Error", StringComparison.OrdinalIgnoreCase)
                            ? "Warm-Boot skipped; booting cold."
                            : "Warm-Boot resumed instant state ('telos-warm')!");
                    }
                }
                catch { }
            }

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

            _bootWatch.Stop();
            LastBootMs = _bootWatch.ElapsedMilliseconds;
            AdbReady = true;
            AdbStateChanged?.Invoke(true);
            Log?.Invoke($"Android ADB connected in {LastBootMs / 1000.0:F1}s! Preparing Telos Launcher & TelosShared bridge...");

            await SavePreUpdateSafetySnapshotAsync(cfg);
            await EnsureAndSideloadTelosApkAsync(adb, cfg, ct);
            await EnsureAndSideloadAddonsAsync(adb, cfg);
            await ApplyGuestGamingTweaksAsync(cfg);

            if (cfg.PrivateDnsMode != "off")
                Log?.Invoke(await GuestPowerTools.ApplyPrivateDnsAsync(adb, cfg.AdbPort, cfg.PrivateDnsMode, cfg.CustomPrivateDnsHost));
            if (cfg.DeviceSpoofProfile != "default")
                Log?.Invoke(await GuestPowerTools.ApplyDeviceSpoofHintAsync(adb, cfg.AdbPort, cfg.DeviceSpoofProfile));

            StartSharedBridge(adb, cfg);
            if (cfg.EnableNotificationForwarding) StartNotificationForwarder(adb, cfg);
            if (cfg.EnableHostAppShortcuts)
            {
                try
                {
                    var apps = await ListInstalledGuestAppsAsync(cfg);
                    await SyncGuestAppIconsAsync(cfg, apps);
                    HostAppIntegration.InstallShortcuts(apps, cfg.WindowedAppMode, cfg);
                    Log?.Invoke($"Synced {apps.Count} OS app shortcuts with icons (priority={cfg.IconPriority}, windowed={cfg.WindowedAppMode}).");
                }
                catch (Exception ex) { Log?.Invoke($"App shortcut sync note: {ex.Message}"); }
            }
            Log?.Invoke($"Telos Android VM ready (profile={cfg.PerformanceProfile}, gpu={ActiveGpuMode}, accel={ActiveAccel}).");
            GuestPostBootReady?.Invoke();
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
        Vnc.SetPausedIdle(IsPaused || _windowHiddenOrIdle);
        return IsPaused;
    }

    public VmPerfSnapshot GetLivePerfSnapshot(VmConfig cfg)
    {
        var pwr = LaptopAutoPilot.Probe();
        return new VmPerfSnapshot(
            Vnc.CurrentFps,
            Vnc.CurrentKbps,
            Vnc.ActiveEncoding,
            ActiveAccel,
            ActiveGpuMode,
            cfg.RamMb,
            pwr.OnBattery,
            IsPaused,
            IsRunning,
            AdbReady);
    }

    public async Task<string> ReclaimBalloonRamAsync(int targetMb)
    {
        if (!IsRunning) return "VM not running.";
        var msg = await QemuPerfTuningHelper.ReclaimBalloonRamAsync(Monitor, targetMb);
        Log?.Invoke(msg);
        return msg;
    }

    public async Task<string> RunGuestTrimNowAsync(VmConfig cfg)
    {
        if (!AdbReady) return "Start VM and wait for ADB before trimming.";
        var msg = await QemuPerfTuningHelper.RunGuestTrimAsync(cfg.AdbPort);
        Log?.Invoke(msg);
        return msg;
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

    public async Task<string> DeleteSnapshotAsync(string tag)
    {
        if (!IsRunning) return "VM not running.";
        return await Monitor.SendCommandAsync($"delvm {SanitizeSnapTag(tag)}", 10_000);
    }

    public async Task<string> SaveNamedSnapshotWithThumbAsync(VmConfig cfg, string tag, string note = "")
    {
        if (!IsRunning) return "VM not running.";
        var safe = NamedSnapshotManager.SanitizeTag(tag);
        var res = await Monitor.SaveSnapshotAsync(safe);
        var png = Vnc.CapturePngFrame();
        NamedSnapshotManager.SaveMetaAndThumb(cfg, safe, png, note);
        return string.IsNullOrWhiteSpace(res) ? $"Saved snapshot '{safe}' with thumbnail." : res.Trim();
    }

    public bool IsVncStale(TimeSpan threshold) =>
        IsRunning && !IsPaused && Vnc.IsConnected && (DateTime.UtcNow - Vnc.LastFrameUtc) > threshold;

    public async Task SavePreUpdateSafetySnapshotAsync(VmConfig cfg)
    {
        if (!cfg.AutoSafetySnapshotBeforeUpdate || !IsRunning) return;
        try
        {
            var res = await Monitor.SaveSnapshotAsync("telos-pre-update");
            Log?.Invoke($"Safety snapshot 'telos-pre-update' saved: {res.Trim()}");
        }
        catch (Exception ex) { Log?.Invoke($"Safety snapshot note: {ex.Message}"); }
    }

    public async Task<List<VmSnapshotInfo>> ListSnapshotsAsync()
    {
        if (!IsRunning) return new List<VmSnapshotInfo>();
        var raw = await Monitor.SendCommandAsync("info snapshots", 5000);
        return VmInstanceManager.ParseSnapshots(raw);
    }

    private static string SanitizeSnapTag(string tag)
    {
        var sb = new StringBuilder();
        foreach (var ch in tag ?? "")
            if (char.IsLetterOrDigit(ch) || ch is '-' or '_') sb.Append(ch);
        return sb.Length == 0 ? "telos-quick" : sb.ToString();
    }

    // --- Built-in Video Recording (scrcpy --record MP4) ---
    public string ToggleRecording(VmConfig cfg)
    {
        if (IsRecording)
        {
            try { _recorder?.Kill(entireProcessTree: true); } catch { }
            _recorder = null;
            return $"Recording stopped: {Path.GetFileName(_lastRecordingPath ?? "video.mp4")}";
        }
        if (!AdbReady) return "Start the VM and wait for ADB before recording.";
        var scrcpy = PlatformInfo.ResolveTool(PlatformInfo.ScrcpyName);
        var dir = Path.Combine(cfg.SharedFolderPath, "Recordings");
        Directory.CreateDirectory(dir);
        _lastRecordingPath = Path.Combine(dir, $"telos-rec-{DateTime.Now:yyyyMMdd-HHmmss}.mp4");
        try
        {
            var psi = new ProcessStartInfo { FileName = scrcpy, CreateNoWindow = true, UseShellExecute = false };
            psi.ArgumentList.Add("-s");
            psi.ArgumentList.Add($"127.0.0.1:{cfg.AdbPort}");
            psi.ArgumentList.Add("--no-window");
            psi.ArgumentList.Add("--record");
            psi.ArgumentList.Add(_lastRecordingPath);
            _recorder = Process.Start(psi);
            return $"Recording to TelosShared/Recordings/{Path.GetFileName(_lastRecordingPath)}...";
        }
        catch (Exception ex) { return $"Could not start recording: {ex.Message}"; }
    }

    public async Task PlayMacroAsync(VmConfig cfg, IReadOnlyList<MacroAction> actions, int loopCount = 1, int jitterMs = 0)
    {
        if (!AdbReady || actions.Count == 0) return;
        _macroCts?.Cancel();
        _macroCts = new CancellationTokenSource();
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        await InputAutomation.PlayMacroAsync(adb, cfg.AdbPort, actions, _macroCts.Token, loopCount, jitterMs);
    }

    public void StopMacro()
    {
        try { _macroCts?.Cancel(); } catch { }
    }

    public void StartNotificationForwarder(string adb, VmConfig cfg)
    {
        try { _notifCts?.Cancel(); } catch { }
        _notifCts = new CancellationTokenSource();
        var ct = _notifCts.Token;
        _ = Task.Run(async () =>
        {
            while (!ct.IsCancellationRequested && IsRunning && AdbReady)
            {
                try
                {
                    if (cfg.EnableNotificationForwarding && !_windowHiddenOrIdle)
                    {
                        var items = await GuestPowerTools.PollNotificationsAsync(adb, cfg.AdbPort);
                        foreach (var (key, title, text) in items)
                        {
                            if (_seenNotifs.Add(key))
                                GuestPowerTools.ShowHostToast(string.IsNullOrWhiteSpace(title) ? "Telos Android" : title, text);
                        }
                        if (_seenNotifs.Count > 200) _seenNotifs.Clear();
                    }

                    // Per-App Auto-Profile Engine (uses pure loopback ADB TCP client to avoid fork storms)
                    if (cfg.EnableAppAutoProfiles && !IsPaused)
                    {
                        var fgPkg = await AdbTcpClient.GetForegroundPackageAsync(cfg.AdbPort, ct);
                        if (!string.IsNullOrEmpty(fgPkg) && !string.Equals(fgPkg, _lastForegroundPkg, StringComparison.OrdinalIgnoreCase))
                        {
                            _lastForegroundPkg = fgPkg;
                            var profile = AutoProfileStore.Load(cfg)
                                .FirstOrDefault(p => string.Equals(p.PackageName, fgPkg, StringComparison.OrdinalIgnoreCase));
                            if (profile != null)
                            {
                                AppAutoProfileTriggered?.Invoke(profile);
                                Log?.Invoke($"Auto-Profile triggered for {fgPkg}.");
                            }
                        }
                    }

                    // Laptop Battery & Thermal Auto-Pilot
                    if (cfg.LaptopAutoPilot)
                    {
                        var power = LaptopAutoPilot.Probe();
                        if (power.OnBattery != _lastBatterySaverActive)
                        {
                            _lastBatterySaverActive = power.OnBattery;
                            var anim = power.OnBattery ? "0.0" : (cfg.PerformanceProfile == "gaming" ? "0.5" : "1.0");
                            await AdbTcpClient.SendShellAsync(cfg.AdbPort, $"settings put global animator_duration_scale {anim}", ct: ct);
                            Log?.Invoke($"Battery Auto-Pilot ({power.Detail}): {(power.OnBattery ? "Eco efficiency engaged" : "AC full performance restored")}.");
                        }
                    }
                }
                catch { }
                // Adaptive polling backoff when hidden in tray or paused
                var delayMs = (IsPaused || _windowHiddenOrIdle) ? 20_000 : 5_000;
                try { await Task.Delay(delayMs, ct); } catch { break; }
            }
        }, ct);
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
            var isGaming = string.Equals(cfg.PerformanceProfile, "gaming", StringComparison.OrdinalIgnoreCase);
            var psi = new ProcessStartInfo
            {
                FileName = scrcpy,
                CreateNoWindow = false,
                UseShellExecute = false
            };
            psi.ArgumentList.Add("-s");
            psi.ArgumentList.Add($"127.0.0.1:{cfg.AdbPort}");
            psi.ArgumentList.Add("--window-title");
            psi.ArgumentList.Add($"Telos Android ({PlatformInfo.GuestArch})");
            psi.ArgumentList.Add("--stay-awake");
            psi.ArgumentList.Add("--push-target");
            psi.ArgumentList.Add("/sdcard/Download/TelosShared");
            if (isGaming)
            {
                psi.ArgumentList.Add("--video-codec=h264");
                psi.ArgumentList.Add("--max-fps=60");
                psi.ArgumentList.Add("--video-bit-rate=16M");
            }
            var dir = Path.GetDirectoryName(scrcpy);
            if (!string.IsNullOrEmpty(dir)) psi.WorkingDirectory = dir;
            _scrcpy = Process.Start(psi);
        }
        catch (Exception ex)
        {
            Log?.Invoke($"Could not open scrcpy window: {ex.Message}");
        }
    }

    // --- Live USB Hot-Plug / Unplug (Camera & Peripherals) ---
    public async Task<string> AttachUsbDeviceAsync(string rawId)
    {
        if (!IsRunning) return "VM not running (saved for next boot).";
        if (!UsbPassthroughManager.TryParseId(rawId, out var vid, out var pid))
            return "Invalid USB VID:PID.";
        var devId = UsbPassthroughManager.BuildQemuDeviceId(vid, pid);
        var resp = await Monitor.SendCommandAsync($"device_add usb-host,id={devId},bus=telosxhci.0,vendorid=0x{vid},productid=0x{pid}", 6000);
        Log?.Invoke($"USB hot-plug attach {vid}:{pid} -> {(resp.Contains("ERROR") ? resp.Trim() : "OK")}");
        return resp;
    }

    public async Task<string> DetachUsbDeviceAsync(string rawId)
    {
        if (!IsRunning) return "VM not running.";
        if (!UsbPassthroughManager.TryParseId(rawId, out var vid, out var pid))
            return "Invalid USB VID:PID.";
        var devId = UsbPassthroughManager.BuildQemuDeviceId(vid, pid);
        var resp = await Monitor.SendCommandAsync($"device_del {devId}", 6000);
        Log?.Invoke($"USB hot-plug detach {vid}:{pid} -> {(resp.Contains("ERROR") ? resp.Trim() : "OK")}");
        return resp;
    }

    // --- Telos Camera / Guest Camera Readiness Probe ---
    public async Task<string> ProbeGuestCamerasAsync(VmConfig cfg)
    {
        if (!AdbReady) return "Start the VM and wait for ADB before probing guest cameras.";
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var devNodes = (await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "ls", "/dev/video*" })).Trim();
        var camDump = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "dumpsys", "media.camera" });

        int camCount = 0;
        foreach (var line in camDump.Split(new[] { '\r', '\n' }))
        {
            var t = line.Trim();
            if (t.StartsWith("Number of camera devices:", StringComparison.OrdinalIgnoreCase))
            {
                var tail = t.Split(':').LastOrDefault()?.Trim();
                if (int.TryParse(tail, out var parsed)) camCount = parsed;
            }
        }
        var hasVideoDev = !string.IsNullOrEmpty(devNodes) && !devNodes.Contains("No such file", StringComparison.OrdinalIgnoreCase);
        if (camCount > 0)
            return $"OK — Android sees {camCount} camera(s) ({(hasVideoDev ? devNodes.Replace("\n", ", ") : "HAL ready")}). Telos Camera can use it directly.";
        if (hasVideoDev)
            return $"Video device detected ({devNodes.Replace("\n", ", ")}), but camera HAL reports 0 devices. Reboot VM or verify UVC driver in Bliss OS.";
        return "No camera visible inside Android yet. Select a USB webcam above, attach it, then re-check.";
    }

    // --- Waydroid-style Guest App Enumeration & Windowed/Freeform Launch ---
    public async Task<List<GuestAndroidApp>> ListInstalledGuestAppsAsync(VmConfig cfg)
    {
        var result = new List<GuestAndroidApp>();
        if (!AdbReady) return result;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var output = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "pm", "list", "packages", "-3" });
        var installedShortcuts = new HashSet<string>(HostAppIntegration.ListInstalledShortcutPackages(), StringComparer.OrdinalIgnoreCase);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        void AddPkg(string pkg)
        {
            if (!HostAppIntegration.IsValidPackageName(pkg) || !seen.Add(pkg)) return;
            var friendly = HostAppIntegration.FriendlyNameFromPackage(pkg);
            var resolvedIcon = HostAppIntegration.ResolveBestIcon(cfg, pkg);
            result.Add(new GuestAndroidApp
            {
                PackageName = pkg,
                DisplayName = friendly,
                ShortcutInstalled = installedShortcuts.Contains(pkg) || installedShortcuts.Contains(friendly),
                IconPath = resolvedIcon.Path,
                IconSource = resolvedIcon.Source
            });
        }

        // Always expose Telos Launcher first if present on guest
        var telosCheck = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "pm", "path", "com.dimitris.telos" });
        if (telosCheck.Contains("package:", StringComparison.OrdinalIgnoreCase))
            AddPkg("com.dimitris.telos");

        foreach (var raw in output.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            var line = raw.Trim();
            if (!line.StartsWith("package:", StringComparison.OrdinalIgnoreCase)) continue;
            AddPkg(line["package:".Length..].Trim());
        }

        return result.OrderBy(a => a.PackageName.Equals("com.dimitris.telos", StringComparison.OrdinalIgnoreCase) ? 0 : 1)
                     .ThenBy(a => a.DisplayName, StringComparer.OrdinalIgnoreCase)
                     .ToList();
    }

    /// <summary>
    /// Pulls Telos Launcher generated/icon-pack PNGs from the guest if exported, and extracts real
    /// default raster app icons from each app's base.apk (temp APK deleted immediately).
    /// </summary>
    public async Task SyncGuestAppIconsAsync(VmConfig cfg, IList<GuestAndroidApp> apps, bool forceRefresh = false)
    {
        if (!AdbReady || apps.Count == 0) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var telosDir = HostAppIntegration.GetTelosExportedIconDir(cfg);
        var defaultDir = HostAppIntegration.GetDefaultAppIconDir(cfg);
        var tmpDir = Path.Combine(Path.GetTempPath(), "telos-vm-apk-icons");
        Directory.CreateDirectory(tmpDir);

        int telosCount = 0;
        int defaultCount = 0;
        foreach (var app in apps)
        {
            if (!HostAppIntegration.IsValidPackageName(app.PackageName)) continue;

            // 1. Check Telos Launcher generated / active icon-pack export inside guest
            var localTelosPng = Path.Combine(telosDir, $"{app.PackageName}.png");
            if (forceRefresh || !File.Exists(localTelosPng))
            {
                var remoteCandidates = new[]
                {
                    $"/sdcard/Download/TelosShared/Icons/{app.PackageName}.png",
                    $"/sdcard/Android/data/com.dimitris.telos/files/icons/{app.PackageName}.png"
                };
                foreach (var remote in remoteCandidates)
                {
                    var check = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "ls", remote });
                    if (string.IsNullOrWhiteSpace(check) || check.Contains("No such file", StringComparison.OrdinalIgnoreCase)) continue;
                    await RunAdbArgsAsync(adb, new[] { "-s", serial, "pull", remote, localTelosPng });
                    if (File.Exists(localTelosPng) && new FileInfo(localTelosPng).Length > 0)
                    {
                        telosCount++;
                        break;
                    }
                }
            }

            // 2. Fallback: extract real default app icon from base.apk
            var localDefaultPng = Path.Combine(defaultDir, $"{app.PackageName}.png");
            if (forceRefresh || !File.Exists(localDefaultPng))
            {
                var pmOut = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "pm", "path", app.PackageName });
                var remoteApk = pmOut
                    .Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
                    .Select(l => l.Trim())
                    .Where(l => l.StartsWith("package:", StringComparison.OrdinalIgnoreCase))
                    .Select(l => l["package:".Length..].Trim())
                    .FirstOrDefault(p => p.EndsWith(".apk", StringComparison.OrdinalIgnoreCase) &&
                        (p.StartsWith("/data/app/", StringComparison.Ordinal) ||
                         p.StartsWith("/system/", StringComparison.Ordinal) ||
                         p.StartsWith("/product/", StringComparison.Ordinal) ||
                         p.StartsWith("/apex/", StringComparison.Ordinal)));

                if (!string.IsNullOrEmpty(remoteApk))
                {
                    // Fast path: try streaming single highest-res launcher PNG directly via ADB TCP unzip -p
                    var fastExtracted = false;
                    try
                    {
                        var iconEntry = await AdbTcpClient.SendShellAsync(
                            cfg.AdbPort,
                            $"unzip -l \"{remoteApk}\" 'res/mipmap*ic_launcher*.png' 2>/dev/null | awk '/\\.png$/ {{print $4}}' | tail -n 1",
                            timeoutMs: 2500);
                        var trimmedEntry = iconEntry?.Trim();
                        if (!string.IsNullOrEmpty(trimmedEntry) && trimmedEntry.EndsWith(".png", StringComparison.OrdinalIgnoreCase) && !trimmedEntry.Contains('\''))
                        {
                            var pngBytes = await AdbTcpClient.SendShellBinaryAsync(
                                cfg.AdbPort,
                                $"unzip -p \"{remoteApk}\" '{trimmedEntry}'",
                                timeoutMs: 4000,
                                maxBytes: 512 * 1024);
                            if (pngBytes is { Length: > 24 } && pngBytes[0] == 0x89 && pngBytes[1] == 0x50)
                            {
                                await File.WriteAllBytesAsync(localDefaultPng, pngBytes);
                                defaultCount++;
                                fastExtracted = true;
                            }
                        }
                    }
                    catch { }

                    if (!fastExtracted)
                    {
                        var tmpApk = Path.Combine(tmpDir, $"{app.PackageName}.apk");
                        try
                        {
                            await RunAdbArgsAsync(adb, new[] { "-s", serial, "pull", remoteApk, tmpApk });
                            if (HostAppIntegration.ExtractBestIconFromApk(tmpApk, localDefaultPng))
                                defaultCount++;
                        }
                        finally
                        {
                            try { if (File.Exists(tmpApk)) File.Delete(tmpApk); } catch { }
                        }
                    }
                }
            }

            var resolved = HostAppIntegration.ResolveBestIcon(cfg, app.PackageName);
            app.IconPath = resolved.Path;
            app.IconSource = resolved.Source;
        }
        Log?.Invoke($"Synced app icons: {telosCount} from Telos/Pack export, {defaultCount} extracted from APKs.");
    }

    public async Task ApplyGuestGamingTweaksAsync(VmConfig cfg)
    {
        if (!AdbReady) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var isGaming = string.Equals(cfg.PerformanceProfile, "gaming", StringComparison.OrdinalIgnoreCase);
        var animScale = isGaming ? "0.5" : "1.0";

        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "window_animation_scale", animScale });
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "transition_animation_scale", animScale });
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "animator_duration_scale", animScale });
        // Always enable freeform windowing so apps can run windowed instead of forced fullscreen
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "enable_freeform_support", "1" });
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "force_resizable_activities", "1" });
        Log?.Invoke($"Applied guest performance tweaks (profile={cfg.PerformanceProfile}, anim={animScale}x, freeform=ON).");
    }

    public async Task LaunchGuestAppAsync(VmConfig cfg, string packageName, bool windowed)
    {
        if (!HostAppIntegration.IsValidPackageName(packageName))
        {
            Log?.Invoke($"Invalid package name: {packageName}");
            return;
        }
        if (!AdbReady)
        {
            Log?.Invoke("VM ADB is not ready yet — wait for Android to finish booting.");
            return;
        }

        var isGaming = string.Equals(cfg.PerformanceProfile, "gaming", StringComparison.OrdinalIgnoreCase);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";

        // Preferred Waydroid-style isolated desktop window via scrcpy virtual display (--new-display + --start-app)
        if (windowed)
        {
            var scrcpy = PlatformInfo.ResolveTool(PlatformInfo.ScrcpyName);
            if (!string.IsNullOrEmpty(scrcpy) && (File.Exists(scrcpy) || !Path.IsPathRooted(scrcpy)))
            {
                try
                {
                    var psi = new ProcessStartInfo
                    {
                        FileName = scrcpy,
                        CreateNoWindow = false,
                        UseShellExecute = false
                    };
                    psi.ArgumentList.Add("-s");
                    psi.ArgumentList.Add(serial);
                    psi.ArgumentList.Add("--new-display=1280x800");
                    psi.ArgumentList.Add($"--start-app={packageName}");
                    psi.ArgumentList.Add("--window-title");
                    psi.ArgumentList.Add($"{HostAppIntegration.FriendlyNameFromPackage(packageName)} (Telos)");
                    psi.ArgumentList.Add("--stay-awake");
                    if (isGaming)
                    {
                        psi.ArgumentList.Add("--video-codec=h264");
                        psi.ArgumentList.Add("--max-fps=60");
                        psi.ArgumentList.Add("--video-bit-rate=16M");
                    }
                    var dir = Path.GetDirectoryName(scrcpy);
                    if (!string.IsNullOrEmpty(dir)) psi.WorkingDirectory = dir;
                    var proc = Process.Start(psi);
                    if (proc != null)
                    {
                        lock (_appWindows) { _appWindows.RemoveAll(p => p.HasExited); _appWindows.Add(proc); }
                        Log?.Invoke($"Launched {packageName} in its own windowed desktop display (scrcpy).");
                        return;
                    }
                }
                catch (Exception ex)
                {
                    Log?.Invoke($"scrcpy --new-display unavailable ({ex.Message}); falling back to Android freeform window.");
                }
            }
        }

        // Fallback: Android freeform window (--windowingMode 5) or standard launch
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "enable_freeform_support", "1" });
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "force_resizable_activities", "1" });

        var resolved = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "cmd", "package", "resolve-activity", "--brief", packageName });
        var component = resolved
            .Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries)
            .Select(l => l.Trim())
            .LastOrDefault(l => l.Contains('/'));

        if (!string.IsNullOrEmpty(component))
        {
            if (windowed)
                await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "am", "start", "--windowingMode", "5", "-n", component });
            else
                await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "am", "start", "-n", component });
            Log?.Invoke($"Launched {packageName} ({(windowed ? "freeform window" : "normal")}).");
        }
        else
        {
            await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "monkey", "-p", packageName, "-c", "android.intent.category.LAUNCHER", "1" });
            Log?.Invoke($"Launched {packageName}.");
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
            if (cfg.AutoGuestTrimOnStop && AdbReady && !cfg.IncognitoMode)
            {
                try { Log?.Invoke(await QemuPerfTuningHelper.RunGuestTrimAsync(cfg.AdbPort)); } catch { }
            }
            if (cfg.WarmBootEnabled && !cfg.IncognitoMode && AdbReady)
            {
                try
                {
                    await Monitor.SaveSnapshotAsync("telos-warm");
                    Log?.Invoke("Warm-Boot state ('telos-warm') saved for instant resume next launch.");
                }
                catch { }
            }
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
        if (!string.IsNullOrEmpty(_incognitoOverlayPath))
        {
            IncognitoSession.CleanupOverlay(_incognitoOverlayPath);
            _incognitoOverlayPath = null;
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
                    if (!_windowHiddenOrIdle && !IsPaused)
                    {
                        var listing = await AdbTcpClient.SendShellAsync(cfg.AdbPort, "ls -1 /sdcard/Download/ToWindows", timeoutMs: 2500, ct: ct)
                            ?? await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell ls -1 /sdcard/Download/ToWindows");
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
                }
                catch { }
                try { await Task.Delay((_windowHiddenOrIdle || IsPaused) ? 15_000 : 3_000, ct); } catch { break; }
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
        try { _notifCts?.Cancel(); } catch { }
        try { _macroCts?.Cancel(); } catch { }
        try { if (_recorder != null && !_recorder.HasExited) _recorder.Kill(true); } catch { }
        _recorder = null;
        StopSharedBridge();
    }

    private async Task EnsureAndSideloadTelosApkAsync(string adb, VmConfig cfg, CancellationToken ct)
    {
        await _telosUpdateGate.WaitAsync(ct);
        try
        {
            string root = ConfigStore.ResolveDataRoot(cfg), abi = PreferredGuestAbi;
            var run = GuestTelosInstaller.ForPort(adb, cfg.AdbPort);
            var guest = await GuestTelosInstaller.ProbeAsync(run, abi, ct);
            string confirmed = guest.Installed?.Version ?? "0.0.0";
            if (!cfg.CurrentTelosVersionConfirmed || cfg.CurrentTelosVersion != confirmed)
            {
                cfg.CurrentTelosVersion = confirmed;
                cfg.CurrentTelosVersionConfirmed = true;
                ConfigStore.Save(cfg);
            }

            var pending = await TelosGuestApkCache.ResolvePendingAsync(root, abi, cfg.PendingTelosVersion,
                cfg.PendingTelosSha256, ct);
            TelosGuestApkCache.CachedApk? apk = pending;
            if (!cfg.AutoUpdateTelos)
            {
                if (pending == null)
                {
                    Log?.Invoke(cfg.PendingTelosVersion == null
                        ? "Automatic Telos download/install disabled. Existing guest left untouched."
                        : "Queued Telos APK was unavailable or failed verification. Use manual update to try again.");
                    return;
                }
                Log?.Invoke($"Installing previously requested, verified cached Telos v{pending.Identity.Version}.");
            }
            else
            {
                try
                {
                    using var http = TelosReleaseClient.CreateHttpClient(TimeSpan.FromMinutes(15));
                    var client = new TelosReleaseClient(http);
                    var selection = await client.FindAsync(abi, hostRid: null, ct);
                    var asset = selection.AndroidApk;
                    if (asset == null) throw new InvalidDataException("No published stable release contains this guest's APK.");
                    if (selection.NewestAndroid != null && selection.NewestAndroid > asset.Version)
                        Log?.Invoke($"Newest Android release v{selection.NewestAndroid} lacks a compatible {abi} APK; newest compatible is v{asset.Version}.");
                    if (pending != null && TelosReleaseVersion.TryParseVersion(pending.Identity.Version, out var requested) &&
                        requested > asset.Version)
                    {
                        Log?.Invoke($"Keeping explicitly requested verified Telos v{requested} rather than fetching older compatible v{asset.Version}.");
                        apk = pending;
                    }
                    else if (guest.Installed != null &&
                        TelosReleaseVersion.TryParseVersion(guest.Installed.Version, out var installed) && installed >= asset.Version)
                    {
                        Log?.Invoke($"Guest already has Telos v{guest.Installed.Version}; latest compatible v{asset.Version}. No APK downloaded or reinstalled.");
                        ClearSatisfiedPending(cfg, guest.Installed.Version);
                        ConfigStore.Save(cfg);
                        return;
                    }
                    else
                    {
                        Log?.Invoke($"Checking/downloading published Telos v{asset.Version} ({abi})...");
                        apk = await TelosGuestApkCache.GetVerifiedAsync(root, abi, asset, client,
                            new Progress<(double, string)>(p => { if (p.Item1 % 20 < 1 || p.Item1 >= 95) Log?.Invoke(p.Item2); }), ct);
                    }
                }
                catch (Exception ex) when (ex is not OperationCanceledException || !ct.IsCancellationRequested)
                {
                    ct.ThrowIfCancellationRequested();
                    Log?.Invoke($"Could not obtain current compatible Telos release ({SafeUpdateError(ex)}).");
                    apk = await TelosGuestApkCache.LastVerifiedAsync(root, abi, message => Log?.Invoke(message), ct) ?? apk;
                    if (apk != null)
                        Log?.Invoke($"Falling back to last verified compatible cached Telos v{apk.Identity.Version}; downgrades remain forbidden.");
                }
            }

            if (apk == null)
            {
                Log?.Invoke("No verified compatible Telos APK available. Guest continues unchanged; retry manual update when online.");
                return;
            }
            var result = await GuestTelosInstaller.InstallAsync(run, abi, apk, message => Log?.Invoke(message), ct);
            RecordConfirmedTelos(cfg, result, root, abi, apk.Path);
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch (Exception ex)
        {
            // A failed Telos download or install must not stop Android or its
            // bridge. Keep the existing package and permit a manual retry.
            Log?.Invoke($"Telos update not confirmed: {SafeUpdateError(ex)}");
        }
        finally { _telosUpdateGate.Release(); }
    }

    /// <summary>User clicked the update control (explicit consent), possibly while the VM is stopped.</summary>
    public async Task<string> InstallTelosUpdateAsync(VmConfig cfg, TelosUpdateInfo info,
        IProgress<(double Percent, string Status)> progress, CancellationToken ct = default)
    {
        var asset = info.AndroidApk ?? throw new InvalidOperationException("No compatible official Android APK is selected.");
        await _telosUpdateGate.WaitAsync(ct);
        try
        {
            string abi = PreferredGuestAbi, root = ConfigStore.ResolveDataRoot(cfg);
            if (IsRunning && AdbReady)
            {
                var readyGuest = await GuestTelosInstaller.ProbeAsync(
                    GuestTelosInstaller.ForPort(PlatformInfo.ResolveTool(PlatformInfo.AdbName), cfg.AdbPort), abi, ct);
                if (readyGuest.Installed != null &&
                    TelosReleaseVersion.TryParseVersion(readyGuest.Installed.Version, out var installed) && installed >= asset.Version)
                {
                    cfg.CurrentTelosVersion = readyGuest.Installed.Version;
                    cfg.CurrentTelosVersionConfirmed = true;
                    ClearSatisfiedPending(cfg, cfg.CurrentTelosVersion);
                    ConfigStore.Save(cfg);
                    return $"Guest already has Telos v{cfg.CurrentTelosVersion}; not downloading or replacing it with v{asset.Version}.";
                }
            }
            using var http = TelosReleaseClient.CreateHttpClient(TimeSpan.FromMinutes(15));
            var apk = await TelosGuestApkCache.GetVerifiedAsync(root, abi, asset,
                new TelosReleaseClient(http), progress, ct);
            if (!IsRunning || !AdbReady)
            {
                cfg.PendingTelosVersion = apk.Identity.Version;
                cfg.PendingTelosSha256 = apk.Identity.Sha256;
                ConfigStore.Save(cfg);
                return $"Verified Telos v{apk.Identity.Version} downloaded. It is queued for installation when Android is ready; not installed yet.";
            }
            var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
            await SavePreUpdateSafetySnapshotAsync(cfg);
            var result = await GuestTelosInstaller.InstallAsync(GuestTelosInstaller.ForPort(adb, cfg.AdbPort),
                abi, apk, message => Log?.Invoke(message), ct);
            RecordConfirmedTelos(cfg, result, root, abi, apk.Path);
            return result.Status;
        }
        finally { _telosUpdateGate.Release(); }
    }

    private static void ClearSatisfiedPending(VmConfig cfg, string version)
    {
        if (TelosReleaseVersion.TryParseVersion(cfg.PendingTelosVersion, out var pending) &&
            TelosReleaseVersion.TryParseVersion(version, out var installed) && installed >= pending)
        {
            cfg.PendingTelosVersion = null;
            cfg.PendingTelosSha256 = null;
        }
    }

    private static void RecordConfirmedTelos(VmConfig cfg, GuestTelosInstaller.InstallResult result,
        string dataRoot, string abi, string activePath)
    {
        cfg.CurrentTelosVersion = result.Version; // actual guest package, never merely downloaded
        cfg.CurrentTelosVersionConfirmed = true;
        ClearSatisfiedPending(cfg, result.Version);
        ConfigStore.Save(cfg);
        if (result.InstalledNow)
        {
            try { TelosGuestApkCache.PruneAfterInstall(dataRoot, abi, activePath); }
            catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
    }

    internal static string SafeUpdateError(Exception ex) => ex switch
    {
        HttpRequestException http when http.StatusCode != null => $"GitHub HTTP {(int)http.StatusCode.Value}",
        HttpRequestException => "network request failed",
        TaskCanceledException or TimeoutException => "operation timed out",
        InvalidDataException => ex.Message,
        InvalidOperationException => ex.Message,
        _ => ex.GetType().Name,
    };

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

    private static async Task<string> RunAdbArgsAsync(string adb, IReadOnlyList<string> args)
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
        lock (_appWindows)
        {
            foreach (var w in _appWindows)
            {
                try { if (!w.HasExited) w.Kill(true); } catch { }
            }
            _appWindows.Clear();
        }
        try { if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(true); } catch { }
        try { if (_qemu != null && !_qemu.HasExited) _qemu.Kill(true); } catch { }
        if (!string.IsNullOrEmpty(_incognitoOverlayPath))
        {
            IncognitoSession.CleanupOverlay(_incognitoOverlayPath);
            _incognitoOverlayPath = null;
        }
    }
}
