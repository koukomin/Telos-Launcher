using System.Diagnostics;
using System.IO;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;

using NetText = Telos.AndroidVm.GuestNetworkText;
using NetId = Telos.AndroidVm.GuestNetworkTextId;

using GpuText = Telos.AndroidVm.VmGraphicsText;
using GpuId = Telos.AndroidVm.VmGraphicsTextId;

namespace Telos.AndroidVm;

public sealed class VmController : IDisposable
{
    private Process? _qemu;
    private Process? _scrcpy;
    private CancellationTokenSource? _bridgeCts;
    private CancellationTokenSource? _bootCts;
    private CancellationTokenSource? _startCts;
    private Task? _bootTask;
    private readonly SemaphoreSlim _lifecycleGate = new(1, 1);
    private IDisposable? _vaultLease;
    private VmImagePolicy.VerifiedImage? _systemImageLease;
    private VmRuntimeReservation? _runtimeReservation;
    private Process? _forceStopEligibleProcess;
    private volatile bool _transitioning;
    private volatile bool _disposed;
    private int _runningAdbPort;
    private int _runningVncPort;
    private string? _runningVncPassword;
    private string? _runningInstanceName;
    private string? _runningDataRoot;
    private GuestNetworkMode _activeGuestNetworkMode = GuestNetworkMode.Offline;
    private Task? _stdoutDrain;
    private Task<string>? _stderrDrain;
    private readonly SemaphoreSlim _telosUpdateGate = new(1, 1);
    private bool _isLandscape = true;

    public EmbeddedVncClient Vnc { get; } = new();
    public QemuMonitorClient Monitor { get; } = new();

    public bool IsRunning => IsAlive(_qemu);
    public bool IsTransitioning => _transitioning;
    public bool IsPaused { get; private set; }
    public bool AdbReady { get; private set; }
    internal GuestNetworkMode? ActiveGuestNetworkMode => IsRunning ? _activeGuestNetworkMode : null;

    // Only the locally owned live Process.Start result is eligible for
    // "running" in Fleet. No arbitrary TCP probes or mutable config identity.
    internal string? OwnedFleetInstance(string dataRoot)
    {
        var process = _qemu;
        string? root = _runningDataRoot, name = _runningInstanceName;
        if (process == null || root == null || name == null || _runtimeReservation == null ||
            !root.Equals(Path.GetFullPath(dataRoot), OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal) ||
            !ReferenceEquals(process, _qemu) || !IsAlive(process))
            return null;
        return name;
    }

    internal LanGuestLease? CaptureLanGuest()
    {
        var process = _qemu;
        var port = _runningAdbPort;
        var ending = _bootCts?.Token ?? CancellationToken.None;
        bool Current() => process != null && ReferenceEquals(process, _qemu) &&
            port == _runningAdbPort && IsRunning && AdbReady && !IsTransitioning;
        return port > 0 && Current() ? new LanGuestLease(port, ending, Current) : null;
    }

    public string ActiveAccel { get; private set; } = "auto";

    private readonly List<Process> _appWindows = new();
    private Process? _recorder;
    private string? _lastRecordingPath;
    private CancellationTokenSource? _notificationReadCts;
    private CancellationTokenSource? _notifCts;
    private CancellationTokenSource? _macroCts;
    private string? _incognitoOverlayPath;
    private string? _lastForegroundPkg;
    private bool _lastBatterySaverActive;
    private volatile bool _windowHiddenOrIdle;

    public bool IsRecording => _recorder != null && !_recorder.HasExited;
    public string ConfiguredGpuMode { get; private set; } = "virtio-2d";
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
        if (!string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath))
            return cfg.CustomAndroidImagePath;

        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var primary = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", $"android-system-{PlatformInfo.GuestArch}{ext}");
        if (File.Exists(primary)) return primary;

        var legacyIso = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", "blissos-x86_64.iso");
        return !PlatformInfo.IsArm64 && File.Exists(legacyIso) ? legacyIso : primary;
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
        await _lifecycleGate.WaitAsync();
        try
        {
            if (_disposed) throw new ObjectDisposedException(nameof(VmController));
            _transitioning = true;
            if (IsRunning)
            {
                if (!Vnc.IsConnected && _runningVncPassword is string password)
                {
                    await Monitor.VerifyVncListenerAsync(_runningVncPort, CancellationToken.None);
                    await Vnc.ConnectAsync("127.0.0.1", _runningVncPort, password,
                        (client, token) => Monitor.VerifyVncListenerAsync(_runningVncPort, token, client), TimeSpan.FromSeconds(8));
                    if (!IsRunning) Vnc.Disconnect();
                }
                return;
            }
            if (_qemu is { } previous) await CleanupExitedAsync(previous);
            using var start = new CancellationTokenSource();
            _startCts = start;
            try { await StartCoreAsync(cfg, passphrase, dlProgress, start.Token); }
            catch
            {
                if (_qemu is { } failed)
                {
                    await TerminateOwnedAsync(failed);
                    if (!IsAlive(failed)) await CleanupExitedAsync(failed);
                }
                else ReleaseVaultAndOverlay();
                throw;
            }
            finally { _startCts = null; }
        }
        finally
        {
            _transitioning = false;
            _lifecycleGate.Release();
        }
    }

    private async Task StartCoreAsync(VmConfig cfg, string passphrase,
        IProgress<(double Percent, string Status)>? dlProgress, CancellationToken ct)
    {
        // Snapshot the policy before any async startup work; UI edits are for the next process.
        var guestNetworkMode = GuestNetworkPolicy.Resolve(cfg.NetworkThrottleProfile, cfg.VpnKillSwitchEnabled);
        VmHostSafety.ValidateLoopbackPorts(cfg.AdbPort, cfg.VncPort, cfg.MonitorPort, checkAvailability: true, checkAdbAvailability: GuestNetworkPolicy.AllowsAdb(guestNetworkMode));
        ct.ThrowIfCancellationRequested();
        var qemu = PlatformInfo.ResolveTool(PlatformInfo.QemuBinaryName);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);

        string sessionDataRoot = Path.GetFullPath(ConfigStore.ResolveDataRoot(cfg));
        string sessionInstance = cfg.ActiveInstanceName;
        bool clone = !string.Equals(sessionInstance, "default", StringComparison.OrdinalIgnoreCase);
        var disk = StorageEngine.GetActiveDiskPath(cfg);
        if (!File.Exists(disk))
        {
            if (clone) throw new FileNotFoundException("The selected VM instance disk is missing; the primary vault was not opened.", disk);
            await StorageEngine.CreateVaultAsync(cfg, passphrase, new Progress<string>(m => Log?.Invoke(m)));
        }
        ct.ThrowIfCancellationRequested();
        _vaultLease = VmHostSafety.AcquireVaultLease(sessionDataRoot, clone ? disk : null);
        var diskStats = StorageEngine.GetStats(cfg);
        if (!diskStats.MetadataVerified)
            throw new InvalidDataException("The selected qcow2 vault metadata could not be verified.");
        if ((!clone && cfg.VaultEncrypted != diskStats.Encrypted) || (clone && diskStats.Encrypted))
            throw new InvalidDataException("Vault encryption does not match the saved configuration. Do not replace the disk; review the vault settings.");
        if (diskStats.HasExternalDataFile ||
            (clone ? !VmHostSafety.BackingMatches(diskStats.BackingFile, disk, StorageEngine.GetDiskPath(cfg)) :
                diskStats.HasExternalBacking))
            throw new InvalidDataException("The selected disk has an unexpected external backing or data file. No guest was started.");
        VmHostSafety.RequireEncryptionPassword(diskStats.Encrypted, passphrase);

        var needIso = !cfg.BootFromInstalledDiskOnly;
        var sysImage = needIso ? GetSystemImagePath(cfg) : string.Empty;
        var customSelection = cfg.CustomAndroidImagePath;
        var customDigest = cfg.CustomAndroidImageSha256;
        var customExpected = cfg.CustomAndroidExpectedSha256;
        bool customConsent = cfg.CustomAndroidImageConsent;
        string imageChannel = cfg.AndroidChannel, imageVariant = cfg.AndroidVariant;
        bool SelectionUnchanged() =>
            cfg.BootFromInstalledDiskOnly == !needIso &&
            cfg.CustomAndroidImagePath == customSelection &&
            cfg.CustomAndroidImageSha256 == customDigest &&
            cfg.CustomAndroidExpectedSha256 == customExpected &&
            cfg.CustomAndroidImageConsent == customConsent &&
            cfg.AndroidChannel == imageChannel && cfg.AndroidVariant == imageVariant;
        if (needIso && !File.Exists(sysImage))
        {
            if (!string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath))
                throw VmImagePolicy.Error("image_error_file");
            var update = await UpdateEngine.CheckAndroidUpdateAsync(cfg);
            if (!SelectionUnchanged()) throw VmImagePolicy.Error("image_error_selection_changed");
            if (VmImagePolicy.IsArchiveChannel(update.GuestArch, update.Channel, update.Variant) &&
                VmImagePolicy.IsArchivePin(update.Id, update.ImageUrl, update.ExpectedSha256) &&
                update.Version == VmImagePolicy.ArchiveVersion)
            {
                Log?.Invoke(Localization.T("image_archive_downloading"));
                await UpdateEngine.DownloadFileWithProgressAsync(
                    update.ImageUrl,
                    sysImage,
                    update.ExpectedSha256,
                    dlProgress ?? new Progress<(double, string)>(p => Log?.Invoke(p.Item2)), ct: ct);
                if (!SelectionUnchanged()) throw VmImagePolicy.Error("image_error_selection_changed");
                cfg.CurrentAndroidId = update.Id;
                cfg.CurrentAndroidVersion = update.Version;
                cfg.CurrentAndroidSha256 = update.ExpectedSha256!;
                ConfigStore.Save(cfg);
            }
            else
            {
                throw VmImagePolicy.Error("image_error_archive");
            }
        }

        ct.ThrowIfCancellationRequested();
        VmHostSafety.ValidateLoopbackPorts(cfg.AdbPort, cfg.VncPort, cfg.MonitorPort, checkAvailability: true, checkAdbAvailability: GuestNetworkPolicy.AllowsAdb(guestNetworkMode));
        var precheck = DiskCompactAndPrecheck.RunBootPrecheck(cfg, GuestNetworkPolicy.AllowsAdb(guestNetworkMode));
        if (!precheck.Ok)
            Log?.Invoke($"⚠ Boot pre-check warning: {precheck.Summary}");
        else
            Log?.Invoke(precheck.Summary);

        Vnc.EnableZlibCompression = cfg.EnableVncZlib;
        ActiveAccel = ProbeAccel(qemu);
        if (PlatformInfo.IsWindows && ActiveAccel.StartsWith("tcg", StringComparison.OrdinalIgnoreCase))
            Log?.Invoke("⚠ WHPX (Windows Hypervisor Platform) is not active on this PC — falling back to software emulation (tcg,thread=multi). Enable 'Windows Hypervisor Platform' in Windows Features and reboot for full speed.");
        var vncDisplay = Math.Clamp(cfg.VncPort - 5900, 0, 99);
        Log?.Invoke($"Starting {PlatformInfo.QemuBinaryName} ({PlatformInfo.HostRid}) · accel={ActiveAccel} · VNC=127.0.0.1:{cfg.VncPort} (zlib={cfg.EnableVncZlib})");

        string? secretFile = null;
        string? vncSecretFile = null;
        try
        {
            var sb = new StringBuilder();
            var isGaming = string.Equals(cfg.PerformanceProfile, "gaming", StringComparison.OrdinalIgnoreCase);
            var isLowRam = string.Equals(cfg.PerformanceProfile, "low-ram", StringComparison.OrdinalIgnoreCase);
            var hasHwAccel = !ActiveAccel.StartsWith("tcg", StringComparison.OrdinalIgnoreCase);

            var graphics = GpuAudioEngine.BuildGraphicsArgs(cfg);
            string vgaArgs = graphics.Args;
            ConfiguredGpuMode = graphics.DeviceMode;
            if (graphics.Deferred3d != null)
                Log?.Invoke(GpuText.T(GpuId.FallbackNotice, graphics.Deferred3d, graphics.DeviceMode));
            var audioArgs = GpuAudioEngine.BuildAudioArgs(cfg, qemu);

            if (PlatformInfo.IsArm64)
            {
                var cpuModel = hasHwAccel ? "host" : "cortex-a72";
                sb.Append($"-accel {ActiveAccel} -machine virt -cpu {cpuModel} ");
                sb.Append($"-smp cores={cfg.CpuCores},threads=1 -m {cfg.RamMb} ");
                var efi = PlatformInfo.FindEfiFirmwareForArm64();
                if (efi != null) sb.Append($"-bios \"{VmHostSafety.QemuQuotedPath(efi, commaDelimited: false)}\" ");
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
            if (!GuestNetworkPolicy.AllowsPhysicalUsb(guestNetworkMode) && usbList.Count > 0)
                Log?.Invoke(NetText.T(NetId.UsbRetained));
            foreach (var rawId in GuestNetworkPolicy.AllowsPhysicalUsb(guestNetworkMode) ? usbList : Enumerable.Empty<string>())
            {
                if (UsbPassthroughManager.TryParseId(rawId, out var vid, out var pid))
                {
                    var devId = UsbPassthroughManager.BuildQemuDeviceId(vid, pid);
                    sb.Append($"-device usb-host,id={devId},bus=telosxhci.0,vendorid=0x{vid},productid=0x{pid} ");
                }
            }

            // No TCP monitor: QMP is carried on this exact process's inherited
            // stdin/stdout pipes. Guest serial remains explicitly disabled.
            string vncPassword = VmHostSafety.NewVncPassword();
            vncSecretFile = VmHostSafety.CreateSecretFile(vncPassword);
            sb.Append($"-object secret,id=telosvnc,file=\"{VmHostSafety.QemuQuotedPath(vncSecretFile)}\" ");
            sb.Append($"-display none -vnc 127.0.0.1:{vncDisplay},password-secret=telosvnc ");
            sb.Append("-monitor none -qmp stdio ");

            // The chosen instance was validated and leased; never silently open the primary disk.
            var activeDisk = disk;

            // Optional disposable Incognito overlay (zero trace on VM exit)
            _incognitoOverlayPath = null;
            if (cfg.IncognitoMode)
            {
                if (diskStats.Encrypted || clone)
                    throw new InvalidOperationException("Incognito requires the unencrypted primary image; the normal vault was not opened.");
                var overlay = await IncognitoSession.CreateOverlayAsync(cfg);
                if (!string.IsNullOrEmpty(overlay))
                {
                    _incognitoOverlayPath = overlay;
                    ct.ThrowIfCancellationRequested();
                    activeDisk = overlay;
                    Log?.Invoke("Incognito disposable session ACTIVE — all writes vanish when VM stops.");
                }
                else
                {
                    throw new InvalidOperationException("Incognito overlay creation failed; the normal vault was not opened.");
                }
            }

            var diskCacheFlags = isGaming ? ",cache=writeback,aio=threads,l2-cache-size=16M" : ",l2-cache-size=8M";
            if (diskStats.Encrypted && activeDisk == disk)
            {
                if (string.IsNullOrEmpty(passphrase))
                    throw new InvalidOperationException("Enter your Vault password to unlock encrypted Android storage.");
                secretFile = StorageEngine.CreateSecretFile(passphrase);
                sb.Append($"--object secret,id=sec0,file=\"{VmHostSafety.QemuQuotedPath(secretFile)}\" ");
                sb.Append($"-drive driver=qcow2,file.filename=\"{VmHostSafety.QemuQuotedPath(activeDisk)}\",encrypt.format=luks,encrypt.key-secret=sec0,if=virtio,discard=unmap,detect-zeroes=unmap{diskCacheFlags} ");
            }
            else
            {
                var blkQueues = QemuPerfTuningHelper.BuildBlkQueueFlag(cfg);
                sb.Append($"-object iothread,id=io0 ");
                sb.Append($"-drive id=telosdisk,file=\"{VmHostSafety.QemuQuotedPath(activeDisk)}\",if=none,format=qcow2,discard=unmap,detect-zeroes=unmap{diskCacheFlags} ");
                sb.Append($"-device virtio-blk-pci,drive=telosdisk,iothread=io0{blkQueues} ");
            }

            if (needIso)
            {
                if (!SelectionUnchanged()) throw VmImagePolicy.Error("image_error_selection_changed");
                Log?.Invoke(Localization.T("image_verifying"));
                var verified = await VmImagePolicy.OpenVerifiedForBootAsync(cfg, sysImage, ct);
                _systemImageLease = verified;
                if (!SelectionUnchanged()) throw VmImagePolicy.Error("image_error_selection_changed");
                sb.Append(VmImagePolicy.BuildReadOnlyDriveArguments(verified));
                // A verified archive is a cached installer, not evidence that
                // the installed guest OS is this version.
                if (string.IsNullOrWhiteSpace(customSelection)) ConfigStore.Save(cfg);
            }
            else
            {
                sb.Append("-boot order=c ");
            }

            sb.Append(GuestNetworkPolicy.BuildQemuArgs(guestNetworkMode, cfg.AdbPort));
            sb.Append("-device virtio-serial-pci -serial null -no-reboot");

            var psi = new ProcessStartInfo
            {
                FileName = qemu,
                Arguments = sb.ToString(),
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardInput = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            var qemuDir = Path.GetDirectoryName(qemu);
            if (!string.IsNullOrEmpty(qemuDir)) psi.WorkingDirectory = qemuDir;

            ct.ThrowIfCancellationRequested();
            if (!SelectionUnchanged()) throw VmImagePolicy.Error("image_error_selection_changed");
            _systemImageLease?.ConfirmUnchanged();
            _bootWatch.Restart();
            // The on-disk crash guard exists BEFORE launching QEMU, so a
            // host crash during Process.Start cannot look like an unused vault.
            _runtimeReservation = VmRuntimeReservation.Create(sessionDataRoot, clone ? disk : null, activeDisk);
            var process = Process.Start(psi) ?? throw new InvalidOperationException($"Failed to start {PlatformInfo.QemuBinaryName}.");
            _activeGuestNetworkMode = guestNetworkMode;
            _qemu = process;
            _runtimeReservation.RecordProcess(process);
            _runningDataRoot = sessionDataRoot;
            _runningInstanceName = sessionInstance;
            _runningAdbPort = GuestNetworkPolicy.AllowsAdb(guestNetworkMode) ? cfg.AdbPort : 0;
            Log?.Invoke(NetText.T(NetId.NetworkLog, GuestNetworkPolicy.Describe(guestNetworkMode)));
            // Redirected pipes must be drained for the lifetime of the exact process, or
            // sufficiently verbose QEMU can block forever on its full stdout/stderr pipe.
            _runningVncPort = cfg.VncPort;
            _runningVncPassword = vncPassword;
            _stdoutDrain = Monitor.AttachPipes(process.StandardInput.BaseStream, process.StandardOutput.BaseStream);
            _stderrDrain = DrainTailAsync(process.StandardError);
            process.Exited += (_, _) => _ = HandleProcessExitAsync(process);
            process.EnableRaisingEvents = true;
            if (!IsAlive(process)) throw new InvalidOperationException("QEMU exited during startup.");
            await Monitor.InitializeAsync(ct);
            await Monitor.VerifyVncListenerAsync(_runningVncPort, ct);
            if (!ReferenceEquals(process, _qemu) || !IsAlive(process))
                throw new InvalidOperationException("QEMU exited before the private control session was verified.");

            IsPaused = false;
            AdbReady = false;
            StateChanged?.Invoke(true);
            PausedChanged?.Invoke(false);
            AdbStateChanged?.Invoke(false);

            // Immediately attach the built-in display so the user sees BIOS / Bliss OS menu / installer / Android live!
            await Vnc.ConnectAsync("127.0.0.1", _runningVncPort, vncPassword,
                (client, token) => Monitor.VerifyVncListenerAsync(_runningVncPort, token, client), TimeSpan.FromSeconds(18), ct);
            if (!IsAlive(process)) throw new InvalidOperationException("QEMU exited before the display connected.");
            Log?.Invoke(Vnc.IsConnected ? "Built-in VM display connected." : "Display unavailable; Android boot continues. Use reconnect to retry.");

            // Legacy RAM snapshots lack verified encryption/compatibility receipts.
            // No network mode permits automatic resume until that is proven.
            if (cfg.WarmBootEnabled) Log?.Invoke(Localization.T("ram_snapshot_unavailable"));

            // Give QEMU a moment to read the LUKS key file before wiping it on exit
            await Task.Delay(1200, ct);
            if (!IsRunning) throw new InvalidOperationException("QEMU exited before startup completed.");
        }
        finally
        {
            StorageEngine.WipeSecretFile(secretFile);
            VmHostSafety.WipeSecretFile(vncSecretFile);
        }

        // Offline has no virtual NIC or ADB listener. The built-in display and
        // process controls still work; do not probe unrelated host ports.
        ct.ThrowIfCancellationRequested();
        if (!GuestNetworkPolicy.AllowsAdb(guestNetworkMode))
        {
            _bootWatch.Stop();
            LastBootMs = 0;
            Log?.Invoke(NetText.T(NetId.OfflineBoot));
            return;
        }

        // Wait for Android ADB + auto-install Telos in background without blocking the live screen
        _bootCts?.Cancel();
        _bootCts?.Dispose();
        _bootCts = new CancellationTokenSource();
        var bootToken = _bootCts.Token;
        _bootTask = Task.Run(() => PostBootAdbSetupAsync(adb, cfg, bootToken), bootToken);
    }

    private async Task PostBootAdbSetupAsync(string adb, VmConfig cfg, CancellationToken ct)
    {
        try
        {
            await WaitForTcpAsync("127.0.0.1", cfg.AdbPort, TimeSpan.FromMinutes(15), ct);
            if (ct.IsCancellationRequested || !IsRunning) return;

            await RunAdbAsync(adb, "start-server", ct);
            await RunAdbAsync(adb, $"connect 127.0.0.1:{cfg.AdbPort}", ct);
            await WaitBootCompletedAsync(adb, cfg.AdbPort, ct);
            if (ct.IsCancellationRequested || !IsRunning) return;

            _bootWatch.Stop();
            LastBootMs = _bootWatch.ElapsedMilliseconds;
            AdbReady = true;
            AdbStateChanged?.Invoke(true);
            Log?.Invoke($"Android ADB connected in {LastBootMs / 1000.0:F1}s! Preparing Telos Launcher & TelosShared bridge...");

            await SavePreUpdateSafetySnapshotAsync(cfg);
            ct.ThrowIfCancellationRequested();
            await EnsureAndSideloadTelosApkAsync(adb, cfg, ct);
            ct.ThrowIfCancellationRequested();
            await EnsureAndSideloadAddonsAsync(adb, cfg, ct);
            ct.ThrowIfCancellationRequested();
            await ApplyGuestGamingTweaksAsync(cfg, ct);
            ct.ThrowIfCancellationRequested();

            if (cfg.PrivateDnsMode != "off")
                Log?.Invoke(await GuestPowerTools.ApplyPrivateDnsAsync(adb, cfg.AdbPort, cfg.PrivateDnsMode, cfg.CustomPrivateDnsHost));
            ct.ThrowIfCancellationRequested();
            if (cfg.DeviceSpoofProfile != "default")
                Log?.Invoke(await GuestPowerTools.ApplyDeviceSpoofHintAsync(adb, cfg.AdbPort, cfg.DeviceSpoofProfile));

            ct.ThrowIfCancellationRequested();
            StartSharedBridge(adb, cfg);
            // This loop also drives the independent auto-profile and battery controls.
            StartNotificationForwarder(adb, cfg);
            if (cfg.EnableHostAppShortcuts)
            {
                try
                {
                    var apps = await ListInstalledGuestAppsAsync(cfg, ct);
                    await SyncGuestAppIconsAsync(cfg, apps, ct: ct);
                    ct.ThrowIfCancellationRequested();
                    HostAppIntegration.InstallShortcuts(apps, cfg.WindowedAppMode, cfg);
                    Log?.Invoke($"Synced {apps.Count} OS app shortcuts with icons (priority={cfg.IconPriority}, windowed={cfg.WindowedAppMode}).");
                }
                catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
                catch (Exception ex) { Log?.Invoke($"App shortcut sync note: {ex.Message}"); }
            }
            ct.ThrowIfCancellationRequested();
            Log?.Invoke($"Telos Android VM ready (profile={cfg.PerformanceProfile}, accel={ActiveAccel}). " + GpuText.T(GpuId.ConfiguredDevice, ConfiguredGpuMode));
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
        if (IsRunning || IsTransitioning) throw new InvalidOperationException("Stop the VM before importing a base image.");
        if (!File.Exists(sourceQcow2)) throw new FileNotFoundException("Base image not found.", sourceQcow2);
        await StorageEngine.ImportUnencryptedVaultAsync(cfg, sourceQcow2);
        Log?.Invoke("Standalone Android base image imported. 'Boot Installed Disk Only' enabled automatically.");
    }

    // A cached download is not an installation receipt. Save a version only
    // when every APK from that known release has been accepted by this VM.
    public async Task InstallDownloadedAddonAsync(VmConfig cfg, AddonReleaseInfo info,
        IReadOnlyList<string> apks, CancellationToken ct = default)
    {
        var process = _qemu;
        var port = _runningAdbPort;
        if (process == null || !IsRunning || !AdbReady || cfg.AdbPort != port)
            throw new InvalidOperationException("The current VM is not ready to install addons.");
        if (apks.Count == 0 || apks.Count != info.ApkAssets.Count || string.IsNullOrWhiteSpace(info.LatestVersion))
            throw new InvalidDataException("The addon release is incomplete.");
        var selectedRoot = string.Equals(cfg.RootProvider, "kernelsu", StringComparison.OrdinalIgnoreCase) ? "kernelsu" : "magisk";
        if (info.AddonId != "microg" && info.AddonId != selectedRoot)
            throw new InvalidOperationException("The selected root provider changed.");
        using var session = CancellationTokenSource.CreateLinkedTokenSource(ct, _bootCts?.Token ?? CancellationToken.None);
        await InstallAddonFilesAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), port, apks, false, session.Token);
        session.Token.ThrowIfCancellationRequested();
        if (!ReferenceEquals(process, _qemu) || port != _runningAdbPort || !IsRunning || !AdbReady)
            throw new InvalidOperationException("The VM session changed during addon installation.");
        RecordAddonInstall(cfg, info);
    }

    private static void RecordAddonInstall(VmConfig cfg, AddonReleaseInfo info)
    {
        if (info.AddonId == "microg") cfg.CurrentMicroGVersion = info.LatestVersion;
        else cfg.CurrentRootVersion = info.LatestVersion;
        ConfigStore.Save(cfg);
    }

    private async Task InstallAddonFilesAsync(string adb, int port, IReadOnlyList<string> apks,
        bool grantPermissions, CancellationToken ct)
    {
        var run = GuestTelosInstaller.ForPort(adb, port);
        foreach (var apk in apks)
        {
            ct.ThrowIfCancellationRequested();
            if (!File.Exists(apk) || !VmHostSafety.IsSafeSharedName(Path.GetFileName(apk)) ||
                !apk.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("An addon APK is missing or invalid.");
            Log?.Invoke($"Installing addon: {Path.GetFileName(apk)}");
            var result = await run(grantPermissions ? ["install", "-r", "-g", apk] : ["install", "-r", apk],
                TimeSpan.FromMinutes(5), ct);
            if (!VmHostSafety.ApkInstallConfirmed(result.ExitCode, result.Stdout))
                throw new InvalidOperationException($"Android did not confirm installation of {Path.GetFileName(apk)}.");
        }
    }

    private async Task EnsureAndSideloadAddonsAsync(string adb, VmConfig cfg, CancellationToken ct)
    {
        if (cfg.EnableMicroG)
        {
            try
            {
                AddonReleaseInfo? downloadedRelease = null;
                var apks = AddonManager.ListLocalAddonApks(cfg, "microg");
                if (apks.Count == 0 && cfg.AutoUpdateMicroG)
                {
                    var info = await AddonManager.CheckMicroGAsync(cfg).WaitAsync(ct);
                    if (info.ApkAssets.Count > 0)
                    {
                        Log?.Invoke($"Auto-downloading microG v{info.LatestVersion}...");
                        apks = await AddonManager.DownloadAddonApksAsync(cfg, info, new Progress<(double, string)>(p => Log?.Invoke(p.Item2)), ct: ct);
                        downloadedRelease = info;
                    }
                }
                await InstallAddonFilesAsync(adb, cfg.AdbPort, apks, true, ct);
                ct.ThrowIfCancellationRequested();
                if (downloadedRelease != null) RecordAddonInstall(cfg, downloadedRelease);
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
            catch (Exception ex) { Log?.Invoke($"microG auto-install note: {ex.Message}"); }
        }

        if (cfg.EnableRoot)
        {
            try
            {
                AddonReleaseInfo? downloadedRelease = null;
                var id = string.Equals(cfg.RootProvider, "kernelsu", StringComparison.OrdinalIgnoreCase) ? "kernelsu" : "magisk";
                var apks = AddonManager.ListLocalAddonApks(cfg, id);
                if (apks.Count == 0 && cfg.AutoUpdateRoot)
                {
                    var info = await AddonManager.CheckRootManagerAsync(cfg).WaitAsync(ct);
                    if (info.ApkAssets.Count > 0)
                    {
                        Log?.Invoke($"Auto-downloading {id} v{info.LatestVersion}...");
                        apks = await AddonManager.DownloadAddonApksAsync(cfg, info, new Progress<(double, string)>(p => Log?.Invoke(p.Item2)), ct: ct);
                        downloadedRelease = info;
                    }
                }
                await InstallAddonFilesAsync(adb, cfg.AdbPort, apks, false, ct);
                ct.ThrowIfCancellationRequested();
                if (downloadedRelease != null) RecordAddonInstall(cfg, downloadedRelease);
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
            catch (Exception ex) { Log?.Invoke($"Root manager auto-install note: {ex.Message}"); }
        }
    }

    public async Task<bool?> PauseOrResumeAsync()
    {
        await _lifecycleGate.WaitAsync();
        try
        {
            if (!IsRunning || IsTransitioning) return null;
            var before = await Monitor.GetPausedStateAsync();
            if (before == null) { Log?.Invoke("VM pause state unavailable."); return null; }
            var response = before.Value ? await Monitor.ResumeAsync() : await Monitor.PauseAsync();
            var after = await Monitor.GetPausedStateAsync();
            if (after != null)
            {
                IsPaused = after.Value;
                PausedChanged?.Invoke(IsPaused);
                Vnc.SetPausedIdle(IsPaused || _windowHiddenOrIdle);
            }
            if (QemuMonitorClient.IsError(response) || after == null || after == before)
            {
                Log?.Invoke("VM pause/resume was not confirmed.");
                return null;
            }
            return after;
        }
        finally { _lifecycleGate.Release(); }
    }

    public VmPerfSnapshot GetLivePerfSnapshot(VmConfig cfg)
    {
        var pwr = LaptopAutoPilot.Probe();
        return new VmPerfSnapshot(
            Vnc.CurrentFps,
            Vnc.CurrentKbps,
            Vnc.ActiveEncoding,
            ActiveAccel,
            ConfiguredGpuMode,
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

    public async Task<bool> ResetAsync()
    {
        if (!IsRunning || IsTransitioning) return false;
        var response = await Monitor.ResetAsync();
        if (QemuMonitorClient.IsError(response)) { Log?.Invoke(response); return false; }
        var state = await Monitor.GetPausedStateAsync();
        if (state.HasValue)
        {
            IsPaused = state.Value;
            PausedChanged?.Invoke(IsPaused);
        }
        return true;
    }

    public async Task<bool> SendCtrlAltDelAsync()
    {
        if (!IsRunning || IsTransitioning) return false;
        var response = await Monitor.SendCtrlAltDelAsync();
        if (QemuMonitorClient.IsError(response)) { Log?.Invoke(response); return false; }
        return true;
    }

    public Task<string> SaveSnapshotAsync(string tag = "telos-quick") =>
        Task.FromResult("ERROR: " + Localization.T("ram_snapshot_unavailable"));

    public Task<string> LoadSnapshotAsync(string tag = "telos-quick") =>
        Task.FromResult("ERROR: " + Localization.T("ram_snapshot_unavailable"));

    public async Task<string> DeleteSnapshotAsync(string tag)
    {
        if (!IsRunning) return "VM not running.";
        return await Monitor.SendCommandAsync($"delvm {SanitizeSnapTag(tag)}", 10_000);
    }

    public Task<string> SaveNamedSnapshotWithThumbAsync(VmConfig cfg, string tag, string note = "") =>
        Task.FromResult("ERROR: " + Localization.T("ram_snapshot_unavailable"));

    public bool IsVncStale(TimeSpan threshold) =>
        IsRunning && !IsPaused && Vnc.IsConnected && (DateTime.UtcNow - Vnc.LastFrameUtc) > threshold;

    public Task SavePreUpdateSafetySnapshotAsync(VmConfig cfg)
    {
        if (cfg.AutoSafetySnapshotBeforeUpdate && IsRunning)
            Log?.Invoke(Localization.T("preupdate_snapshot_skipped"));
        return Task.CompletedTask;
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
            _recorder = VmDataSharingPolicy.StartPrivateScrcpy(psi, msg => Log?.Invoke(msg));
            return string.Format(Localization.T("p5_record_requested"), Path.GetFileName(_lastRecordingPath));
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
        int port = _runningAdbPort;
        var seen = new HashSet<string>(StringComparer.Ordinal);
        var order = new Queue<string>();
        _ = Task.Run(async () =>
        {
            while (!ct.IsCancellationRequested && IsRunning && AdbReady && port == _runningAdbPort)
            {
                try
                {
                    if (CanForwardNotifications(cfg) && !_windowHiddenOrIdle && !IsPaused)
                    {
                        using var poll = CancellationTokenSource.CreateLinkedTokenSource(ct);
                        Interlocked.Exchange(ref _notificationReadCts, poll);
                        try
                        {
                            if (CanForwardNotifications(cfg))
                            {
                                var items = await GuestPowerTools.PollNotificationsAsync(adb, port, poll.Token);
                                poll.Token.ThrowIfCancellationRequested();
                                int forwarded = 0;
                                foreach (var (key, title, text) in items)
                                {
                                    if (!CanForwardNotifications(cfg) || port != _runningAdbPort || forwarded >= 4) break;
                                    poll.Token.ThrowIfCancellationRequested();
                                    if (!seen.Add(key)) continue;
                                    order.Enqueue(key);
                                    while (order.Count > 256) seen.Remove(order.Dequeue());
                                    GuestPowerTools.ShowHostToast(string.IsNullOrWhiteSpace(title) ? "Telos Android" : title, text);
                                    forwarded++;
                                }
                            }
                        }
                        catch (OperationCanceledException) { }
                        catch (Exception) { } // unsupported or oversized redacted dump; never partially forward
                        finally { Interlocked.CompareExchange(ref _notificationReadCts, null, poll); }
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
        if (!IsRunning || !AdbReady || cfg.AdbPort != _runningAdbPort)
        {
            Log?.Invoke(NetText.T(NetId.ScrcpyUnavailable));
            return;
        }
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
            _scrcpy = VmDataSharingPolicy.StartPrivateScrcpy(psi, msg => Log?.Invoke(msg));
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
        if (!GuestNetworkPolicy.AllowsPhysicalUsb(ActiveGuestNetworkMode))
            return NetText.T(NetId.UsbDisabled);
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
    public async Task<List<GuestAndroidApp>> ListInstalledGuestAppsAsync(VmConfig cfg, CancellationToken ct = default)
    {
        var result = new List<GuestAndroidApp>();
        if (!AdbReady) return result;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var output = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "pm", "list", "packages", "-3" }, ct);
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
        var telosCheck = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "pm", "path", "com.dimitris.telos" }, ct);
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
    public async Task SyncGuestAppIconsAsync(VmConfig cfg, IList<GuestAndroidApp> apps, bool forceRefresh = false, CancellationToken ct = default)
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
            ct.ThrowIfCancellationRequested();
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
                    var check = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "ls", remote }, ct);
                    if (string.IsNullOrWhiteSpace(check) || check.Contains("No such file", StringComparison.OrdinalIgnoreCase)) continue;
                    await RunAdbArgsAsync(adb, new[] { "-s", serial, "pull", remote, localTelosPng }, ct);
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
                var pmOut = await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "pm", "path", app.PackageName }, ct);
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
                            await RunAdbArgsAsync(adb, new[] { "-s", serial, "pull", remoteApk, tmpApk }, ct);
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

    public async Task ApplyGuestGamingTweaksAsync(VmConfig cfg, CancellationToken ct = default)
    {
        if (!AdbReady) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var serial = $"127.0.0.1:{cfg.AdbPort}";
        var isGaming = string.Equals(cfg.PerformanceProfile, "gaming", StringComparison.OrdinalIgnoreCase);
        var animScale = isGaming ? "0.5" : "1.0";

        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "window_animation_scale", animScale }, ct);
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "transition_animation_scale", animScale }, ct);
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "animator_duration_scale", animScale }, ct);
        // Always enable freeform windowing so apps can run windowed instead of forced fullscreen
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "enable_freeform_support", "1" }, ct);
        await RunAdbArgsAsync(adb, new[] { "-s", serial, "shell", "settings", "put", "global", "force_resizable_activities", "1" }, ct);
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
                    var proc = VmDataSharingPolicy.StartPrivateScrcpy(psi, msg => Log?.Invoke(msg));
                    if (proc != null)
                    {
                        lock (_appWindows) { _appWindows.RemoveAll(p => p.HasExited); _appWindows.Add(proc); }
                        Log?.Invoke(string.Format(Localization.T("p5_app_requested"), packageName));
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

    public async Task PushFileToAndroidAsync(VmConfig cfg, string localPath, CancellationToken ct = default)
    {
        if (!File.Exists(localPath)) return;
        if (!IsRunning || !AdbReady || cfg.AdbPort != _runningAdbPort)
        {
            Log?.Invoke("Wait for the current Android VM to finish booting before transferring files.");
            return;
        }
        using var session = CancellationTokenSource.CreateLinkedTokenSource(ct, _bootCts?.Token ?? CancellationToken.None);
        var run = GuestTelosInstaller.ForPort(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _runningAdbPort);
        var filename = Path.GetFileName(localPath);
        if (!VmHostSafety.IsSafeSharedName(filename))
            throw new InvalidDataException("This filename cannot be transferred safely.");
        if (localPath.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
        {
            Log?.Invoke($"Installing APK: {filename}");
            var result = await run(["install", "-r", localPath], TimeSpan.FromMinutes(5), session.Token);
            if (result.ExitCode != 0 || !result.Stdout.Split('\n', StringSplitOptions.TrimEntries).Contains("Success"))
                throw new InvalidOperationException("Android did not confirm APK installation.");
            Log?.Invoke(result.Stdout.Trim());
        }
        else
        {
            Log?.Invoke($"Sending to Android: {filename}");
            var mkdir = await run(["shell", "mkdir", "-p", "/sdcard/Download/TelosShared"], TimeSpan.FromSeconds(15), session.Token);
            if (mkdir.ExitCode != 0) throw new IOException("Could not prepare the Android shared folder.");
            var result = await run(["push", localPath, "/sdcard/Download/TelosShared/" + filename], TimeSpan.FromMinutes(5), session.Token);
            if (result.ExitCode != 0) throw new IOException("Android did not confirm the file transfer.");
        }
    }

    public async Task StopAsync(VmConfig cfg, bool forceAfterTimeout = false)
    {
        try { _startCts?.Cancel(); } catch { }
        await _lifecycleGate.WaitAsync();
        try
        {
            _transitioning = true;
            if (_qemu is not { } process) { ReleaseVaultAndOverlay(); return; }
            if (!IsAlive(process)) { await CleanupExitedAsync(process); return; }
            if (forceAfterTimeout)
            {
                if (!ReferenceEquals(process, _forceStopEligibleProcess))
                    throw new InvalidOperationException("No force-stop confirmation is pending for this VM session.");
                Log?.Invoke("Forced stop confirmed: terminating the owned QEMU process. Unsaved guest data may be lost.");
                await TerminateOwnedAsync(process);
                if (IsAlive(process))
                    throw new InvalidOperationException("QEMU is still running; the vault remains locked. Try stopping it again.");
                await CleanupExitedAsync(process);
                return;
            }
            _forceStopEligibleProcess = null;
            bool guestWasReady = AdbReady;
            StopBackgroundTasks();
            AdbReady = false;
            // Keep the display connected during graceful shutdown and while
            // waiting for an owner's decision after timeout.
            AdbStateChanged?.Invoke(false);
            await JoinBootSetupAsync();
            if (_scrcpy is { } scrcpy)
            {
                _scrcpy = null; // a timed-out graceful stop may leave the VM running
                StopAuxiliaryProcess(scrcpy);
            }
            if (guestWasReady && IsAlive(process))
            {
                if (cfg.AutoGuestTrimOnStop && !cfg.IncognitoMode)
                {
                    using var trimDeadline = new CancellationTokenSource(TimeSpan.FromSeconds(10));
                    try { Log?.Invoke(await QemuPerfTuningHelper.RunGuestTrimAsync(_runningAdbPort, trimDeadline.Token)); } catch { }
                }
            }
            if (IsAlive(process))
            {
                Log?.Invoke("Requesting Android shutdown; waiting up to 45 seconds. No forced stop without confirmation.");
                bool closed = await VmShutdownPolicy.WaitForGracefulExitAsync(async token =>
                {
                    if (IsPaused)
                    {
                        try
                        {
                            await Monitor.ResumeAsync();
                            if (await Monitor.GetPausedStateAsync() == false)
                            {
                                IsPaused = false;
                                PausedChanged?.Invoke(false);
                                Vnc.SetPausedIdle(_windowHiddenOrIdle);
                            }
                        }
                        catch { }
                    }
                    if (guestWasReady && _runningAdbPort > 0 && IsAlive(process))
                    {
                        using var request = CancellationTokenSource.CreateLinkedTokenSource(token);
                        request.CancelAfter(TimeSpan.FromSeconds(10));
                        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
                        try { await RunAdbArgsAsync(adb, ["-s", $"127.0.0.1:{_runningAdbPort}", "shell", "reboot", "-p"], request.Token); }
                        catch (OperationCanceledException) when (!token.IsCancellationRequested) { }
                    }
                    if (IsAlive(process))
                    {
                        token.ThrowIfCancellationRequested();
                        try { await Monitor.PowerDownAsync(); } catch { }
                    }
                }, token => process.WaitForExitAsync(token), () => IsAlive(process), TimeSpan.FromSeconds(45));
                if (!closed)
                {
                    _forceStopEligibleProcess = process;
                    Log?.Invoke("Guest shutdown timed out. VM remains running; no forced stop was performed.");
                    throw new VmShutdownTimeoutException();
                }
            }
            await CleanupExitedAsync(process);
        }
        finally
        {
            _transitioning = false;
            _lifecycleGate.Release();
        }
    }

    private static bool IsAlive(Process? process)
    {
        try { return process != null && !process.HasExited; } catch (InvalidOperationException) { return false; }
    }

    private async Task HandleProcessExitAsync(Process process)
    {
        await _lifecycleGate.WaitAsync();
        try
        {
            // Exited callbacks may arrive after a new boot. They own only the captured process.
            if (ReferenceEquals(_qemu, process) && !IsAlive(process)) await CleanupExitedAsync(process);
        }
        catch (Exception ex) { Log?.Invoke($"VM cleanup error: {ex.Message}"); }
        finally { _lifecycleGate.Release(); }
    }

    private async Task JoinBootSetupAsync()
    {
        var setup = _bootTask;
        _bootTask = null;
        if (setup != null)
        {
            try { await setup; } catch (OperationCanceledException) { }
            catch (Exception ex) { Log?.Invoke($"ADB setup stopped: {SafeUpdateError(ex)}"); }
        }
        _bootCts?.Dispose();
        _bootCts = null;
    }

    private async Task CleanupExitedAsync(Process process)
    {
        if (!ReferenceEquals(_qemu, process) || IsAlive(process)) return;
        StopBackgroundTasks();
        Monitor.EndSession();
        AdbReady = false;
        Vnc.Disconnect();
        await JoinBootSetupAsync();
        if (_scrcpy != null) { StopAuxiliaryProcess(_scrcpy); _scrcpy = null; }
        lock (_appWindows)
        {
            foreach (var window in _appWindows) StopAuxiliaryProcess(window);
            _appWindows.Clear();
        }
        try
        {
            if (_stdoutDrain != null) await _stdoutDrain.WaitAsync(TimeSpan.FromSeconds(2));
            if (_stderrDrain != null)
            {
                var detail = await _stderrDrain.WaitAsync(TimeSpan.FromSeconds(2));
                if (process.ExitCode != 0 && !string.IsNullOrWhiteSpace(detail))
                    Log?.Invoke($"QEMU exit ({process.ExitCode}): {detail.Trim()}");
            }
        }
        catch { }
        _stdoutDrain = null;
        _stderrDrain = null;
        // The exact child has exited; only its own reservation may be cleared.
        try { _runtimeReservation?.ClearAfterConfirmedExit(); }
        catch (Exception ex) { Log?.Invoke($"VM reservation retained: {ex.Message}"); }
        _runtimeReservation = null;
        _forceStopEligibleProcess = null;
        _qemu = null;
        _runningAdbPort = 0;
        _runningVncPort = 0;
        _runningVncPassword = null;
        _runningDataRoot = null;
        _runningInstanceName = null;
        process.Dispose();
        ReleaseVaultAndOverlay();
        IsPaused = false;
        PausedChanged?.Invoke(false);
        AdbStateChanged?.Invoke(false);
        StateChanged?.Invoke(false);
        Log?.Invoke("Android VM stopped.");
    }

    private void ReleaseVaultAndOverlay()
    {
        Monitor.EndSession();
        _systemImageLease?.Dispose();
        _systemImageLease = null;
        if (!string.IsNullOrEmpty(_incognitoOverlayPath))
        {
            IncognitoSession.CleanupOverlay(_incognitoOverlayPath);
            _incognitoOverlayPath = null;
        }
        // A pending reservation from a failed launch is retained: Process.Start
        // may have been interrupted before establishing a process identity.
        _runtimeReservation = null;
        _vaultLease?.Dispose();
        _vaultLease = null;
    }

    private static async Task TerminateOwnedAsync(Process process)
    {
        if (!IsAlive(process)) return;
        try { process.Kill(); } catch { } // exact owned QEMU, never a PID/name scan
        using var deadline = new CancellationTokenSource(TimeSpan.FromSeconds(8));
        try { await process.WaitForExitAsync(deadline.Token); } catch { }
    }

    private static void StopAuxiliaryProcess(Process process)
    {
        try { if (!process.HasExited) process.Kill(entireProcessTree: true); } catch { }
        try { process.Dispose(); } catch { }
    }

    private static async Task<string> DrainTailAsync(StreamReader reader)
    {
        var buffer = new char[1024];
        var tail = new StringBuilder(4096);
        while (true)
        {
            int read;
            try { read = await reader.ReadAsync(buffer.AsMemory()); } catch { break; }
            if (read == 0) break;
            tail.Append(buffer, 0, read);
            if (tail.Length > 4096) tail.Remove(0, tail.Length - 4096);
        }
        return tail.ToString();
    }

    private bool CanForwardNotifications(VmConfig cfg) =>
        VmDataSharingPolicy.Automatic(cfg.SharingConsentVersion, cfg.EnableNotificationForwarding,
            cfg.NotificationForwardingConsent, cfg.IncognitoMode || IsIncognitoActive);

    private bool CanShareFiles(VmConfig cfg) =>
        VmDataSharingPolicy.Automatic(cfg.SharingConsentVersion, cfg.EnableSharedBridge,
            cfg.SharedBridgeConsent, cfg.IncognitoMode || IsIncognitoActive);

    public void RevokeAutomaticSharingIfDisabled(VmConfig cfg)
    {
        if (!CanShareFiles(cfg)) StopSharedBridge();
        if (!CanForwardNotifications(cfg))
            try { Volatile.Read(ref _notificationReadCts)?.Cancel(); } catch (ObjectDisposedException) { }
    }

    private void StartSharedBridge(string adb, VmConfig cfg)
    {
        StopSharedBridge();
        if (!CanShareFiles(cfg)) return;
        var toAndroid = Path.Combine(cfg.SharedFolderPath, "ToAndroid");
        var fromAndroid = Path.Combine(cfg.SharedFolderPath, "FromAndroid");
        var owner = new CancellationTokenSource();
        _bridgeCts = owner;
        var ct = owner.Token;
        int port = _runningAdbPort;
        var budget = new VmDataSharingPolicy.TransferBudget();
        var attemptedPush = new HashSet<string>(StringComparer.Ordinal);
        var attemptedPull = new HashSet<string>(StringComparer.Ordinal);
        bool Allowed() => !ct.IsCancellationRequested && IsRunning && AdbReady &&
            port == _runningAdbPort && CanShareFiles(cfg);
        _ = Task.Run(async () =>
        {
            try
            {
                if (!Allowed()) return;
                if (!VmDataSharingPolicy.SafeLocalDirectory(toAndroid) || !VmDataSharingPolicy.SafeLocalDirectory(fromAndroid))
                    throw new IOException(Localization.T("p5_auto_symlink"));
                Directory.CreateDirectory(toAndroid);
                Directory.CreateDirectory(fromAndroid);
                await VmDataBridge.CaptureTextAsync(adb, port,
                    ["shell", "mkdir -p /sdcard/Download/ToWindows /sdcard/Download/TelosShared"], 4096, ct);

                // One sequential poller, rather than a new unbounded task for every
                // filesystem event. Source files are never deleted or installed.
                while (Allowed() && budget.CanTransfer)
                {
                    if (!_windowHiddenOrIdle && !IsPaused)
                    {
                        if (!VmDataSharingPolicy.SafeLocalDirectory(toAndroid) || !VmDataSharingPolicy.SafeLocalDirectory(fromAndroid))
                            throw new IOException(Localization.T("p5_auto_dir_changed"));
                        foreach (var source in Directory.EnumerateFiles(toAndroid).Take(VmDataSharingPolicy.MaxListingItems))
                        {
                            if (!Allowed() || !budget.CanTransfer) break;
                            if (!attemptedPush.Add(source)) continue;
                            long limit = budget.Limit;
                            try
                            {
                                if (!VmDataSharingPolicy.SafeLocalFile(source) ||
                                    !await VmHostSafety.WaitForStableFileAsync(source, ct))
                                {
                                    budget.Charge(0);
                                    Log?.Invoke(Localization.T("p5_skip_host"));
                                    continue;
                                }
                                if (!Allowed()) break;
                                var bytes = await VmDataBridge.PushAsync(adb, port, source, limit, ct);
                                budget.Charge(bytes);
                                Log?.Invoke(Localization.T("p5_copied_host"));
                            }
                            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
                            catch (Exception)
                            {
                                budget.Charge(limit);
                                Log?.Invoke(Localization.T("p5_host_fail"));
                            }
                        }

                        if (Allowed() && budget.CanTransfer)
                        {
                            string listing;
                            try
                            {
                                listing = await VmDataBridge.CaptureTextAsync(adb, port,
                                    ["shell", "ls -1 /sdcard/Download/ToWindows"], VmDataSharingPolicy.MaxListingBytes, ct);
                            }
                            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
                            catch { listing = ""; budget.Charge(0); }
                            foreach (var name in VmDataBridge.Names(listing))
                            {
                                if (!Allowed() || !budget.CanTransfer) break;
                                if (!attemptedPull.Add(name)) continue;
                                long limit = budget.Limit;
                                try
                                {
                                    var dest = Path.Combine(fromAndroid, name);
                                    if (File.Exists(dest) || Directory.Exists(dest)) { budget.Charge(0); continue; }
                                    var bytes = await VmDataBridge.PullAsync(adb, port, fromAndroid, name, limit, ct);
                                    budget.Charge(bytes);
                                    Log?.Invoke(Localization.T("p5_received_guest"));
                                }
                                catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
                                catch (Exception)
                                {
                                    budget.Charge(limit);
                                    Log?.Invoke(Localization.T("p5_guest_fail"));
                                }
                            }
                        }
                    }
                    if (Allowed() && budget.CanTransfer)
                        await Task.Delay((_windowHiddenOrIdle || IsPaused) ? 15_000 : 3_000, ct);
                }
                if (Allowed() && !budget.CanTransfer)
                    Log?.Invoke(Localization.T("p5_session_limit"));
            }
            catch (OperationCanceledException) { }
            catch (Exception) { if (Allowed()) Log?.Invoke(Localization.T("p5_bridge_stopped")); }
            finally
            {
                Interlocked.CompareExchange(ref _bridgeCts, null, owner);
                owner.Dispose();
            }
        });
    }

    private void StopSharedBridge()
    {
        var owner = Interlocked.Exchange(ref _bridgeCts, null);
        try { owner?.Cancel(); } catch (ObjectDisposedException) { }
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
        var requestedProcess = _qemu;
        int requestedPort = _runningAdbPort;
        using var session = CancellationTokenSource.CreateLinkedTokenSource(ct,
            requestedProcess != null ? _bootCts?.Token ?? CancellationToken.None : CancellationToken.None);
        ct = session.Token;
        bool SameReadyGuest() => requestedProcess != null && ReferenceEquals(requestedProcess, _qemu) &&
            IsRunning && AdbReady && requestedPort == _runningAdbPort && requestedPort == cfg.AdbPort;
        await _telosUpdateGate.WaitAsync(ct);
        try
        {
            string abi = PreferredGuestAbi, root = ConfigStore.ResolveDataRoot(cfg);
            if (SameReadyGuest())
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
            if (!SameReadyGuest())
            {
                cfg.PendingTelosVersion = apk.Identity.Version;
                cfg.PendingTelosSha256 = apk.Identity.Sha256;
                ConfigStore.Save(cfg);
                return $"Verified Telos v{apk.Identity.Version} downloaded. It is queued for installation when Android is ready; not installed yet.";
            }
            var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
            await SavePreUpdateSafetySnapshotAsync(cfg);
            ct.ThrowIfCancellationRequested();
            if (!SameReadyGuest()) throw new OperationCanceledException("The selected VM session changed.");
            var result = await GuestTelosInstaller.InstallAsync(GuestTelosInstaller.ForPort(adb, requestedPort),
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

    [DllImport("WinHvPlatform.dll")]
    private static extern int WHvGetCapability(
        uint capabilityCode,
        out int capabilityBuffer,
        uint capabilityBufferSizeInBytes,
        out uint writtenSizeInBytes);

    private static bool IsWhpxAvailable()
    {
        if (!PlatformInfo.IsWindows) return false;
        try
        {
            // WHvCapabilityCodeHypervisorPresent = 0x00000000
            int hr = WHvGetCapability(0u, out int present, sizeof(int), out uint written);
            return hr == 0 && written >= sizeof(int) && present != 0;
        }
        catch
        {
            return false;
        }
    }

    private static bool IsHaxmInstalled()
    {
        if (!PlatformInfo.IsWindows) return false;
        try
        {
            var sysDir = Environment.GetFolderPath(Environment.SpecialFolder.System);
            return File.Exists(Path.Combine(sysDir, "drivers", "intelhaxm.sys"));
        }
        catch
        {
            return false;
        }
    }

    private static string ProbeAccel(string qemu)
    {
        // -version exits before initializing an accelerator, and cannot prove
        // acceleration is supported. Ask QEMU for its actual compiled options,
        // then verify the host hypervisor is actually enabled.
        string tcgFallback = Environment.ProcessorCount >= 2 ? "tcg,thread=multi" : "tcg";
        try
        {
            var result = HostToolProbe.Run(qemu, ["-accel", "help"], TimeSpan.FromSeconds(6));
            if (!result.Succeeded) return tcgFallback;
            string listed = result.Combined;
            foreach (var accel in PlatformInfo.AccelCandidates)
            {
                if (!VmHostSafety.AcceleratorListed(listed, accel)) continue;
                if (accel == "kvm")
                {
                    try { using var device = File.Open("/dev/kvm", FileMode.Open, FileAccess.ReadWrite, FileShare.ReadWrite); }
                    catch { continue; }
                }
                else if (PlatformInfo.IsWindows && accel.StartsWith("whpx", StringComparison.OrdinalIgnoreCase))
                {
                    if (!IsWhpxAvailable()) continue;
                }
                else if (PlatformInfo.IsWindows && string.Equals(accel, "hax", StringComparison.OrdinalIgnoreCase))
                {
                    if (!IsHaxmInstalled()) continue;
                }
                else if (string.Equals(accel, "tcg", StringComparison.OrdinalIgnoreCase))
                {
                    return tcgFallback;
                }
                return accel;
            }
        }
        catch { }
        return tcgFallback;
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
        ct.ThrowIfCancellationRequested();
        throw new TimeoutException($"ADB port {port} did not respond in time.");
    }

    private async Task WaitBootCompletedAsync(string adb, int port, CancellationToken ct)
    {
        var deadline = DateTime.UtcNow.AddMinutes(5);
        while (DateTime.UtcNow < deadline && !ct.IsCancellationRequested)
        {
            if (_qemu == null || _qemu.HasExited)
                throw new InvalidOperationException("QEMU exited during Android boot.");
            await RunAdbAsync(adb, $"connect 127.0.0.1:{port}", ct);
            var prop = await RunAdbArgsAsync(adb, ["-s", $"127.0.0.1:{port}", "shell", "getprop", "sys.boot_completed"], ct);
            if (prop.Trim() == "1") return;
            await Task.Delay(2000, ct);
        }
        ct.ThrowIfCancellationRequested();
        throw new TimeoutException("Android boot did not complete in time.");
    }

    private static Task<string> RunAdbAsync(string adb, string args, CancellationToken ct = default) =>
        RunAdbProcessAsync(new ProcessStartInfo { FileName = adb, Arguments = args }, ct);

    private static Task<string> RunAdbArgsAsync(string adb, IReadOnlyList<string> args, CancellationToken ct = default)
    {
        var psi = new ProcessStartInfo { FileName = adb };
        foreach (var argument in args) psi.ArgumentList.Add(argument);
        return RunAdbProcessAsync(psi, ct);
    }

    private static async Task<string> RunAdbProcessAsync(ProcessStartInfo psi, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        psi.CreateNoWindow = true;
        psi.UseShellExecute = false;
        psi.RedirectStandardOutput = true;
        psi.RedirectStandardError = true;
        try
        {
            using var p = Process.Start(psi);
            if (p == null) return string.Empty;
            using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
            deadline.CancelAfter(TimeSpan.FromSeconds(45));
            try
            {
                var stdoutTask = p.StandardOutput.ReadToEndAsync(deadline.Token);
                var stderrTask = p.StandardError.ReadToEndAsync(deadline.Token);
                await p.WaitForExitAsync(deadline.Token);
                var stdout = await stdoutTask;
                _ = await stderrTask;
                return p.ExitCode == 0 ? stdout : string.Empty;
            }
            catch (OperationCanceledException)
            {
                try { if (!p.HasExited) p.Kill(entireProcessTree: true); } catch { }
                ct.ThrowIfCancellationRequested();
                return string.Empty;
            }
        }
        catch (OperationCanceledException) { throw; }
        catch { return string.Empty; }
    }

    public void Dispose()
    {
        _disposed = true;
        try { _startCts?.Cancel(); } catch { }
        StopBackgroundTasks();
        Vnc.Dispose();
        lock (_appWindows)
        {
            foreach (var w in _appWindows) StopAuxiliaryProcess(w);
            _appWindows.Clear();
        }
        if (_scrcpy != null) StopAuxiliaryProcess(_scrcpy);
        // Keep the vault lease until the exact process is confirmed exited; an in-flight
        // start observes cancellation and performs its own rollback under the lifecycle gate.
        var process = _qemu;
        if (process != null)
        {
            // Window close must complete graceful/confirmed force stop before
            // Dispose. Abrupt host disposal cannot safely guess consent.
            if (IsAlive(process)) Log?.Invoke("VM still running on host disposal; persistent vault reservation retained.");
            _ = HandleProcessExitAsync(process);
        }
        else if (!_transitioning) ReleaseVaultAndOverlay();
    }
}
