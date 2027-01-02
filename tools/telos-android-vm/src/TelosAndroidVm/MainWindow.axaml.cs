using System.IO;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform.Storage;
using Avalonia.Threading;

using NetText = Telos.AndroidVm.GuestNetworkText;
using NetId = Telos.AndroidVm.GuestNetworkTextId;

using GpuText = Telos.AndroidVm.VmGraphicsText;
using GpuId = Telos.AndroidVm.VmGraphicsTextId;

namespace Telos.AndroidVm;

public partial class MainWindow : Window
{
    private VmConfig _cfg;
    private readonly VmController _vm = new();
    private readonly VncPressedKeys<(PhysicalKey Physical, Key Logical)> _displayKeys = new();
    private TelosUpdateInfo? _pendingTelosUpdate;
    private AndroidUpdateInfo? _pendingAndroidUpdate;
    private long _imageCheckEpoch;
    private bool _isInitializing = true;
    private bool _syncingGuestNetworkUi;
    private string? _networkDefaultStatus;
    private bool _isFullscreen;
    private bool _hoveringToolbar;
    private bool _helperBannerDismissed;
    private byte _pointerButtons;
    private DispatcherTimer? _autoHideTimer;
    private string _activeTab = "Home";
    private string? _startupPackage;
    private bool? _startupWindowed;
    private string? _startupInstallApk;
    private string? _startupOpenUri;
    private bool _startupLaunchHandled;
    private bool _allowCloseExit;
    private bool _closingInProgress;
    private TrayIcon? _trayIcon;
    private List<GuestAndroidApp> _guestApps = new();
    private List<HostUsbDevice> _hostUsbDevices = new();
    private List<KeymapBinding> _keymaps = new();
    private List<MacroAction> _macroBuffer = new();
    private bool _isRecordingMacro;
    private DateTime _lastMacroEventUtc = DateTime.UtcNow;
    private readonly TelosQrHandoffServer _qrServer = new();
    private readonly BrowserRemoteViewServer _remoteViewServer = new();
    private Func<string> _qrStatusText = () => Localization.T("lan_stopped");
    private Func<string> _remoteStatusText = () => Localization.T("lan_stopped");
    private DateTime _lastRamGuardUtc = DateTime.MinValue;
    private readonly InputSyncBroadcaster _inputSync = new();
    private DispatcherTimer? _hudTimer;
    private bool _isMiniPhoneMode;
    private double _savedWinWidth = 1160;
    private double _savedWinHeight = 740;
    private string _hudFixTag = string.Empty;
    private string _lastGuestClip = string.Empty;
    private int _clipboardReceiveBusy;
    private int _clipboardEpoch;
    private long _lastClipboardAt;
    private readonly GamepadBridge _gamepadBridge = new();
    private readonly HostAudioFocusWatcher _audioFocus = new();
    private readonly LiveLogcatStreamer _logcatStreamer = new();
    private CancellationTokenSource? _gpxCts;
    private DispatcherTimer? _resizeDebounceTimer;
    private DispatcherTimer? _watchdogTimer;
    private bool _watchdogDismissed;
    private bool _isKeymapEditMode;
    private bool _rotLocked;
    private int _rotAngleIdx;
    private bool _fpsLockActive;
    private System.Diagnostics.Process? _scrcpyProProc;
    private readonly List<double> _ramHistory = new();
    private readonly List<double> _netHistory = new();
    private double _lastNetRxKb;
    private List<CommandPaletteItem> _allPaletteItems = new();
    private DispatcherTimer? _telemetryTimer;
    private readonly ClipboardHistoryStore _clipHistory = new();
    private readonly List<string> _shellHistory = new();
    private int _shellHistoryIndex = -1;
    private bool _qcDark, _qcWifi = true, _qcAirplane, _qcDnd;

    public MainWindow() : this(null, null, null, null, null) { }

    public MainWindow(string? startupPackage, bool? startupWindowed, string? installApkPath = null, string? openUri = null, string? instanceName = null)
    {
        InitializeComponent();
        Opened += (_, _) => ApplyAdaptiveWindowBounds();
        SizeChanged += (_, e) => UpdateResponsiveLayout(e.NewSize.Width);
        VmDisplayHost.LostFocus += async (_, _) => await ReleaseDisplayKeysAsync();
        Deactivated += async (_, _) => await ReleaseDisplayKeysAsync();
        _startupPackage = startupPackage;
        _startupWindowed = startupWindowed;
        _startupInstallApk = installApkPath;
        _startupOpenUri = openUri;
        _cfg = ConfigStore.Load(instanceName);
        Localization.Apply(_cfg.Language);
        _keymaps = InputAutomation.LoadKeymaps(_cfg);
        _macroBuffer = InputAutomation.LoadMacro(_cfg);
        SetupSystemTray();

        PopulateLanguageCombos();
        LoadBrandIcons();
        AddHandler(DragDrop.DragOverEvent, OnDragOver);
        AddHandler(DragDrop.DropEvent, OnDrop);

        _vm.Log += msg => Dispatcher.UIThread.Post(() => AppendLog(msg));
        _vm.StateChanged += running =>
        {
            Interlocked.Increment(ref _clipboardEpoch);
            Dispatcher.UIThread.Post(() =>
            {
                if (!running)
                {
                    StopLanServices("lan_vm_stopped");
                    _lastGuestClip = "";
                    _clipHistory.ClearGuestItems();
                    RefreshClipHistoryUi();
                }
                UpdateVmStatusUi(_vm.IsRunning);
            });
        };
        _vm.PausedChanged += _ => Dispatcher.UIThread.Post(() => UpdateVmStatusUi(_vm.IsRunning));
        _vm.AdbStateChanged += _ => Dispatcher.UIThread.Post(() =>
        {
            if (!_vm.AdbReady) StopLanServices("lan_adb_unavailable");
            UpdateVmStatusUi(_vm.IsRunning);
        });
        _vm.AppAutoProfileTriggered += profile => Dispatcher.UIThread.Post(async () =>
        {
            if (profile.RefreshHz is 60 or 90 or 120 or 144)
            {
                _cfg.DisplayRefreshHz = profile.RefreshHz;
                SyncComboTag(StudioRefreshCombo, profile.RefreshHz.ToString());
            }
            if (profile.EnableKeymapper.HasValue)
            {
                _cfg.EnableKeymapper = profile.EnableKeymapper.Value;
                StudioKeymapperCheck.IsChecked = profile.EnableKeymapper.Value;
            }
            if (!string.IsNullOrWhiteSpace(profile.DnsMode))
            {
                _cfg.PrivateDnsMode = profile.DnsMode;
                SyncComboTag(StudioDnsCombo, profile.DnsMode);
                if (_vm.AdbReady)
                    await GuestPowerTools.ApplyPrivateDnsAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, profile.DnsMode, _cfg.CustomPrivateDnsHost);
            }
            ConfigStore.Save(_cfg);
        });
        _vm.GuestPostBootReady += () => Dispatcher.UIThread.Post(async () =>
        {
            if (!_vm.AdbReady) return;
            RefreshHostAppLinksCount();
            if (!_startupLaunchHandled && !string.IsNullOrEmpty(_startupInstallApk))
            {
                _startupLaunchHandled = true;
                var scan = ApkPreflightScanner.Inspect(_startupInstallApk);
                AppendLog(scan.ToSummaryLine());
                await _vm.PushFileToAndroidAsync(_cfg, _startupInstallApk);
            }
            else if (!_startupLaunchHandled && !string.IsNullOrEmpty(_startupOpenUri))
            {
                _startupLaunchHandled = true;
                var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
                AppendLog(await GuestPowerTools.OpenUriOnGuestAsync(adb, _cfg.AdbPort, _startupOpenUri));
            }
            else if (!_startupLaunchHandled && !string.IsNullOrEmpty(_startupPackage))
            {
                _startupLaunchHandled = true;
                await _vm.LaunchGuestAppAsync(_cfg, _startupPackage, _startupWindowed ?? _cfg.WindowedAppMode);
            }
        });
        _vm.Vnc.FramebufferUpdated += bmp => Dispatcher.UIThread.Post(() =>
        {
            if (bmp != null)
            {
                VmScreenImage.Source = bmp;
                VmDisplayEmptyOverlay.IsVisible = false;
            }
        });
        _vm.Vnc.ConnectionChanged += (connected, msg) => Dispatcher.UIThread.Post(() =>
        {
            _displayKeys.Synchronize(_vm.Vnc.CaptureKeySession());
            if (connected)
            {
                VmDisplayEmptyOverlay.IsVisible = false;
                DisplayHelperBanner.IsVisible = !_cfg.BootFromInstalledDiskOnly && !_helperBannerDismissed && !_isFullscreen;
            }
            else if (_vm.IsRunning)
            {
                AppendLog($"Display stream: {msg}");
            }
        });

        _autoHideTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(1600) };
        _autoHideTimer.Tick += (_, _) =>
        {
            _autoHideTimer.Stop();
            if (_isFullscreen && _cfg.FullscreenToolbarAutoHide && !_hoveringToolbar)
                SetToolbarVisible(false);
        };

        PlatformBadgeText.Text = PlatformInfo.DisplayBadge;
        WizardSubtitleText.Text = $"{PlatformInfo.DisplayBadge} ({PlatformInfo.GuestArch} Android)";
        HomeArchText.Text = $"{PlatformInfo.GuestArch} · {PlatformInfo.PreferredApkAssetName}";
        AndroidOsCardTitle.Text = PlatformInfo.IsArm64
            ? "Android System OS (ARM64 Native)"
            : "Android System OS (BlissOS x86_64)";

        _vm.Vnc.AcceptServerClipboard = CanReceiveGuestClipboard;
        _vm.Vnc.ServerClipboardReceived += text =>
        {
            if (!CanReceiveGuestClipboard() || !VmDataSharingPolicy.AcceptClipboard(text)) return;
            if (Interlocked.CompareExchange(ref _clipboardReceiveBusy, 1, 0) != 0) return;
            if (Environment.TickCount64 - Volatile.Read(ref _lastClipboardAt) < 1000)
            {
                Interlocked.Exchange(ref _clipboardReceiveBusy, 0);
                return;
            }
            Interlocked.Exchange(ref _lastClipboardAt, Environment.TickCount64);
            int epoch = Volatile.Read(ref _clipboardEpoch);
            Dispatcher.UIThread.Post(async () =>
            {
                try
                {
                    if (epoch != Volatile.Read(ref _clipboardEpoch) || !CanReceiveGuestClipboard() || text == _lastGuestClip) return;
                    _lastGuestClip = text;
                    _clipHistory.Add(text, fromGuest: true);
                    RefreshClipHistoryUi();
                    var clip = TopLevel.GetTopLevel(this)?.Clipboard;
                    if (clip != null && CanReceiveGuestClipboard())
                        await clip.SetTextAsync(text);
                }
                catch { }
                finally { Interlocked.Exchange(ref _clipboardReceiveBusy, 0); }
            });
        };

        _qrServer.ReviewPayload = (kind, value, guest, ct) =>
        {
            var completed = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
            int dispatchState = 0;
            // Cancellation before dispatch closes the pending request. If the
            // review already started, wait for its cancellation-aware cleanup
            // before deleting the private incoming file.
            var registration = ct.Register(() =>
            {
                if (Interlocked.CompareExchange(ref dispatchState, 2, 0) == 0)
                    completed.TrySetCanceled(ct);
            });
            Dispatcher.UIThread.Post(async () =>
            {
                if (Interlocked.CompareExchange(ref dispatchState, 1, 0) != 0) return;
                try { completed.TrySetResult(await ReviewLanPayloadAsync(kind, value, guest, ct)); }
                catch (OperationCanceledException) { completed.TrySetCanceled(ct); }
                catch
                {
                    if (_qrServer.IsRunning) SetQrStatus(() => Localization.T("lan_handoff_failed"));
                    completed.TrySetResult(false);
                }
            });
            return AwaitReviewAsync(completed.Task, registration);
        };
        _qrServer.Ended += () => Dispatcher.UIThread.Post(() =>
        {
            if (!_qrServer.IsRunning) ResetQrPairing("lan_pairing_expired");
        });
        _remoteViewServer.Ended += () => Dispatcher.UIThread.Post(() =>
        {
            if (!_remoteViewServer.IsRunning) ResetRemoteView("lan_remote_expired");
        });

        _inputSync.SyncCommandReceived += cmd => Dispatcher.UIThread.Post(async () =>
        {
            if (!_cfg.InputSyncBroadcast || !_vm.AdbReady) return;
            if (cmd.StartsWith("tap:", StringComparison.Ordinal))
            {
                var parts = cmd.Split(':');
                if (parts.Length == 3 &&
                    double.TryParse(parts[1], System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var nx) &&
                    double.TryParse(parts[2], System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var ny) &&
                    _vm.Vnc.FrameWidth > 0 && _vm.Vnc.FrameHeight > 0)
                {
                    int tx = (int)Math.Round(nx * _vm.Vnc.FrameWidth);
                    int ty = (int)Math.Round(ny * _vm.Vnc.FrameHeight);
                    await AdbTcpClient.SendShellAsync(_cfg.AdbPort, $"input tap {tx} {ty}", 1500);
                }
            }
        });

        _hudTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _hudTimer.Tick += (_, _) => UpdatePerfHud();
        if (_cfg.ShowLivePerfHud) _hudTimer.Start();

        _gamepadBridge.StatusChanged += s => Dispatcher.UIThread.Post(() => PerfStatusText.Text = $"Gamepad: {s}");
        _audioFocus.CallFocusChanged += inCall => Dispatcher.UIThread.Post(() =>
            PerfStatusText.Text = inCall ? "Host call detected — VM media auto-muted." : "Host call ended — VM media volume restored.");
        _audioFocus.Start(() => _cfg.AdbPort, () => _vm.AdbReady);

        _logcatStreamer.Updated += () => Dispatcher.UIThread.Post(RefreshLiveLogcatUi);

        _resizeDebounceTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(550) };
        _resizeDebounceTimer.Tick += async (_, _) =>
        {
            _resizeDebounceTimer?.Stop();
            if (!_cfg.DynamicAutoResize || !_vm.AdbReady || !PanelDisplay.IsVisible) return;
            var b = VmDisplayHost.Bounds;
            if (b.Width < 200 || b.Height < 200) return;
            var (w, h, dpi) = DynamicDisplayResizer.ComputeTargetSize(b.Width, b.Height, RenderScaling);
            var msg = await DynamicDisplayResizer.ApplyAsync(_cfg.AdbPort, w, h, dpi);
            AppendLog(msg);
        };
        VmDisplayHost.SizeChanged += (_, _) =>
        {
            if (_cfg.DynamicAutoResize && _vm.AdbReady)
            {
                _resizeDebounceTimer?.Stop();
                _resizeDebounceTimer?.Start();
            }
            if (_isKeymapEditMode) RenderKeymapOverlayPins();
        };

        _watchdogTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(6) };
        _watchdogTimer.Tick += (_, _) =>
        {
            if (_vm.IsVncStale(TimeSpan.FromSeconds(30)))
            {
                if (!_watchdogDismissed) WatchdogAlertBanner.IsVisible = true;
            }
            else
            {
                _watchdogDismissed = false;
                WatchdogAlertBanner.IsVisible = false;
            }
        };
        _watchdogTimer.Start();

        _telemetryTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(5) };
        _telemetryTimer.Tick += async (_, _) =>
        {
            var freeMb = RamGuardAndRotationHelper.GetHostAvailableRamMb();
            RamGuardStatusText.Text = $"Host free RAM: {freeMb:F0} MB" + (freeMb < 1400 ? " · LOW (Auto-Guard active)" : " · OK");
            if (_vm.IsRunning && _cfg.EnableBalloonReclaim && freeMb < 1400 && (DateTime.UtcNow - _lastRamGuardUtc).TotalSeconds > 60)
            {
                _lastRamGuardUtc = DateTime.UtcNow;
                await _vm.ReclaimBalloonRamAsync(Math.Max(1024, _cfg.RamMb / 2));
                if (_vm.AdbReady)
                {
                    var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
                    await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{_cfg.AdbPort}", "shell", "pm", "trim-caches", "4G" });
                }
            }
            if (_vm.AdbReady && PanelStudio.IsVisible)
                await SampleTelemetryOnlyAsync();
        };
        _telemetryTimer.Start();

        KeyDown += (_, e) =>
        {
            if (e.Key == Key.K && e.KeyModifiers.HasFlag(KeyModifiers.Control))
            {
                e.Handled = true;
                OpenCommandPalette();
            }
            else if (e.Key == Key.Escape && CommandPaletteOverlay.IsVisible)
            {
                e.Handled = true;
                CommandPaletteOverlay.IsVisible = false;
            }
        };

        PopulateCatalogAppsList();
        ApplyLocalization();
        ApplyConfigToUi();
        ApplyToolbarPosition();
        ApplyPortableHostAutoTuneIfNeeded();
        SelectNav("Home");
        RefreshStorageStats();
        RefreshSetupChecklist();
        RefreshAppProfilesList();
        RefreshNamedSnapshotsList();
        _isInitializing = false;

        if (!_cfg.SetupCompleted)
        {
            var (isReadOnly, _) = ConfigStore.CheckPortableWritability();
            var preferPortable = !isReadOnly && (ConfigStore.IsPortableFlagPresent || _cfg.InstallMode == "portable");
            WizPortableRadio.IsChecked = preferPortable;
            WizInstalledRadio.IsChecked = !preferPortable;
            UpdateWizardReadOnlyBanner();
            WizAutoTelosCheck.IsChecked = _cfg.AutoUpdateTelos;
            WizAutoAndroidCheck.IsChecked = _cfg.AutoUpdateAndroid;
            WizardOverlay.IsVisible = true;
        }
        else
        {
            Opened += async (_, _) =>
            {
                _ = RunAutoUpdateChecksIfEnabledAsync();
                _ = InputAutomation.RunScheduledBackupIfDueAsync(_cfg);
                bool hasCliTask = !string.IsNullOrEmpty(_startupPackage) || !string.IsNullOrEmpty(_startupInstallApk) || !string.IsNullOrEmpty(_startupOpenUri);
                if (hasCliTask && !_startupLaunchHandled)
                {
                    if (_vm.IsRunning && _vm.AdbReady)
                    {
                        _startupLaunchHandled = true;
                        if (!string.IsNullOrEmpty(_startupInstallApk))
                            await _vm.PushFileToAndroidAsync(_cfg, _startupInstallApk);
                        else if (!string.IsNullOrEmpty(_startupOpenUri))
                            AppendLog(await GuestPowerTools.OpenUriOnGuestAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, _startupOpenUri));
                        else if (!string.IsNullOrEmpty(_startupPackage))
                            await _vm.LaunchGuestAppAsync(_cfg, _startupPackage, _startupWindowed ?? _cfg.WindowedAppMode);
                    }
                    else if (!_vm.IsRunning)
                    {
                        StartStop_Click(this, new RoutedEventArgs());
                    }
                }
            };
        }
    }

    private void SetupSystemTray()
    {
        try
        {
            var menu = new NativeMenu();
            var openItem = new NativeMenuItem("Show Telos Android VM");
            openItem.Click += (_, _) => { Show(); WindowState = WindowState.Normal; _vm.SetIdleMode(false); if (_cfg.EnableBalloonReclaim && _vm.IsRunning) _ = _vm.ReclaimBalloonRamAsync(_cfg.RamMb); Activate(); };
            var displayItem = new NativeMenuItem("Open Live Display");
            displayItem.Click += (_, _) => { Show(); WindowState = WindowState.Normal; _vm.SetIdleMode(false); if (_cfg.EnableBalloonReclaim && _vm.IsRunning) _ = _vm.ReclaimBalloonRamAsync(_cfg.RamMb); SelectNav("Display"); Activate(); };
            var ecoItem = new NativeMenuItem("Pause / Resume VM (Eco)");
            ecoItem.Click += async (_, _) => { if (_vm.IsRunning) await _vm.PauseOrResumeAsync(); };
            var quitItem = new NativeMenuItem("Stop VM & Quit");
            quitItem.Click += async (_, _) =>
            {
                try
                {
                    if ((_vm.IsRunning || _vm.IsTransitioning) && !await StopWithConfirmationAsync()) return;
                    _allowCloseExit = true;
                    Close();
                }
                catch (Exception ex) { AppendLog(ex.Message); }
            };
            menu.Items.Add(openItem);
            menu.Items.Add(displayItem);
            menu.Items.Add(ecoItem);
            menu.Items.Add(new NativeMenuItemSeparator());
            menu.Items.Add(quitItem);

            var png = Path.Combine(ConfigStore.AppBaseDir, "telos.png");
            _trayIcon = new TrayIcon
            {
                ToolTipText = $"Telos Android VM ({_cfg.ActiveInstanceName})",
                Menu = menu,
                IsVisible = true
            };
            if (File.Exists(png)) _trayIcon.Icon = new WindowIcon(png);
            _trayIcon.Clicked += (_, _) => { Show(); WindowState = WindowState.Normal; _vm.SetIdleMode(false); Activate(); };
        }
        catch { }
    }

    private void PopulateLanguageCombos()
    {
        SettingsLangCombo.Items.Clear();
        WizLangCombo.Items.Clear();
        int selectedIdx = 0;
        for (int i = 0; i < Localization.SupportedLanguages.Count; i++)
        {
            var opt = Localization.SupportedLanguages[i];
            SettingsLangCombo.Items.Add(new ComboBoxItem { Content = opt.Label, Tag = opt.Code });
            WizLangCombo.Items.Add(new ComboBoxItem { Content = opt.Label, Tag = opt.Code });
            if (string.Equals(opt.Code, _cfg.Language, StringComparison.OrdinalIgnoreCase))
                selectedIdx = i;
        }
        SettingsLangCombo.SelectedIndex = selectedIdx;
        WizLangCombo.SelectedIndex = selectedIdx;
    }

    private void ApplyLocalization()
    {
        Title = Localization.T("app_title");
        QrHandoffTitle.Text = Localization.T("lan_qr_title");
        QrHandoffHint.Text = Localization.T("lan_qr_web_notice");
        BtnToggleQrServer.Content = Localization.T(_qrServer.IsRunning ? "lan_stop_qr" : "lan_start_qr");
        BtnCopyQrUrl.Content = Localization.T("lan_copy_url");
        RemoteViewTitle.Text = Localization.T("lan_remote_title");
        RemoteViewHint.Text = Localization.T("lan_remote_notice") + " " + Localization.T("lan_remote_notice_suffix");
        BtnToggleRemoteView.Content = Localization.T(_remoteViewServer.IsRunning ? "lan_stop_remote" : "lan_start_remote");
        BtnCopyRemoteViewUrl.Content = Localization.T("lan_copy_url");
        QrPairingStatusText.Text = _qrStatusText();
        RemoteViewUrlText.Text = _remoteStatusText();

        NavHomeBtn.Content = Localization.T("nav_home");
        NavDisplayBtn.Content = Localization.T("nav_display");
        NavUpdatesBtn.Content = Localization.T("nav_updates");
        NavStorageBtn.Content = Localization.T("nav_storage");
        NavAdvancedBtn.Content = Localization.T("nav_advanced");
        NavStudioBtn.Content = Localization.T("nav_studio");
        StudioTitleText.Text = Localization.T("studio_title");
        StudioSubText.Text = Localization.T("studio_sub");
        StudioFastSharedCheck.Content = new TextBlock { Text = Localization.T("p5_fast"), TextWrapping = Avalonia.Media.TextWrapping.Wrap };
        StudioNotifCheck.Content = new TextBlock { Text = Localization.T("p5_notif"), TextWrapping = Avalonia.Media.TextWrapping.Wrap };
        StudioClipCheck.Content = new TextBlock { Text = Localization.T("p5_manual"), TextWrapping = Avalonia.Media.TextWrapping.Wrap };
        StudioShareBridgeCheck.Content = new TextBlock { Text = Localization.T("p5_bridge"), TextWrapping = Avalonia.Media.TextWrapping.Wrap };
        StudioSharingWarningText.Text = Localization.T("p5_warning");
        BtnPushClipboard.Content = Localization.T("p5_type_btn");
        StudioBiClipCheck.Content = new TextBlock { Text = Localization.T("p5_receive"), TextWrapping = Avalonia.Media.TextWrapping.Wrap };
        UpdateSharingReviewUi();
        TbRecordBtn.Content = _vm.IsRecording ? "Stop REC" : Localization.T("tb_record");
        NavModeBtn.Content = Localization.T("nav_mode");
        NavSettingsBtn.Content = Localization.T("nav_settings");

        HomeTitleText.Text = Localization.T("app_title");
        HomeSubtitleText.Text = Localization.T("home_subtitle");
        BtnHomeShared.Content = Localization.T("btn_open_shared");
        OpenDisplayBtn.Content = Localization.T("btn_open_display");
        VaultPwdLabelText.Text = Localization.T("vault_pwd_label");
        HomeVaultPassword.Watermark = Localization.T("vault_pwd_hint");
        HomeRememberPwdCheck.Content = $"{Localization.T("remember_in")} ({SecretStore.BackendName})";
        WizRememberPwdCheck.Content = $"{Localization.T("remember_in")} ({SecretStore.BackendName})";

        CardTelosTitle.Text = Localization.T("card_telos_ver");
        CardAndroidTitle.Text = Localization.T("card_android_os");
        CardStorageTitle.Text = Localization.T("card_storage");
        CardModeTitle.Text = Localization.T("card_mode_arch");

        SetupGuideTitleText.Text = Localization.T("setup_guide_title");
        SetupGuideSubText.Text = Localization.T("setup_guide_sub");
        AutoSetupStartBtn.Content = Localization.T("btn_auto_setup_start");
        StepVaultLabel.Text = Localization.T("step_vault_label");
        StepImageLabel.Text = Localization.T("step_image_label");
        StepBootLabel.Text = Localization.T("step_boot_label");
        StepTelosLabel.Text = Localization.T("step_telos_label");
        QuickDownloadAndroidBtn.Content = Localization.T("btn_download_android");
        HomeBootDiskOnlyCheck.Content = Localization.T("btn_boot_disk_only");
        BootModeTipText.Text = Localization.T("boot_mode_tip");

        DropTitleText.Text = Localization.T("drop_title");
        DropSubText.Text = Localization.T("drop_sub");
        ActivityTitleText.Text = Localization.T("activity_title");
        BtnClearLog.Content = Localization.T("btn_clear");

        DisplayEmptyTitleText.Text = Localization.T("display_empty_title");
        DisplayEmptySubText.Text = Localization.T("display_empty_sub");
        DisplayStartBtn.Content = Localization.T("btn_start_vm");
        DisplayHelperBannerText.Text = Localization.T("display_helper_banner");

        TbBackDashBtn.Content = Localization.T("tb_back_dash");
        TbRestartBtn.Content = Localization.T("tb_restart");
        TbCadBtn.Content = Localization.T("tb_cad");
        TbBackBtn.Content = $"◀ {Localization.T("tb_back")}";
        TbHomeBtn.Content = $"● {Localization.T("tb_home")}";
        TbRecentsBtn.Content = $"■ {Localization.T("tb_recents")}";
        TbRotateBtn.Content = Localization.T("tb_rotate");
        TbSnapSaveBtn.Content = Localization.T("tb_snap_save");
        TbSnapLoadBtn.Content = Localization.T("tb_snap_load");
        TbApkBtn.Content = Localization.T("tb_apk");
        TbSharedBtn.Content = Localization.T("tb_shared");
        TbShotBtn.Content = Localization.T("tb_shot");
        TbScrcpyBtn.Content = Localization.T("tb_scrcpy");
        TbSettingsBtn.Content = Localization.T("tb_settings");
        TbFullscreenBtn.Content = _isFullscreen ? Localization.T("tb_exit_fs") : Localization.T("tb_fullscreen");

        UpdatesTitleText.Text = Localization.T("updates_title");
        UpdatesSubText.Text = Localization.T("updates_sub");
        BtnCheckAllUpdates.Content = Localization.T("btn_check_all");
        PolicyTitleText.Text = Localization.T("policy_title");
        AutoUpdateTelosCheck.Content = Localization.T("policy_telos");
        AutoUpdateAndroidCheck.Content = Localization.T("image_check_on_start");
        BtnCheckTelos.Content = Localization.T("btn_check_telos");
        InstallTelosBtn.Content = Localization.T("btn_update_telos");
        BtnCheckAndroid.Content = Localization.T("btn_check_android");
        InstallAndroidBtn.Content = Localization.T("btn_upgrade_android");
        BtnRollbackAndroid.Content = Localization.T("btn_rollback");
        ChannelLabelText.Text = Localization.T("channel_label");
        BtnPickCustomImage.Content = Localization.T("btn_pick_image");
        ArchiveImageNotice.Text = Localization.T("archive_image_notice");
        CustomImageDigestBox.Watermark = Localization.T("custom_image_digest");
        CustomImageTrustText.Text = Localization.T("custom_image_trust");

        StorageTitleText.Text = Localization.T("storage_title");
        StorageSubText.Text = Localization.T("storage_sub");
        BtnRefreshStorage.Content = Localization.T("btn_refresh");
        ResizeTitleText.Text = Localization.T("resize_title");
        TargetGbLabelText.Text = Localization.T("target_gb");
        GrowDiskBtn.Content = Localization.T("btn_grow");
        CompactDiskBtn.Content = Localization.T("btn_compact");
        BtnBackupVault.Content = Localization.T("btn_backup");

        ModeTitleText.Text = Localization.T("mode_title");
        ShortcutsTitleText.Text = Localization.T("shortcuts_title");
        ModeDesktopShortcutCheck.Content = Localization.T("chk_desktop_shortcut");
        ModeAppMenuShortcutCheck.Content = Localization.T("chk_menu_shortcut");
        BtnInstallShortcuts.Content = Localization.T("btn_install_shortcuts");
        BtnRemoveShortcuts.Content = Localization.T("btn_remove_shortcuts");
        BtnRerunWizard.Content = Localization.T("btn_rerun_wizard");
        ModeDetailsTitleText.Text = Localization.T("mode_details_title");

        SettingsTitleText.Text = Localization.T("settings_title");
        LblLanguageText.Text = Localization.T("lbl_language");
        LblFsBarPosText.Text = Localization.T("lbl_fs_bar_pos");
        if (SettingsFsPosCombo.Items.Count >= 2)
        {
            if (SettingsFsPosCombo.Items[0] is ComboBoxItem b0) b0.Content = Localization.T("pos_bottom");
            if (SettingsFsPosCombo.Items[1] is ComboBoxItem b1) b1.Content = Localization.T("pos_top");
        }
        SettingsFsAutoHideCheck.Content = Localization.T("chk_fs_autohide");
        SettingsAutoDisplayCheck.Content = Localization.T("chk_open_display");
        SettingsBootDiskOnlyCheck.Content = Localization.T("chk_boot_disk");
        LblRamText.Text = Localization.T("lbl_ram");
        LblCpuText.Text = Localization.T("lbl_cpu");
        LblAdbPortText.Text = Localization.T("lbl_adb_port");
        LblVncPortText.Text = Localization.T("lbl_vnc_port");
        LblMonPortText.Text = Localization.T("lbl_mon_port");
        SettingsMonPortBox.IsEnabled = false;
        LblSharedFolderText.Text = Localization.T("lbl_shared_folder");
        BtnSettingsOpenShared.Content = Localization.T("btn_open");
        BtnSaveSettings.Content = Localization.T("btn_save_settings");

        WizWelcomeText.Text = Localization.T("wiz_welcome");
        WizStep1Text.Text = Localization.T("wiz_step1");
        WizPortableRadio.Content = Localization.T("wiz_portable");
        WizInstalledRadio.Content = Localization.T("wiz_installed");
        WizDesktopIconCheck.Content = Localization.T("chk_desktop_shortcut");
        WizAppMenuIconCheck.Content = Localization.T("chk_menu_shortcut");
        WizStep2Text.Text = Localization.T("wiz_step2");
        WizGrowsHintText.Text = Localization.T("wiz_grows_hint");
        WizEncryptCheck.Content = Localization.T("wiz_encrypt");
        WizPasswordBox.Watermark = Localization.T("wiz_pwd_hint");
        WizStep3Text.Text = Localization.T("wiz_step3");
        WizAutoTelosCheck.Content = Localization.T("wiz_auto_telos");
        WizAutoAndroidCheck.Content = Localization.T("image_check_on_start");
        WizStepVariantText.Text = Localization.T("wiz_step_variant");
        WizAutoHintText.Text = Localization.T("wiz_auto_hint");
        WizFinishBtn.Content = Localization.T("wiz_finish");

        AdvTitleText.Text = Localization.T("adv_title");
        AdvSubText.Text = Localization.T("adv_sub");
        PrereqTitleText.Text = Localization.T("prereq_title");
        BtnScanPrereq.Content = Localization.T("btn_scan_prereq");
        BtnInstallPrereq.Content = Localization.T("btn_install_prereq");
        QuickPrereqBtn.Content = Localization.T("btn_install_prereq");
        PrebuiltTitleText.Text = Localization.T("prebuilt_title");
        PrebuiltSubText.Text = Localization.T("prebuilt_sub");
        BtnImportBase.Content = Localization.T("btn_import_base");
        BtnExportBase.Content = Localization.T("btn_export_base");
        BtnCheckBase.Content = Localization.T("btn_check_base");
        VariantTitleText.Text = Localization.T("variant_title");
        MicroGTitleText.Text = Localization.T("microg_title");
        AdvEnableMicroGCheck.Content = Localization.T("chk_enable_microg");
        AdvAutoUpdateMicroGCheck.Content = Localization.T("chk_autoupdate_microg");
        BtnUpdateMicroG.Content = Localization.T("btn_update_microg");
        RootTitleText.Text = Localization.T("root_title");
        AdvEnableRootCheck.Content = Localization.T("chk_enable_root");
        AdvAutoUpdateRootCheck.Content = Localization.T("chk_autoupdate_root");
        BtnUpdateRoot.Content = Localization.T("btn_update_root");
        RootNoteText.Text = Localization.T("root_note");

        AppsTitleText.Text = Localization.T("apps_title");
        AppsSubText.Text = Localization.T("apps_sub");
        AdvEnableHostAppLinksCheck.Content = Localization.T("chk_host_app_links");
        AdvWindowedModeCheck.Content = Localization.T("chk_windowed_mode");
        LblIconPriorityText.Text = Localization.T("lbl_icon_priority");
        if (AdvIconPriorityCombo.Items.Count >= 3)
        {
            if (AdvIconPriorityCombo.Items[0] is ComboBoxItem ip0) ip0.Content = Localization.T("icon_prio_telos");
            if (AdvIconPriorityCombo.Items[1] is ComboBoxItem ip1) ip1.Content = Localization.T("icon_prio_pack");
            if (AdvIconPriorityCombo.Items[2] is ComboBoxItem ip2) ip2.Content = Localization.T("icon_prio_default");
        }
        BtnPickIconPack.Content = Localization.T("btn_pick_iconpack");
        BtnClearIconPack.Content = Localization.T("btn_clear_iconpack");
        BtnSyncApps.Content = Localization.T("btn_sync_apps");
        BtnShowLinks.Content = Localization.T("btn_show_links");
        BtnHideLinks.Content = Localization.T("btn_hide_links");
        BtnLaunchWindowed.Content = Localization.T("btn_launch_windowed");

        UsbTitleText.Text = Localization.T("usb_title");
        UsbPlatformNoteText.Text = UsbPassthroughManager.PlatformNote();
        BtnScanUsb.Content = Localization.T("btn_scan_usb");
        BtnToggleUsb.Content = Localization.T("btn_toggle_usb");
        BtnProbeCam.Content = Localization.T("btn_probe_cam");

        PerfTitleText.Text = Localization.T("perf_title");
        LblPerfProfileText.Text = Localization.T("lbl_perf_profile");
        if (AdvPerfProfileCombo.Items.Count >= 3)
        {
            if (AdvPerfProfileCombo.Items[0] is ComboBoxItem pp0) pp0.Content = Localization.T("perf_balanced");
            if (AdvPerfProfileCombo.Items[1] is ComboBoxItem pp1) pp1.Content = Localization.T("perf_gaming");
            if (AdvPerfProfileCombo.Items[2] is ComboBoxItem pp2) pp2.Content = Localization.T("perf_lowram");
        }
        AdvEnableAudioCheck.Content = Localization.T("chk_enable_audio");
        AdvEnableGpuCheck.Content = Localization.T("chk_enable_gpu");
        GpuBackendTitleText.Text = GpuText.T(GpuId.BackendTitle);
        foreach (var item in StudioGpuCombo.Items.OfType<ComboBoxItem>())
        {
            item.Content = item.Tag switch
            {
                "auto" => GpuText.T(GpuId.AutoMode),
                "virtio-2d" => GpuText.T(GpuId.TwoDMode),
                "virgl" => GpuText.T(GpuId.VirglMode),
                "venus" => GpuText.T(GpuId.VenusMode),
                _ => item.Content
            };
        }
        BtnApplyTweaks.Content = Localization.T("btn_apply_tweaks");

        UpdateVariantComboLabels(AdvVariantCombo);
        UpdateVariantComboLabels(WizVariantCombo);

        GuestNetworkModeTitleText.Text = NetText.T(NetId.ModeTitle);
        GuestNetworkIsolationNoteText.Text = NetText.T(NetId.IsolationNote);
        GuestNetworkVpnNoteText.Text = NetText.T(NetId.VpnNote);
        GuestNetworkSandboxNoteText.Text = NetText.T(NetId.SandboxNote);
        BtnToggleNetBlock.Content = NetText.T(NetId.BackgroundButton);
        foreach (var item in NetThrottleCombo.Items.OfType<ComboBoxItem>())
        {
            if (item.Tag is string profile)
                item.Content = GuestNetworkPolicy.Describe(GuestNetworkPolicy.Resolve(profile, legacyIsolation: false));
        }
        // Keep the result of an already performed action rather than replacing it with a generic description.
        var newDefaultStatus = NetText.T(NetId.BackgroundDefault);
        if (string.IsNullOrEmpty(NetRuleStatusText.Text) || NetRuleStatusText.Text == _networkDefaultStatus)
            NetRuleStatusText.Text = newDefaultStatus;
        _networkDefaultStatus = newDefaultStatus;
        if (_hostUsbDevices.Count > 0) RenderUsbDevicesList();

        UpdateVmStatusUi(_vm.IsRunning);
        RefreshSetupChecklist();
    }

    private static void UpdateVariantComboLabels(ComboBox combo)
    {
        if (combo.Items.Count < 3) return;
        if (combo.Items[0] is ComboBoxItem i0) i0.Content = Localization.T("variant_foss");
        if (combo.Items[1] is ComboBoxItem i1) i1.Content = Localization.T("variant_gapps");
        if (combo.Items[2] is ComboBoxItem i2) i2.Content = Localization.T("variant_microg");
    }

    private void LoadBrandIcons()
    {
        try
        {
            var png = Path.Combine(ConfigStore.AppBaseDir, "telos.png");
            var ico = Path.Combine(ConfigStore.AppBaseDir, "telos.ico");
            var path = File.Exists(png) ? png : (File.Exists(ico) ? ico : null);
            if (path != null)
            {
                var bmp = new Bitmap(path);
                BrandIconImage.Source = bmp;
                WizardIconImage.Source = bmp;
                Icon = new WindowIcon(path);
            }
        }
        catch { }
    }

    private void ApplyConfigToUi()
    {
        var savedPwd = SecretStore.Load(_cfg.StoredSecretRef);
        if (!string.IsNullOrEmpty(savedPwd))
        {
            HomeVaultPassword.Text = savedPwd;
            HomeRememberPwdCheck.IsChecked = true;
        }

        HomeModeText.Text = Capitalize(_cfg.InstallMode);
        HomeTelosVerText.Text = !_cfg.CurrentTelosVersionConfirmed ? "Not confirmed"
            : _cfg.CurrentTelosVersion == "0.0.0" ? "Not installed" : $"v{_cfg.CurrentTelosVersion}";
        HomeAndroidVerText.Text = SystemImageStatus(includeName: false);
        ToolTip.SetTip(HomeAndroidVerText, SystemImageStatus(includeName: true));
        HomeTelosAutoText.Text = _cfg.AutoUpdateTelos ? Localization.T("auto_update_on") : Localization.T("auto_update_off");
        HomeTelosAutoText.Foreground = SolidColorBrush.Parse(_cfg.AutoUpdateTelos ? "#10B981" : "#9CA3AF");
        HomeAndroidAutoText.Text = Localization.T("image_archive_no_updates");
        HomeAndroidAutoText.Foreground = SolidColorBrush.Parse("#F59E0B");
        HomeStorageEncText.Text = _cfg.VaultEncrypted ? "LUKS AES-256" : "Standard qcow2";
        HomeBootDiskOnlyCheck.IsChecked = _cfg.BootFromInstalledDiskOnly;

        AutoUpdateTelosCheck.IsChecked = _cfg.AutoUpdateTelos;
        AutoUpdateAndroidCheck.IsChecked = _cfg.AutoUpdateAndroid;
        AndroidChannelCombo.SelectedIndex = _cfg.AndroidChannel == "beta" ? 1 : 0;

        TelosUpdateStatusText.Text = $"Installed: {HomeTelosVerText.Text}";
        AndroidUpdateStatusText.Text = SystemImageStatus(includeName: true);

        SettingsRamBox.Text = _cfg.RamMb.ToString();
        SettingsCpuBox.Text = _cfg.CpuCores.ToString();
        SettingsAdbPortBox.Text = _cfg.AdbPort.ToString();
        SettingsVncPortBox.Text = _cfg.VncPort.ToString();
        SettingsMonPortBox.Text = "—";
        SettingsSharedFolderBox.Text = _cfg.SharedFolderPath;
        SettingsFsPosCombo.SelectedIndex = string.Equals(_cfg.FullscreenToolbarPosition, "top", StringComparison.OrdinalIgnoreCase) ? 1 : 0;
        SettingsFsAutoHideCheck.IsChecked = _cfg.FullscreenToolbarAutoHide;
        SettingsAutoDisplayCheck.IsChecked = _cfg.AutoSwitchToDisplayOnStart;
        SettingsBootDiskOnlyCheck.IsChecked = _cfg.BootFromInstalledDiskOnly;

        ModeDesktopShortcutCheck.IsChecked = _cfg.CreateDesktopShortcut;
        ModeAppMenuShortcutCheck.IsChecked = _cfg.CreateAppMenuShortcut;
        ModeDetailsText.Text =
            $"Platform: {PlatformInfo.DisplayBadge} ({PlatformInfo.HostRid})\n" +
            $"Language: {_cfg.Language} (active: {Localization.CurrentCode})\n" +
            $"Android Edition: {_cfg.AndroidVariant.ToUpperInvariant()} · microG={_cfg.EnableMicroG} · Root={_cfg.EnableRoot} ({_cfg.RootProvider})\n" +
            $"Mode: {Capitalize(_cfg.InstallMode)}\n" +
            $"App Directory: {ConfigStore.AppBaseDir}\n" +
            $"Data & Vault Root: {ConfigStore.ResolveDataRoot(_cfg)}\n" +
            $"Shared Folder Bridge: {_cfg.SharedFolderPath}";

        var (modeRo, modeRoReason) = ConfigStore.CheckPortableWritability();
        bool activePortable = string.Equals(_cfg.InstallMode, "portable", StringComparison.OrdinalIgnoreCase);
        ModeReadOnlyBanner.IsVisible = modeRo && activePortable;
        ModeReadOnlyText.Text = modeRoReason;

        var runningVer = UpdateEngine.GetRunningAppVersion();
        if (_pendingTelosUpdate == null)
            DesktopUpdateStatusText.Text = runningVer == "0.0.0"
                ? "Desktop VM: click 'Check Telos' to check for installer updates."
                : $"Desktop VM: v{runningVer} installed.";

        SyncComboTag(AdvVariantCombo, _cfg.AndroidVariant);
        SyncComboTag(WizVariantCombo, _cfg.AndroidVariant);
        AdvEnableMicroGCheck.IsChecked = _cfg.EnableMicroG;
        AdvAutoUpdateMicroGCheck.IsChecked = _cfg.AutoUpdateMicroG;
        MicroGStatusText.Text = $"Installed: {_cfg.CurrentMicroGVersion}";
        AdvEnableRootCheck.IsChecked = _cfg.EnableRoot;
        AdvAutoUpdateRootCheck.IsChecked = _cfg.AutoUpdateRoot;
        SyncComboTag(AdvRootProviderCombo, _cfg.RootProvider);
        RootStatusText.Text = $"Installed: {_cfg.CurrentRootVersion} ({_cfg.RootProvider})";

        AdvEnableHostAppLinksCheck.IsChecked = _cfg.EnableHostAppShortcuts;
        AdvWindowedModeCheck.IsChecked = _cfg.WindowedAppMode;
        SyncComboTag(AdvIconPriorityCombo, _cfg.IconPriority);
        IconPackPathText.Text = string.IsNullOrWhiteSpace(_cfg.HostIconPackPath)
            ? "Host Icon Pack: None (using Telos exports + APK default icons)"
            : $"Host Icon Pack: {_cfg.HostIconPackPath}";
        AdvPerfProfileCombo.SelectedIndex = _cfg.PerformanceProfile switch
        {
            "balanced" => 0,
            "low-ram" => 2,
            _ => 1
        };
        AdvEnableAudioCheck.IsChecked = _cfg.EnableAudio;
        AdvEnableGpuCheck.IsChecked = _cfg.EnableGpuAcceleration;
        RefreshHostAppLinksCount();

        StudioDisplayPresetCombo.Items.Clear();
        foreach (var dp in GuestPowerTools.DisplayPresets)
            StudioDisplayPresetCombo.Items.Add(new ComboBoxItem { Content = dp.Label, Tag = dp });
        StudioDisplayPresetCombo.SelectedIndex = 0;

        StudioSpoofCombo.Items.Clear();
        foreach (var sp in GuestPowerTools.SpoofProfiles)
            StudioSpoofCombo.Items.Add(new ComboBoxItem { Content = sp.Label, Tag = sp.Id });
        SyncComboTag(StudioSpoofCombo, _cfg.DeviceSpoofProfile);

        SyncComboTag(StudioGpuCombo, _cfg.GpuBackend);
        SyncComboTag(StudioAudioCombo, _cfg.AudioBackend);
        SyncComboTag(StudioDnsCombo, _cfg.PrivateDnsMode);
        SyncComboTag(StudioRefreshCombo, _cfg.DisplayRefreshHz.ToString());
        SyncComboTag(StudioBackupCombo, _cfg.AutoBackupIntervalHours.ToString());
        StudioCustomDnsBox.Text = _cfg.CustomPrivateDnsHost;
        StudioMicCheck.IsChecked = _cfg.EnableMicPassthrough;
        StudioFastSharedCheck.IsChecked = IsSharingConfirmed(_cfg.UseFastSharedFolder, _cfg.FastSharedFolderConsent);
        StudioMinToTrayCheck.IsChecked = _cfg.MinimizeToTrayOnClose;
        StudioEcoModeCheck.IsChecked = _cfg.EcoModeEnabled;
        StudioNotifCheck.IsChecked = IsSharingConfirmed(_cfg.EnableNotificationForwarding, _cfg.NotificationForwardingConsent);
        StudioClipCheck.IsChecked = IsSharingConfirmed(_cfg.EnableClipboardSync, _cfg.ClipboardSendConsent);
        StudioShareBridgeCheck.IsChecked = IsSharingConfirmed(_cfg.EnableSharedBridge, _cfg.SharedBridgeConsent);
        UpdateSharingReviewUi();
        StudioKeymapperCheck.IsChecked = _cfg.EnableKeymapper;
        HomePortableAutoTuneCheck.IsChecked = _cfg.PortableAutoTune;
        StudioWarmBootCheck.IsChecked = _cfg.WarmBootEnabled; // show retained legacy preference only
        StudioWarmBootCheck.IsEnabled = false;
        StudioWarmBootCheck.Content = Localization.T("warm_snapshot_unavailable");
        ToolTip.SetTip(StudioWarmBootCheck, Localization.T("ram_snapshot_unavailable"));
        StudioIncognitoCheck.IsChecked = _cfg.IncognitoMode;
        StudioLaptopAutoPilotCheck.IsChecked = _cfg.LaptopAutoPilot;
        StudioAppAutoProfileCheck.IsChecked = _cfg.EnableAppAutoProfiles;
        StudioSafetySnapCheck.IsChecked = _cfg.AutoSafetySnapshotBeforeUpdate;
        StudioSafetySnapCheck.IsEnabled = false;
        StudioSafetySnapCheck.Content = Localization.T("safety_snapshot_unavailable");
        ToolTip.SetTip(StudioSafetySnapCheck, Localization.T("preupdate_snapshot_skipped"));
        StudioZlibCheck.IsChecked = _cfg.EnableVncZlib;
        StudioMemfdCheck.IsChecked = _cfg.EnableZeroCopyMemfd;
        StudioTrimOnStopCheck.IsChecked = _cfg.AutoGuestTrimOnStop;
        StudioBiClipCheck.IsChecked = IsSharingConfirmed(_cfg.AutoBidirectionalClipboard, _cfg.ClipboardReceiveConsent);
        StudioBalloonCheck.IsChecked = _cfg.EnableBalloonReclaim;
        StudioInputSyncCheck.IsChecked = _cfg.InputSyncBroadcast;
        DisplayPerfHud.IsVisible = _cfg.ShowLivePerfHud;
        RefreshGuestNetworkUi();
        var pwr = LaptopAutoPilot.Probe();
        ProPowerStatusText.Text = $"Power: {pwr.Detail}  ·  Panic Lock hotkey: Ctrl+Alt+Shift+L";

        if (_cfg.InputSyncBroadcast)
            _inputSync.Start(Math.Max(0, (_cfg.AdbPort - 5557) / 10));
        else
            _inputSync.Stop();

        PerfAutoResizeCheck.IsChecked = _cfg.DynamicAutoResize;
        PerfAutoMuteCallCheck.IsChecked = _cfg.AutoMuteOnHostCall;
        PerfGamepadBridgeCheck.IsChecked = _cfg.GamepadBridgeEnabled;
        ProxyHostPortBox.Text = _cfg.GuestHttpProxy;
        SyncComboTag(PerfScaleQualityCombo, _cfg.VncScaleQuality);
        ApplyScaleQuality(_cfg.VncScaleQuality);
        TbPrivacyShutterBtn.Content = _cfg.PrivacyShutterActive ? "Cam/Mic: OFF" : "Cam/Mic: ON";
        _audioFocus.Enabled = _cfg.AutoMuteOnHostCall;
        if (_cfg.GamepadBridgeEnabled && _vm.AdbReady)
            _gamepadBridge.Start(_cfg.AdbPort);
        else if (!_cfg.GamepadBridgeEnabled)
            _gamepadBridge.Stop();

        UpdateVmStatusUi(_vm.IsRunning);
        RefreshSetupChecklist();
        RefreshPrereqStatus();
    }

    private string SystemImageStatus(bool includeName)
    {
        if (_cfg.BootFromInstalledDiskOnly) return Localization.T("image_disk_only");
        if (!string.IsNullOrWhiteSpace(_cfg.CustomAndroidImagePath))
        {
            string key = !File.Exists(_cfg.CustomAndroidImagePath) ? "image_missing" :
                !VmImagePolicy.HasCustomReceipt(_cfg) ? "custom_image_reselect" :
                _cfg.CustomAndroidExpectedSha256 == null ? "custom_image_local" : "custom_image_expected";
            return (includeName ? Path.GetFileName(_cfg.CustomAndroidImagePath) + " — " : "") + Localization.T(key);
        }
        return Localization.T(File.Exists(_vm.GetSystemImagePath(_cfg)) ? "image_present_pending" : "image_missing");
    }

    private static string ImageFailure(Exception error) => error is VmImagePolicy.ImagePolicyException policy
        ? Localization.T(policy.Key)
        : Localization.T("image_operation_failed") + " (" + error.GetType().Name + ")";

    private void RefreshSetupChecklist()
    {
        var vaultOk = File.Exists(StorageEngine.GetDiskPath(_cfg));
        var imgOk = _vm.HasSystemImage(_cfg) || _cfg.BootFromInstalledDiskOnly;
        var apkOk = _vm.FindLocalTelosApk(_cfg) != null;

        StepVaultStatus.Text = vaultOk ? $"✓ {Localization.T("step_ready")}" : Localization.T("step_missing");
        StepVaultStatus.Foreground = SolidColorBrush.Parse(vaultOk ? "#10B981" : "#F59E0B");

        StepImageStatus.Text = SystemImageStatus(includeName: false);
        StepImageStatus.Foreground = SolidColorBrush.Parse(_cfg.BootFromInstalledDiskOnly ? "#9CA3AF" : "#F59E0B");

        StepBootStatus.Text = _cfg.BootFromInstalledDiskOnly ? "✓ Disk Only" : "ISO + Built-in Screen";
        StepBootStatus.Foreground = SolidColorBrush.Parse(_cfg.BootFromInstalledDiskOnly ? "#10B981" : "#38BDF8");

        StepTelosStatus.Text = apkOk ? "Cached APK · verified again before installation"
            : _cfg.AutoUpdateTelos ? Localization.T("step_auto_on_start") : "Automatic update disabled";
        StepTelosStatus.Foreground = SolidColorBrush.Parse(apkOk ? "#10B981" : "#38BDF8");

        QuickDownloadAndroidBtn.IsVisible = !imgOk;
    }

    private void RefreshPrereqStatus()
    {
        try
        {
            var report = PrereqManager.Probe();
            var lines = report.Items.Select(i => $"{(i.Found ? "[✓]" : "[!]")} {i.Name}: {i.Detail}");
            PrereqListText.Text = string.Join(Environment.NewLine, lines);
            PrereqCmdText.Text = string.IsNullOrEmpty(report.HypervisorHint)
                ? $"({report.PackageManagerLabel}) {report.SuggestedInstallCommand}"
                : $"({report.PackageManagerLabel}) {report.SuggestedInstallCommand}{Environment.NewLine}Hypervisor: {report.HypervisorHint}";

            var showWarn = !report.AllCoreReady || !report.HardwareAccelReady;
            QuickPrereqBtn.IsVisible = !report.AllCoreReady;
            HomePrereqHintText.IsVisible = showWarn;
            DisplayBackendBanner.IsVisible = showWarn;
            DisplayInstallBackendBtn.IsVisible = !report.AllCoreReady;

            if (showWarn)
            {
                var hintParts = new List<string>();
                if (!string.IsNullOrEmpty(report.MissingSummary)) hintParts.Add(report.MissingSummary);
                if (!string.IsNullOrEmpty(report.HypervisorHint)) hintParts.Add(report.HypervisorHint);
                var msg = string.Join(" — ", hintParts);
                HomePrereqHintText.Text = msg;
                DisplayBackendBannerTitle.Text = !report.AllCoreReady
                    ? $"Missing VM Backend ({report.PackageManagerLabel})"
                    : $"Hardware Hypervisor ({report.HardwareAccelName}) Disabled";
                DisplayBackendBannerText.Text = msg;
            }
        }
        catch { }
    }

    private void UpdateVmStatusUi(bool running)
    {
        var paused = running && _vm.IsPaused;
        VmStatusDot.Fill = SolidColorBrush.Parse(paused ? "#F59E0B" : (running ? "#10B981" : "#6B7280"));
        VmStatusLabel.Text = paused
            ? Localization.T("status_paused")
            : (running ? Localization.T("status_running") : Localization.T("status_stopped"));
        VmAccelLabel.Text = running
            ? $"Accel: {_vm.ActiveAccel}" + (_vm.ActiveGuestNetworkMode == GuestNetworkMode.Offline
                ? " · " + NetText.T(NetId.AdbOffline) : (_vm.AdbReady ? " · ADB ✓" : " · Booting"))
            : GpuText.T(GpuId.NoActiveAccel);
        RefreshGuestNetworkUi();

        StartStopBtn.Content = running ? Localization.T("btn_stop_vm") : Localization.T("btn_start_vm");
        StartStopBtn.Classes.Clear();
        StartStopBtn.Classes.Add(running ? "danger" : "emerald");

        TbStartStopBtn.Content = running ? Localization.T("tb_stop") : Localization.T("tb_start");
        TbStartStopBtn.Classes.Clear();
        TbStartStopBtn.Classes.Add(running ? "tbDanger" : "tbAccent");

        TbPauseBtn.Content = paused ? Localization.T("tb_resume") : Localization.T("tb_pause");
        TbPauseBtn.IsEnabled = running;
        TbRestartBtn.IsEnabled = running;
        TbCadBtn.IsEnabled = running;
        TbSnapSaveBtn.IsEnabled = running;
        TbSnapLoadBtn.IsEnabled = running;
        TbShotBtn.IsEnabled = running;
        TbRecordBtn.IsEnabled = _vm.AdbReady;
        TbRecordBtn.Content = _vm.IsRecording ? "Stop REC" : Localization.T("tb_record");

        TbBackBtn.IsEnabled = _vm.AdbReady;
        TbHomeBtn.IsEnabled = _vm.AdbReady;
        TbRecentsBtn.IsEnabled = _vm.AdbReady;
        TbRotateBtn.IsEnabled = _vm.AdbReady;
        TbScrcpyBtn.IsEnabled = _vm.AdbReady;

        GrowDiskBtn.IsEnabled = !running;
        CompactDiskBtn.IsEnabled = !running;
        VmDisplayEmptyOverlay.IsVisible = !running || !_vm.Vnc.IsConnected;
        DisplayHelperBanner.IsVisible = running && !_cfg.BootFromInstalledDiskOnly && !_helperBannerDismissed && !_isFullscreen;
    }

    private void ApplyToolbarPosition()
    {
        var isTop = string.Equals(_cfg.FullscreenToolbarPosition, "top", StringComparison.OrdinalIgnoreCase);
        VmToolbarContainer.VerticalAlignment = isTop ? VerticalAlignment.Top : VerticalAlignment.Bottom;
        FsEdgeHandle.VerticalAlignment = isTop ? VerticalAlignment.Top : VerticalAlignment.Bottom;
        FsEdgeHandle.Margin = isTop ? new Thickness(0, 4, 0, 0) : new Thickness(0, 0, 0, 4);
    }

    private void SetToolbarVisible(bool visible)
    {
        VmToolbarContainer.Opacity = visible ? 1.0 : 0.0;
        VmToolbarContainer.IsHitTestVisible = visible;
        FsEdgeHandle.IsVisible = _isFullscreen && _cfg.FullscreenToolbarAutoHide && !visible;
    }

    private void ToggleFullscreen()
    {
        _isFullscreen = !_isFullscreen;
        if (_isFullscreen)
        {
            SelectNav("Display");
            SidebarPanel.IsVisible = false;
            RootGrid.ColumnDefinitions[0].Width = new GridLength(0);
            MainContentHost.Margin = new Thickness(0);
            VmToolbarContainer.Margin = new Thickness(12, 12);
            DisplayHelperBanner.IsVisible = false;
            WindowState = WindowState.FullScreen;
            ApplyToolbarPosition();
            if (_cfg.FullscreenToolbarAutoHide)
            {
                SetToolbarVisible(true);
                _autoHideTimer?.Stop();
                _autoHideTimer?.Start();
            }
            else
            {
                SetToolbarVisible(true);
            }
        }
        else
        {
            _autoHideTimer?.Stop();
            WindowState = WindowState.Normal;
            SidebarPanel.IsVisible = true;
            RootGrid.ColumnDefinitions[0].Width = new GridLength(236);
            MainContentHost.Margin = new Thickness(22, 18);
            DisplayHelperBanner.IsVisible = _vm.IsRunning && !_cfg.BootFromInstalledDiskOnly && !_helperBannerDismissed;
            SetToolbarVisible(true);
        }
        TbFullscreenBtn.Content = _isFullscreen ? Localization.T("tb_exit_fs") : Localization.T("tb_fullscreen");
    }

    private void RefreshStorageStats()
    {
        var stats = StorageEngine.GetStats(_cfg, queryMetadata: !_vm.IsRunning && !_vm.IsTransitioning);
        var quotaGb = stats.Exists && stats.MetadataVerified ? stats.VirtualGb : _cfg.DiskSizeGb;
        var usedGb = stats.Exists ? stats.ActualGb : 0;

        HomeStorageText.Text = stats.Exists && !stats.MetadataVerified ? $"{usedGb:F1} GB / quota not verified" : $"{usedGb:F1} / {quotaGb:F0} GB";
        StorageSummaryTitle.Text = stats.Exists
            ? (stats.MetadataVerified ? $"Actual footprint: {usedGb:F2} GB  /  Quota: {quotaGb:F0} GB" : $"File size: {usedGb:F2} GB / quota not verified")
            : $"Vault not created yet  ·  Selected quota: {_cfg.DiskSizeGb} GB";
        StorageEncryptionBadge.Text = stats.Exists && !stats.MetadataVerified ? "Encryption not verified" : (stats.Exists ? stats.Encrypted : _cfg.VaultEncrypted) ? "AES-256 LUKS" : "Standard qcow2";
        StorageUsageBar.IsVisible = !stats.Exists || stats.MetadataVerified;
        StorageUsageBar.Maximum = Math.Max(1, quotaGb);
        StorageUsageBar.Value = Math.Min(quotaGb, usedGb);
        StoragePathText.Text = $"Path: {stats.Path}";
        StorageTargetGbBox.Text = ((int)Math.Round(quotaGb)).ToString();
        RefreshSetupChecklist();
    }

    private void AppendLog(string message)
    {
        ActivityLogBox.Text += $"[{DateTime.Now:HH:mm:ss}] {message}{Environment.NewLine}";
        ActivityLogBox.CaretIndex = ActivityLogBox.Text?.Length ?? 0;
    }

    private void SelectNav(string tag)
    {
        _activeTab = tag;
        PanelHome.IsVisible = tag == "Home";
        PanelDisplay.IsVisible = tag == "Display";
        PanelUpdates.IsVisible = tag == "Updates";
        PanelStorage.IsVisible = tag == "Storage";
        PanelAdvanced.IsVisible = tag == "Advanced";
        PanelStudio.IsVisible = tag == "Studio";
        PanelMode.IsVisible = tag == "Mode";
        PanelSettings.IsVisible = tag == "Settings";

        SetActive(NavHomeBtn, tag == "Home");
        SetActive(NavDisplayBtn, tag == "Display");
        SetActive(NavUpdatesBtn, tag == "Updates");
        SetActive(NavStorageBtn, tag == "Storage");
        SetActive(NavAdvancedBtn, tag == "Advanced");
        SetActive(NavStudioBtn, tag == "Studio");
        SetActive(NavModeBtn, tag == "Mode");
        SetActive(NavSettingsBtn, tag == "Settings");

        if (tag == "Advanced")
        {
            RefreshPrereqStatus();
            RefreshHostAppLinksCount();
            if (_hostUsbDevices.Count == 0) RefreshUsbDevicesList();
        }
        if (tag == "Studio")
        {
            RefreshInstancesList();
        }
        if (tag == "Display")
        {
            ApplyToolbarPosition();
            SetToolbarVisible(true);
            VmDisplayHost.Focus();
        }
    }

    private static void SetActive(Button btn, bool active)
    {
        if (active && !btn.Classes.Contains("active")) btn.Classes.Add("active");
        else if (!active) btn.Classes.Remove("active");
    }

    private void Nav_Click(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string tag)
        {
            if (_isFullscreen && tag != "Display") ToggleFullscreen();
            SelectNav(tag);
            if (tag == "Storage") RefreshStorageStats();
            if (tag == "Home") RefreshSetupChecklist();
        }
    }

    private void OpenDisplay_Click(object? sender, RoutedEventArgs e) => SelectNav("Display");

    private void TbBackDash_Click(object? sender, RoutedEventArgs e)
    {
        if (_isFullscreen) ToggleFullscreen();
        SelectNav("Home");
    }

    private void TbSettings_Click(object? sender, RoutedEventArgs e)
    {
        if (_isFullscreen) ToggleFullscreen();
        SelectNav("Settings");
    }

    private void DismissHelperBanner_Click(object? sender, RoutedEventArgs e)
    {
        _helperBannerDismissed = true;
        DisplayHelperBanner.IsVisible = false;
    }

    // --- Fullscreen Auto-Hide Pointer Logic ---
    private void DisplayRoot_PointerMoved(object? sender, PointerEventArgs e)
    {
        if (!_isFullscreen || !_cfg.FullscreenToolbarAutoHide) return;
        var pos = e.GetPosition(PanelDisplay);
        var isTop = string.Equals(_cfg.FullscreenToolbarPosition, "top", StringComparison.OrdinalIgnoreCase);
        var nearEdge = isTop ? pos.Y <= 40 : pos.Y >= PanelDisplay.Bounds.Height - 40;
        if (nearEdge)
        {
            _autoHideTimer?.Stop();
            SetToolbarVisible(true);
        }
        else if (!_hoveringToolbar && VmToolbarContainer.IsHitTestVisible)
        {
            _autoHideTimer?.Stop();
            _autoHideTimer?.Start();
        }
    }

    private void Toolbar_PointerEntered(object? sender, PointerEventArgs e)
    {
        _hoveringToolbar = true;
        _autoHideTimer?.Stop();
        SetToolbarVisible(true);
    }

    private void Toolbar_PointerExited(object? sender, PointerEventArgs e)
    {
        _hoveringToolbar = false;
        if (_isFullscreen && _cfg.FullscreenToolbarAutoHide)
        {
            _autoHideTimer?.Stop();
            _autoHideTimer?.Start();
        }
    }

    // --- Built-in VM Screen Input Forwarding ---
    private (int x, int y, bool valid) MapToFramebuffer(Point p)
    {
        var fw = _vm.Vnc.FrameWidth;
        var fh = _vm.Vnc.FrameHeight;
        var cw = VmDisplayHost.Bounds.Width;
        var ch = VmDisplayHost.Bounds.Height;
        if (fw <= 0 || fh <= 0 || cw <= 0 || ch <= 0) return (0, 0, false);

        double scale = Math.Min(cw / fw, ch / fh);
        double dispW = fw * scale;
        double dispH = fh * scale;
        double offX = (cw - dispW) / 2.0;
        double offY = (ch - dispH) / 2.0;

        int fx = (int)Math.Round((p.X - offX) / scale);
        int fy = (int)Math.Round((p.Y - offY) / scale);
        return (Math.Clamp(fx, 0, fw - 1), Math.Clamp(fy, 0, fh - 1), true);
    }

    private async void VmScreen_PointerMoved(object? sender, PointerEventArgs e)
    {
        if (!_vm.Vnc.IsConnected) return;
        var (x, y, ok) = MapToFramebuffer(e.GetPosition(VmDisplayHost));
        if (ok) await _vm.Vnc.SendPointerEventAsync(x, y, _pointerButtons);
    }

    private async void VmScreen_PointerPressed(object? sender, PointerPressedEventArgs e)
    {
        VmDisplayHost.Focus();
        if (!_vm.Vnc.IsConnected) return;
        var pt = e.GetCurrentPoint(VmDisplayHost);
        if (pt.Properties.IsLeftButtonPressed) _pointerButtons |= 1;
        if (pt.Properties.IsMiddleButtonPressed) _pointerButtons |= 2;
        if (pt.Properties.IsRightButtonPressed) _pointerButtons |= 4;
        var (x, y, ok) = MapToFramebuffer(pt.Position);
        if (ok)
        {
            await _vm.Vnc.SendPointerEventAsync(x, y, _pointerButtons);
            if (_cfg.InputSyncBroadcast && _vm.Vnc.FrameWidth > 0 && _vm.Vnc.FrameHeight > 0)
            {
                double nx = Math.Clamp((double)x / _vm.Vnc.FrameWidth, 0, 1);
                double ny = Math.Clamp((double)y / _vm.Vnc.FrameHeight, 0, 1);
                _inputSync.Broadcast($"tap:{nx.ToString("F4", System.Globalization.CultureInfo.InvariantCulture)}:{ny.ToString("F4", System.Globalization.CultureInfo.InvariantCulture)}");
            }
            if (_isRecordingMacro)
            {
                var delay = (int)Math.Clamp((DateTime.UtcNow - _lastMacroEventUtc).TotalMilliseconds, 50, 10_000);
                _lastMacroEventUtc = DateTime.UtcNow;
                _macroBuffer.Add(new MacroAction { DelayMs = delay, Kind = "tap", X = x, Y = y });
            }
        }
    }

    private async void VmScreen_PointerReleased(object? sender, PointerReleasedEventArgs e)
    {
        if (!_vm.Vnc.IsConnected) return;
        var pt = e.GetCurrentPoint(VmDisplayHost);
        byte mask = 0;
        if (pt.Properties.IsLeftButtonPressed) mask |= 1;
        if (pt.Properties.IsMiddleButtonPressed) mask |= 2;
        if (pt.Properties.IsRightButtonPressed) mask |= 4;
        _pointerButtons = mask;
        var (x, y, ok) = MapToFramebuffer(pt.Position);
        if (ok) await _vm.Vnc.SendPointerEventAsync(x, y, _pointerButtons);
    }

    private async void VmScreen_PointerWheelChanged(object? sender, PointerWheelEventArgs e)
    {
        if (!_vm.Vnc.IsConnected) return;
        var (x, y, ok) = MapToFramebuffer(e.GetPosition(VmDisplayHost));
        if (!ok) return;
        byte btn = e.Delta.Y > 0 ? (byte)8 : (byte)16;
        await _vm.Vnc.SendPointerEventAsync(x, y, (byte)(_pointerButtons | btn));
        await _vm.Vnc.SendPointerEventAsync(x, y, _pointerButtons);
    }

    private async void VmScreen_KeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.F11)
        {
            e.Handled = true;
            ToggleFullscreen();
            return;
        }
        if (_fpsLockActive && (e.Key == Key.Escape || (e.KeyModifiers.HasFlag(KeyModifiers.Control) && e.KeyModifiers.HasFlag(KeyModifiers.Alt))))
        {
            e.Handled = true;
            SetFpsLock(false);
            return;
        }
        if (_cfg.EnableKeymapper && _vm.AdbReady)
        {
            var binding = _keymaps.FirstOrDefault(k => string.Equals(k.Key, e.Key.ToString(), StringComparison.OrdinalIgnoreCase));
            if (binding != null && _vm.Vnc.FrameWidth > 0 && _vm.Vnc.FrameHeight > 0)
            {
                e.Handled = true;
                int tx = (int)Math.Round(binding.NormX * _vm.Vnc.FrameWidth);
                int ty = (int)Math.Round(binding.NormY * _vm.Vnc.FrameHeight);
                var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
                await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{_cfg.AdbPort}", "shell", "input", "tap", tx.ToString(), ty.ToString() });
                return;
            }
        }
        var session = _vm.Vnc.CaptureKeySession();
        uint sym = _displayKeys.Press(session, DisplayKeyIdentity(e),
            EmbeddedVncClient.MapAvaloniaKeyToKeysym(e.Key, e.KeyModifiers));
        if (session != null && sym != 0)
        {
            e.Handled = true;
            await _vm.Vnc.SendKeyEventAsync(session, sym, true);
        }
    }

    private static (PhysicalKey, Key) DisplayKeyIdentity(KeyEventArgs e) =>
        (e.PhysicalKey, e.PhysicalKey == PhysicalKey.None ? e.Key : Key.None);

    private async void VmScreen_KeyUp(object? sender, KeyEventArgs e)
    {
        var session = _vm.Vnc.CaptureKeySession();
        uint sym = _displayKeys.Release(session, DisplayKeyIdentity(e));
        if (session != null && sym != 0)
        {
            e.Handled = true;
            await _vm.Vnc.SendKeyEventAsync(session, sym, false);
        }
    }

    private async Task ReleaseDisplayKeysAsync()
    {
        var session = _vm.Vnc.CaptureKeySession();
        var symbols = _displayKeys.Drain(session);
        if (session == null) return;
        foreach (var symbol in symbols)
            await _vm.Vnc.SendKeyEventAsync(session, symbol, false);
    }

    private async void Window_KeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.F11 && _activeTab == "Display")
        {
            e.Handled = true;
            ToggleFullscreen();
            return;
        }
        // Panic Lock Hotkey: Ctrl+Alt+Shift+L (hides window, clears password, pauses VM)
        if (e.Key == Key.L &&
            e.KeyModifiers.HasFlag(KeyModifiers.Control) &&
            e.KeyModifiers.HasFlag(KeyModifiers.Alt) &&
            e.KeyModifiers.HasFlag(KeyModifiers.Shift))
        {
            e.Handled = true;
            HomeVaultPassword.Text = string.Empty;
            if (_vm.IsRunning && !_vm.IsPaused) await _vm.PauseOrResumeAsync();
            _vm.SetIdleMode(true);
            Hide();
            GuestPowerTools.ShowHostToast("Telos Android VM", "Panic Lock engaged — VM paused & password cleared.");
        }
    }

    // --- VMware-style Toolbar Handlers ---
    private async void TbPause_Click(object? sender, RoutedEventArgs e)
    {
        var paused = await _vm.PauseOrResumeAsync();
        if (paused.HasValue) AppendLog(Localization.T(paused.Value ? "msg_vm_paused" : "msg_vm_resumed"));
    }

    private async void TbRestart_Click(object? sender, RoutedEventArgs e)
    {
        if (await _vm.ResetAsync()) AppendLog(Localization.T("msg_vm_reset"));
    }

    private async void TbCad_Click(object? sender, RoutedEventArgs e)
    {
        if (await _vm.SendCtrlAltDelAsync()) AppendLog(Localization.T("msg_cad_sent"));
    }

    private async void TbAndroidBack_Click(object? sender, RoutedEventArgs e) => await _vm.SendAndroidKeyAsync(_cfg, 4);
    private async void TbAndroidHome_Click(object? sender, RoutedEventArgs e) => await _vm.SendAndroidKeyAsync(_cfg, 3);
    private async void TbAndroidRecents_Click(object? sender, RoutedEventArgs e) => await _vm.SendAndroidKeyAsync(_cfg, 187);
    private async void TbRotate_Click(object? sender, RoutedEventArgs e) => await _vm.ToggleOrientationAsync(_cfg);

    private async void TbSnapSave_Click(object? sender, RoutedEventArgs e)
    {
        var resp = await _vm.SaveSnapshotAsync();
        AppendLog(QemuMonitorClient.IsError(resp) ? resp : Localization.T("msg_snap_saved"));
    }

    private async void TbSnapLoad_Click(object? sender, RoutedEventArgs e)
    {
        var resp = await _vm.LoadSnapshotAsync();
        AppendLog(QemuMonitorClient.IsError(resp) ? resp : Localization.T("msg_snap_loaded"));
    }

    private async void TbInstallApk_Click(object? sender, RoutedEventArgs e)
    {
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = "Select Android APK to Install",
            AllowMultiple = false
        });
        var apk = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(apk)) return;
        if (apk.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
            AppendLog(ApkPreflightScanner.Inspect(apk).ToSummaryLine());
        await _vm.PushFileToAndroidAsync(_cfg, apk);
    }

    private void TbScreenshot_Click(object? sender, RoutedEventArgs e)
    {
        var saved = _vm.SaveScreenshot(_cfg);
        AppendLog(saved != null ? $"{Localization.T("msg_shot_saved")} ({Path.GetFileName(saved)})" : "No framebuffer frame available yet.");
    }

    private void TbFullscreen_Click(object? sender, RoutedEventArgs e) => ToggleFullscreen();

    // --- Wizard & Language ---
    private void WizLang_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (WizLangCombo.SelectedItem is ComboBoxItem item && item.Tag is string code)
        {
            _cfg.Language = code;
            Localization.Apply(code);
            ApplyLocalization();
            SyncComboTag(SettingsLangCombo, code);
        }
    }

    private void SettingsLang_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (SettingsLangCombo.SelectedItem is ComboBoxItem item && item.Tag is string code)
        {
            _cfg.Language = code;
            Localization.Apply(code);
            ApplyLocalization();
            SyncComboTag(WizLangCombo, code);
        }
    }

    private static void SyncComboTag(ComboBox combo, string tag)
    {
        for (int i = 0; i < combo.Items.Count; i++)
        {
            if (combo.Items[i] is ComboBoxItem ci && string.Equals(ci.Tag?.ToString(), tag, StringComparison.OrdinalIgnoreCase))
            {
                combo.SelectedIndex = i;
                break;
            }
        }
    }

    private void WizInput_Cleared(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        WizErrorBanner.IsVisible = false;
        WizPasswordBox.BorderBrush = SolidColorBrush.Parse("#334155");
    }

    private void ShowWizardError(string message, bool focusPassword = false)
    {
        WizErrorText.Text = message;
        WizErrorBanner.IsVisible = true;
        if (focusPassword)
        {
            WizPasswordBox.BorderBrush = SolidColorBrush.Parse("#EF4444");
            WizPasswordBox.Focus();
        }
        AppendLog(message);
    }

    private void UpdateWizardReadOnlyBanner()
    {
        var (ro, reason) = ConfigStore.CheckPortableWritability();
        WizReadOnlyBanner.IsVisible = ro && WizPortableRadio.IsChecked == true;
        WizReadOnlyText.Text = reason;
    }

    private void WizModeRadio_Changed(object? sender, RoutedEventArgs e) => UpdateWizardReadOnlyBanner();

    private void WizSwitchInstalled_Click(object? sender, RoutedEventArgs e)
    {
        WizInstalledRadio.IsChecked = true;
        WizPortableRadio.IsChecked = false;
        UpdateWizardReadOnlyBanner();
    }

    private void ModeSwitchInstalled_Click(object? sender, RoutedEventArgs e)
    {
        if (!_cfg.ActiveInstanceName.Equals("default", StringComparison.OrdinalIgnoreCase)) { AppendLog("Change installation mode from the primary instance."); return; }
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        _cfg.InstallMode = "installed";
        try
        {
            var flagPath = Path.Combine(ConfigStore.AppBaseDir, "portable.flag");
            if (File.Exists(flagPath)) File.Delete(flagPath);
        }
        catch { }
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
        RefreshStorageStats();
        AppendLog($"Switched to Installed mode. Data root is now {ConfigStore.ResolveDataRoot(_cfg)}.");
    }

    private void WizardFinish_Click(object? sender, RoutedEventArgs e)
    {
        if (!_cfg.ActiveInstanceName.Equals("default", StringComparison.OrdinalIgnoreCase)) { AppendLog("Configure the vault from the primary instance."); return; }
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        try
        {
            WizErrorBanner.IsVisible = false;
            WizPasswordBox.BorderBrush = SolidColorBrush.Parse("#334155");

            var isPortable = WizPortableRadio.IsChecked == true;
            int selectedQuota = WizDiskSizeCombo.SelectedItem is ComboBoxItem item && int.TryParse(item.Tag?.ToString(), out var sizeGb)
                ? Math.Clamp(sizeGb, 16, 512) : 64;
            bool selectedEncryption = WizEncryptCheck.IsChecked == true;
            var existing = StorageEngine.GetStats(_cfg);
            if (existing.Exists && (!existing.MetadataVerified || selectedEncryption != existing.Encrypted ||
                selectedQuota != (int)Math.Ceiling(existing.VirtualGb) ||
                isPortable != string.Equals(_cfg.InstallMode, "portable", StringComparison.OrdinalIgnoreCase)))
            {
                ShowWizardError("An existing vault cannot be resized, re-encrypted or moved through setup. Use Storage or keep the current settings.");
                return;
            }
            var pwd = WizPasswordBox.Text ?? string.Empty;
            if (selectedEncryption && string.IsNullOrWhiteSpace(pwd))
            {
                ShowWizardError(Localization.T("msg_need_pwd"), focusPassword: true);
                return;
            }
            _cfg.InstallMode = isPortable ? "portable" : "installed";
            _cfg.DiskSizeGb = selectedQuota;
            _cfg.VaultEncrypted = selectedEncryption;

            try
            {
                _cfg.StoredSecretRef = WizRememberPwdCheck.IsChecked == true && !string.IsNullOrEmpty(pwd)
                    ? SecretStore.Save(pwd)
                    : null;
            }
            catch (Exception secEx)
            {
                _cfg.StoredSecretRef = null;
                AppendLog($"Keychain note: {secEx.Message}");
            }
            if (!string.IsNullOrEmpty(pwd)) HomeVaultPassword.Text = pwd;

            _cfg.AutoUpdateTelos = WizAutoTelosCheck.IsChecked == true;
            _cfg.AutoUpdateAndroid = WizAutoAndroidCheck.IsChecked == true;
            if (WizVariantCombo.SelectedItem is ComboBoxItem vi && vi.Tag is string vTag)
            {
                _cfg.AndroidVariant = vTag;
            Interlocked.Increment(ref _imageCheckEpoch);
            _pendingAndroidUpdate = null;
                if (vTag == "microg")
                {
                    _cfg.EnableMicroG = true;
                    _cfg.AutoUpdateMicroG = true;
                }
                else if (vTag == "gapps")
                {
                    _cfg.EnableMicroG = false;
                }
            }
            _cfg.CreateDesktopShortcut = WizDesktopIconCheck.IsChecked == true;
            _cfg.CreateAppMenuShortcut = WizAppMenuIconCheck.IsChecked == true;
            _cfg.SetupCompleted = true;

            var flagPath = Path.Combine(ConfigStore.AppBaseDir, "portable.flag");
            try
            {
                if (isPortable && !File.Exists(flagPath)) File.WriteAllText(flagPath, "portable");
                else if (!isPortable && File.Exists(flagPath)) File.Delete(flagPath);
            }
            catch { }

            try
            {
                ConfigStore.Save(_cfg);
            }
            catch (Exception saveEx) when (isPortable && (saveEx is UnauthorizedAccessException or IOException))
            {
                // Read-only install folder (e.g. Program Files): gracefully fall back to OS user data directory
                _cfg.InstallMode = "installed";
                ConfigStore.Save(_cfg);
                AppendLog($"Portable folder is read-only; switched data storage to {ConfigStore.ResolveDataRoot(_cfg)}.");
            }

            if (_cfg.CreateDesktopShortcut || _cfg.CreateAppMenuShortcut)
            {
                try { PlatformInfo.InstallShortcuts(_cfg.CreateDesktopShortcut, _cfg.CreateAppMenuShortcut); }
                catch (Exception scEx) { AppendLog($"Shortcut warning: {scEx.Message}"); }
            }

            WizardOverlay.IsVisible = false;
            ApplyConfigToUi();
            RefreshStorageStats();
            SelectNav("Home");
            AppendLog($"Setup complete ({PlatformInfo.HostRid}, {_cfg.InstallMode}, {_cfg.DiskSizeGb} GB vault, lang={Localization.CurrentCode}).");
            _ = RunAutoUpdateChecksIfEnabledAsync();
        }
        catch (Exception ex)
        {
            ShowWizardError($"Setup error: {ex.Message}");
        }
    }

    // --- One-Click Auto Setup & VM Start ---
    private async void QuickDownloadAndroid_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        QuickDownloadAndroidBtn.IsEnabled = false;
        HomeProgressCard.IsVisible = true;
        try
        {
            var update = await UpdateEngine.CheckAndroidUpdateAsync(_cfg);
            if (string.IsNullOrEmpty(update.ImageUrl))
            {
                AppendLog("No direct download URL resolved for this architecture. Pick a custom .iso/.img in Updates.");
                return;
            }
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                HomeProgressBar.Value = p.Percent;
                HomeProgressLabel.Text = p.Status;
                HomeProgressPct.Text = $"{p.Percent:F0}%";
            });
            await UpdateEngine.UpgradeAndroidImageAsync(_cfg, update, progress);
            RefreshSetupChecklist();
            ApplyConfigToUi();
            AppendLog($"Android OS ready: {update.Id}");
        }
        catch (Exception ex)
        {
            AppendLog($"Download error: {ex.Message}");
        }
        finally
        {
            HomeProgressCard.IsVisible = false;
            QuickDownloadAndroidBtn.IsEnabled = true;
        }
    }

    private void BootDiskOnlyToggle_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.BootFromInstalledDiskOnly = HomeBootDiskOnlyCheck.IsChecked == true;
        SettingsBootDiskOnlyCheck.IsChecked = _cfg.BootFromInstalledDiskOnly;
        ConfigStore.Save(_cfg);
        RefreshSetupChecklist();
    }

    private void AutoSetupAndStart_Click(object? sender, RoutedEventArgs e) => StartStop_Click(sender, e);

    private async void StartStop_Click(object? sender, RoutedEventArgs e)
    {
        StartStopBtn.IsEnabled = false;
        TbStartStopBtn.IsEnabled = false;
        DisplayStartBtn.IsEnabled = false;
        try
        {
            if (_vm.IsRunning)
            {
                AppendLog("Stopping Android VM safely...");
                if (_isFullscreen) ToggleFullscreen();
                if (await StopWithConfirmationAsync()) RefreshStorageStats();
            }
            else
            {
                var pwd = HomeVaultPassword.Text ?? string.Empty;
                if (HomeRememberPwdCheck.IsChecked == true && !string.IsNullOrEmpty(pwd))
                {
                    _cfg.StoredSecretRef = SecretStore.Save(pwd);
                    ConfigStore.Save(_cfg);
                }
                HomeProgressCard.IsVisible = true;
                var dlProgress = new Progress<(double Percent, string Status)>(p =>
                {
                    HomeProgressBar.Value = p.Percent;
                    HomeProgressLabel.Text = p.Status;
                    HomeProgressPct.Text = $"{p.Percent:F0}%";
                });
                await _vm.StartAsync(_cfg, pwd, dlProgress);
                HomeProgressCard.IsVisible = false;
                RefreshStorageStats();
                if (_cfg.AutoSwitchToDisplayOnStart)
                    SelectNav("Display");
            }
        }
        catch (Exception ex)
        {
            HomeProgressCard.IsVisible = false;
            AppendLog($"ERROR: {ex.Message}");
        }
        finally
        {
            StartStopBtn.IsEnabled = true;
            TbStartStopBtn.IsEnabled = true;
            DisplayStartBtn.IsEnabled = true;
            UpdateVmStatusUi(_vm.IsRunning);
        }
    }

    private void FocusWindow_Click(object? sender, RoutedEventArgs e) => _vm.LaunchScrcpyWindow(_cfg);

    private void OpenShared_Click(object? sender, RoutedEventArgs e)
    {
        Directory.CreateDirectory(Path.Combine(_cfg.SharedFolderPath, "ToAndroid"));
        Directory.CreateDirectory(Path.Combine(_cfg.SharedFolderPath, "FromAndroid"));
        PlatformInfo.OpenFolder(_cfg.SharedFolderPath);
    }

    private void OnDragOver(object? sender, DragEventArgs e)
    {
        e.DragEffects = e.Data.Contains(DataFormats.Files) ? DragDropEffects.Copy : DragDropEffects.None;
    }

    private async void OnDrop(object? sender, DragEventArgs e)
    {
        var files = e.Data.GetFiles();
        if (files == null) return;
        foreach (var f in files)
        {
            var localPath = f.TryGetLocalPath();
            if (string.IsNullOrEmpty(localPath) || !File.Exists(localPath)) continue;
            if (localPath.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
                AppendLog(ApkPreflightScanner.Inspect(localPath).ToSummaryLine());
            if (_vm.IsRunning && _vm.AdbReady)
            {
                if (!localPath.EndsWith(".apk", StringComparison.OrdinalIgnoreCase) && MediaDropAndPullHelper.IsMediaFile(localPath))
                    AppendLog(await MediaDropAndPullHelper.PushAndScanAsync(_cfg, localPath));
                else
                    await _vm.PushFileToAndroidAsync(_cfg, localPath);
            }
            else
            {
                if (!VmDataSharingPolicy.Automatic(_cfg.SharingConsentVersion, _cfg.EnableSharedBridge,
                    _cfg.SharedBridgeConsent, _cfg.IncognitoMode))
                {
                    AppendLog(Localization.T("p5_drop_stopped"));
                    continue;
                }
                if (!VmDataSharingPolicy.SafeLocalFile(localPath))
                {
                    AppendLog(Localization.T("p5_unsafe_limit"));
                    continue;
                }
                try
                {
                    var destDir = Path.Combine(_cfg.SharedFolderPath, "ToAndroid");
                    if (!VmDataSharingPolicy.SafeLocalDirectory(destDir)) throw new IOException(Localization.T("p5_unsafe_dir"));
                    Directory.CreateDirectory(destDir);
                    await VmDataBridge.QueueLocalFileAsync(localPath, Path.Combine(destDir, Path.GetFileName(localPath)));
                    AppendLog(Localization.T("p5_queue_copy"));
                }
                catch { AppendLog(Localization.T("p5_queue_fail")); }
            }
        }
    }

    private async Task RunAutoUpdateChecksIfEnabledAsync()
    {
        if (_cfg.AutoUpdateTelos) await CheckTelosAsync();
        if (_cfg.AutoUpdateAndroid) await CheckAndroidAsync();
        if (_cfg.EnableMicroG && _cfg.AutoUpdateMicroG) await CheckAndOptionallyUpdateMicroGAsync(installNow: false);
        if (_cfg.EnableRoot && _cfg.AutoUpdateRoot) await CheckAndOptionallyUpdateRootAsync(installNow: false);
    }

    private async void CheckAllUpdates_Click(object? sender, RoutedEventArgs e)
    {
        await CheckTelosAsync();
        await CheckAndroidAsync();
        if (_cfg.EnableMicroG) await CheckAndOptionallyUpdateMicroGAsync(installNow: false);
        if (_cfg.EnableRoot) await CheckAndOptionallyUpdateRootAsync(installNow: false);
    }

    private async void CheckTelosUpdate_Click(object? sender, RoutedEventArgs e) => await CheckTelosAsync();
    private async void CheckAndroidUpdate_Click(object? sender, RoutedEventArgs e) => await CheckAndroidAsync();

    private async Task CheckTelosAsync()
    {
        try
        {
            TelosUpdateStatusText.Text = "Checking GitHub Releases...";
            DesktopUpdateStatusText.Text = "Checking Desktop VM installer asset...";
            var info = await UpdateEngine.CheckTelosUpdateAsync(_cfg);
            _pendingTelosUpdate = info;
            InstallTelosBtn.IsEnabled = !string.IsNullOrEmpty(info.ApkUrl);
            InstallDesktopUpdateBtn.IsEnabled = info.DesktopUpdateAvailable && !string.IsNullOrEmpty(info.DesktopAssetSha256);
            TelosUpdateStatusText.Text = info.ApkUrl == null
                ? $"No published compatible {PlatformInfo.PreferredApkAssetName} found."
                : info.Available
                    ? $"Compatible update: v{info.LatestVersion} ({PlatformInfo.PreferredApkAssetName})"
                    : $"Latest compatible APK: v{info.LatestVersion}; guest last confirmed: {HomeTelosVerText.Text}.";
            if (info.NewestAndroidVersion != null && info.NewestAndroidVersion != info.LatestVersion)
                TelosUpdateStatusText.Text += $" Newest published Android v{info.NewestAndroidVersion} lacks this compatible APK.";

            var runningVer = UpdateEngine.GetRunningAppVersion();
            if (!string.IsNullOrEmpty(info.DesktopAssetName))
            {
                var sizeMb = info.DesktopAssetSize > 0 ? $" ({info.DesktopAssetSize / (1024.0 * 1024.0):F1} MB)" : string.Empty;
                DesktopUpdateStatusText.Text = string.IsNullOrWhiteSpace(info.DesktopAssetSha256)
                    ? $"Desktop package v{info.DesktopLatestVersion} has no verified checksum; installation disabled."
                    : info.DesktopUpdateAvailable
                        ? $"Desktop VM update: v{runningVer} → v{info.DesktopLatestVersion} · {info.DesktopAssetName}{sizeMb}"
                        : $"Desktop VM v{runningVer} · Known host release v{info.DesktopLatestVersion}.";
                if (info.DesktopDiscoveryIncomplete)
                    DesktopUpdateStatusText.Text += " Host discovery incomplete; newer packages may exist.";
            }
            else
            {
                DesktopUpdateStatusText.Text = info.DesktopDiscoveryIncomplete
                    ? $"Desktop VM v{runningVer} · Host release discovery incomplete; try again."
                    : $"Desktop VM v{runningVer} · No independent {PlatformInfo.HostRid} package found.";
            }
        }
        catch (Exception ex)
        {
            TelosUpdateStatusText.Text = $"Check failed: {VmController.SafeUpdateError(ex)}";
            DesktopUpdateStatusText.Text = "Could not check Desktop VM update.";
            _pendingTelosUpdate = null;
            InstallTelosBtn.IsEnabled = false;
            InstallDesktopUpdateBtn.IsEnabled = false;
        }
    }

    private async void InstallDesktopUpdate_Click(object? sender, RoutedEventArgs e)
    {
        if (_pendingTelosUpdate == null || !_pendingTelosUpdate.DesktopUpdateAvailable ||
            string.IsNullOrEmpty(_pendingTelosUpdate.DesktopAssetSha256)) return;
        InstallDesktopUpdateBtn.IsEnabled = false;
        UpdateProgressCard.IsVisible = true;
        try
        {
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateProgressLabel.Text = p.Status;
                UpdateProgressPct.Text = $"{p.Percent:F0}%";
            });
            var msg = await UpdateEngine.DownloadAndLaunchDesktopUpdateAsync(_pendingTelosUpdate, progress);
            DesktopUpdateStatusText.Text = msg;
            AppendLog(msg);
        }
        catch (Exception ex)
        {
            DesktopUpdateStatusText.Text = $"Desktop update failed: {VmController.SafeUpdateError(ex)}";
            AppendLog($"Desktop update error: {VmController.SafeUpdateError(ex)}");
        }
        finally
        {
            UpdateProgressCard.IsVisible = false;
            InstallDesktopUpdateBtn.IsEnabled = _pendingTelosUpdate?.DesktopUpdateAvailable == true &&
                !string.IsNullOrEmpty(_pendingTelosUpdate.DesktopAssetSha256);
        }
    }

    private void OpenReleasePage_Click(object? sender, RoutedEventArgs e)
    {
        UpdateEngine.OpenUrlInBrowser(_pendingTelosUpdate?.ReleaseUrl ?? "https://github.com/koukomin/Telos-Launcher/releases");
    }

    private async void RunDiagnostics_Click(object? sender, RoutedEventArgs e)
    {
        BtnRunDiagnostics.IsEnabled = false;
        DiagnosticsSummaryText.Text = "Running full system diagnostics self-test...";
        DiagnosticsOutputBox.Text = "Probing storage, QEMU, hypervisor, ADB, ports, DNS, and GitHub HTTPS...";
        try
        {
            var report = await DiagnosticsRunner.RunFullSelfTestAsync(_cfg);
            DiagnosticsSummaryText.Text = report.SummaryLine;
            DiagnosticsOutputBox.Text = report.FormatReport();
            AppendLog(report.SummaryLine);
        }
        catch (Exception ex)
        {
            DiagnosticsSummaryText.Text = $"Diagnostics failed: {ex.Message}";
            DiagnosticsOutputBox.Text = ex.ToString();
        }
        finally
        {
            BtnRunDiagnostics.IsEnabled = true;
        }
    }

    private async void CopyDiagnostics_Click(object? sender, RoutedEventArgs e)
    {
        var clip = TopLevel.GetTopLevel(this)?.Clipboard;
        if (clip != null && !string.IsNullOrEmpty(DiagnosticsOutputBox.Text))
        {
            await clip.SetTextAsync(DiagnosticsOutputBox.Text);
            AppendLog("Diagnostics report copied to clipboard.");
        }
    }

    private async Task CheckAndroidAsync()
    {
        var config = _cfg;
        string channel = config.AndroidChannel, variant = config.AndroidVariant;
        long epoch = Interlocked.Increment(ref _imageCheckEpoch);
        _pendingAndroidUpdate = null;
        InstallAndroidBtn.IsEnabled = false;
        bool Current() => ReferenceEquals(_cfg, config) && config.AndroidChannel == channel &&
            config.AndroidVariant == variant && epoch == Volatile.Read(ref _imageCheckEpoch);
        try
        {
            AndroidUpdateStatusText.Text = Localization.T("image_checking_archive");
            var info = await UpdateEngine.CheckAndroidUpdateAsync(config);
            if (!Current()) return;
            _pendingAndroidUpdate = info;
            InstallAndroidBtn.IsEnabled = VmImagePolicy.IsArchiveChannel(info.GuestArch, info.Channel, info.Variant) &&
                VmImagePolicy.IsArchivePin(info.Id, info.ImageUrl, info.ExpectedSha256) &&
                info.Version == VmImagePolicy.ArchiveVersion;
            AndroidUpdateStatusText.Text = Localization.T(InstallAndroidBtn.IsEnabled
                ? "image_archive_available" : "image_error_archive");
        }
        catch (Exception ex)
        {
            if (Current()) AndroidUpdateStatusText.Text = ImageFailure(ex);
        }
    }

    private async void InstallTelosUpdate_Click(object? sender, RoutedEventArgs e)
    {
        var selected = _pendingTelosUpdate;
        if (selected?.AndroidApk == null) return;
        InstallTelosBtn.IsEnabled = false;
        UpdateProgressCard.IsVisible = true;
        try
        {
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateProgressLabel.Text = p.Status;
                UpdateProgressPct.Text = $"{p.Percent:F0}%";
            });
            var status = await _vm.InstallTelosUpdateAsync(_cfg, selected, progress);
            ApplyConfigToUi();
            TelosUpdateStatusText.Text = status;
            AppendLog(status);
        }
        catch (Exception ex)
        {
            string failure = VmController.SafeUpdateError(ex);
            TelosUpdateStatusText.Text = $"Telos update not confirmed: {failure}";
            AppendLog($"Telos update not confirmed: {failure}");
        }
        finally
        {
            UpdateProgressCard.IsVisible = false;
            InstallTelosBtn.IsEnabled = _pendingTelosUpdate?.AndroidApk != null;
        }
    }

    private async void UpgradeAndroid_Click(object? sender, RoutedEventArgs e)
    {
        var selected = _pendingAndroidUpdate;
        var config = _cfg;
        if (selected == null || string.IsNullOrEmpty(selected.ImageUrl)) return;
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        InstallAndroidBtn.IsEnabled = false;
        BtnPickCustomImage.IsEnabled = false;
        BtnRollbackAndroid.IsEnabled = false;
        UpdateProgressCard.IsVisible = true;
        try
        {
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateProgressLabel.Text = p.Status;
                UpdateProgressPct.Text = $"{p.Percent:F0}%";
            });
            await UpdateEngine.UpgradeAndroidImageAsync(config, selected, progress);
            if (ReferenceEquals(_cfg, config))
            {
                ApplyConfigToUi();
                AndroidUpdateStatusText.Text = Localization.T("image_archive_cached");
            }
        }
        catch (Exception ex) { AppendLog(ImageFailure(ex)); }
        finally
        {
            UpdateProgressCard.IsVisible = false;
            BtnPickCustomImage.IsEnabled = true;
            BtnRollbackAndroid.IsEnabled = true;
            InstallAndroidBtn.IsEnabled = false; // re-check selected channel before another operation
            _pendingAndroidUpdate = null;
        }
    }

    private async void RollbackAndroid_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        var config = _cfg;
        BtnRollbackAndroid.IsEnabled = false;
        BtnPickCustomImage.IsEnabled = false;
        InstallAndroidBtn.IsEnabled = false;
        try
        {
            bool restored = await UpdateEngine.RollbackAndroidImageAsync(config);
            AppendLog(Localization.T(restored ? "image_rollback_success" : "image_rollback_none"));
            if (ReferenceEquals(_cfg, config)) ApplyConfigToUi();
        }
        catch (Exception ex) { AppendLog(ImageFailure(ex)); }
        finally
        {
            BtnRollbackAndroid.IsEnabled = true;
            BtnPickCustomImage.IsEnabled = true;
            _pendingAndroidUpdate = null;
        }
    }

    private async void PickCustomImage_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        if (CustomImageTrustCheck.IsChecked != true)
        {
            AndroidUpdateStatusText.Text = Localization.T("custom_image_trust");
            AppendLog(AndroidUpdateStatusText.Text);
            return;
        }
        string? expected = CustomImageDigestBox.Text;
        var config = _cfg;
        string root = ConfigStore.ResolveDataRoot(config), instance = config.ActiveInstanceName;
        var prior = (config.CustomAndroidImagePath, config.CustomAndroidImageSha256,
            config.CustomAndroidExpectedSha256, config.CustomAndroidImageConsent);
        bool Current() => ReferenceEquals(_cfg, config) && !_vm.IsRunning && !_vm.IsTransitioning &&
            ConfigStore.ResolveDataRoot(config) == root && config.ActiveInstanceName == instance &&
            prior == (config.CustomAndroidImagePath, config.CustomAndroidImageSha256,
                config.CustomAndroidExpectedSha256, config.CustomAndroidImageConsent);
        BtnPickCustomImage.IsEnabled = false;
        InstallAndroidBtn.IsEnabled = false;
        BtnRollbackAndroid.IsEnabled = false;
        try
        {
            var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
            {
                Title = Localization.T("btn_pick_image"),
                AllowMultiple = false
            });
            var chosen = files.FirstOrDefault()?.TryGetLocalPath();
            if (string.IsNullOrEmpty(chosen)) return;
            if (!Current()) throw VmImagePolicy.Error("image_error_selection_changed");
            using var lease = VmHostSafety.AcquireVaultLease(root);
            using var deadline = new CancellationTokenSource(TimeSpan.FromMinutes(15));
            var selected = new VmConfig();
            AppendLog(Localization.T("image_verifying"));
            await VmImagePolicy.SelectCustomAsync(selected, chosen, expected, consent: true, deadline.Token);
            if (!Current()) throw VmImagePolicy.Error("image_error_selection_changed");
            config.CustomAndroidImagePath = selected.CustomAndroidImagePath;
            config.CustomAndroidExpectedSha256 = selected.CustomAndroidExpectedSha256;
            config.CustomAndroidImageSha256 = selected.CustomAndroidImageSha256;
            config.CustomAndroidImageConsent = selected.CustomAndroidImageConsent;
            try { ConfigStore.Save(config); }
            catch
            {
                (config.CustomAndroidImagePath, config.CustomAndroidImageSha256,
                    config.CustomAndroidExpectedSha256, config.CustomAndroidImageConsent) = prior;
                throw;
            }
            ApplyConfigToUi();
            AppendLog(Localization.T("image_custom_saved") + " SHA-256: " + selected.CustomAndroidImageSha256);
        }
        catch (Exception ex) { AppendLog(ImageFailure(ex)); }
        finally
        {
            BtnPickCustomImage.IsEnabled = true;
            BtnRollbackAndroid.IsEnabled = true;
            _pendingAndroidUpdate = null;
            CustomImageTrustCheck.IsChecked = false;
            CustomImageDigestBox.Text = string.Empty;
        }
    }

    private void AutoUpdateToggle_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.AutoUpdateTelos = AutoUpdateTelosCheck.IsChecked == true;
        _cfg.AutoUpdateAndroid = AutoUpdateAndroidCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
    }

    private void AndroidChannel_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (AndroidChannelCombo.SelectedItem is ComboBoxItem item && item.Tag is string ch)
        {
            _cfg.AndroidChannel = ch;
            Interlocked.Increment(ref _imageCheckEpoch);
            _pendingAndroidUpdate = null;
            InstallAndroidBtn.IsEnabled = false;
            ConfigStore.Save(_cfg);
        }
    }

    private void QuickSize_Click(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string size) StorageTargetGbBox.Text = size;
    }

    private void RefreshStorage_Click(object? sender, RoutedEventArgs e) => RefreshStorageStats();

    private async void GrowDisk_Click(object? sender, RoutedEventArgs e)
    {
        if (!int.TryParse((StorageTargetGbBox.Text ?? "").Trim(), out var targetGb)) return;
        try
        {
            await StorageEngine.GrowDiskAsync(_cfg, targetGb, HomeVaultPassword.Text ?? "", new Progress<string>(AppendLog));
            RefreshStorageStats();
        }
        catch (Exception ex) { AppendLog($"Grow error: {ex.Message}"); }
    }

    private async void CompactDisk_Click(object? sender, RoutedEventArgs e)
    {
        if (!int.TryParse((StorageTargetGbBox.Text ?? "").Trim(), out var targetGb)) return;
        try
        {
            await StorageEngine.CompactAndShrinkAsync(_cfg, targetGb, HomeVaultPassword.Text ?? "", new Progress<string>(AppendLog));
            RefreshStorageStats();
        }
        catch (Exception ex) { AppendLog($"Compact error: {ex.Message}"); }
    }

    private async void BackupVault_Click(object? sender, RoutedEventArgs e)
    {
        var file = await StorageProvider.SaveFilePickerAsync(new FilePickerSaveOptions
        {
            Title = "Backup Encrypted Android Vault",
            SuggestedFileName = $"telos-vault-backup-{DateTime.Now:yyyyMMdd}.qcow2"
        });
        var path = file?.TryGetLocalPath();
        if (string.IsNullOrEmpty(path)) return;
        try
        {
            await StorageEngine.BackupVaultAsync(_cfg, path, new Progress<string>(AppendLog));
        }
        catch (Exception ex) { AppendLog($"Backup error: {ex.Message}"); }
    }

    private void InstallShortcuts_Click(object? sender, RoutedEventArgs e)
    {
        _cfg.CreateDesktopShortcut = ModeDesktopShortcutCheck.IsChecked == true;
        _cfg.CreateAppMenuShortcut = ModeAppMenuShortcutCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
        PlatformInfo.InstallShortcuts(_cfg.CreateDesktopShortcut, _cfg.CreateAppMenuShortcut);
        AppendLog("Shortcuts refreshed with Telos icon.");
    }

    private void RemoveShortcuts_Click(object? sender, RoutedEventArgs e)
    {
        PlatformInfo.RemoveShortcuts();
        AppendLog("Shortcuts removed.");
    }

    private void OpenWizard_Click(object? sender, RoutedEventArgs e) => WizardOverlay.IsVisible = true;

    private void SaveSettings_Click(object? sender, RoutedEventArgs e)
    {
        if (SettingsLangCombo.SelectedItem is ComboBoxItem li && li.Tag is string langCode)
            _cfg.Language = langCode;
        if (SettingsFsPosCombo.SelectedItem is ComboBoxItem pi && pi.Tag is string pos)
            _cfg.FullscreenToolbarPosition = pos;
        _cfg.FullscreenToolbarAutoHide = SettingsFsAutoHideCheck.IsChecked == true;
        _cfg.AutoSwitchToDisplayOnStart = SettingsAutoDisplayCheck.IsChecked == true;
        _cfg.BootFromInstalledDiskOnly = SettingsBootDiskOnlyCheck.IsChecked == true;

        if (int.TryParse(SettingsRamBox.Text, out var ram)) _cfg.RamMb = Math.Clamp(ram, 2048, 32768);
        if (int.TryParse(SettingsCpuBox.Text, out var cpu)) _cfg.CpuCores = Math.Clamp(cpu, 1, Environment.ProcessorCount);
        var adbPort = int.TryParse(SettingsAdbPortBox.Text, out var port) ? port : _cfg.AdbPort;
        var vncPort = int.TryParse(SettingsVncPortBox.Text, out var vnc) ? vnc : _cfg.VncPort;
        var monitorPort = int.TryParse(SettingsMonPortBox.Text, out var mon) ? mon : _cfg.MonitorPort;
        var sharedPath = string.IsNullOrWhiteSpace(SettingsSharedFolderBox.Text) ? _cfg.SharedFolderPath : SettingsSharedFolderBox.Text.Trim();
        if (_vm.IsRunning || _vm.IsTransitioning)
        {
            if (adbPort != _cfg.AdbPort || vncPort != _cfg.VncPort || monitorPort != _cfg.MonitorPort || sharedPath != _cfg.SharedFolderPath)
                AppendLog("Stop the VM before changing its ports or shared folder.");
        }
        else
        {
            try { VmHostSafety.ValidateLoopbackPorts(adbPort, vncPort, monitorPort, checkAvailability: false); }
            catch (Exception ex) { AppendLog(ex.Message); return; }
            _cfg.AdbPort = adbPort;
            _cfg.VncPort = vncPort;
            _cfg.MonitorPort = monitorPort;
            _cfg.SharedFolderPath = sharedPath;
        }

        Localization.Apply(_cfg.Language);
        ConfigStore.Save(_cfg);
        ApplyLocalization();
        ApplyConfigToUi();
        ApplyToolbarPosition();
        AppendLog(Localization.T("msg_settings_saved"));
    }

    // --- Advanced: Prerequisites, Prebuilt Base Image, Variants, microG & Root ---
    private void ScanPrereq_Click(object? sender, RoutedEventArgs e) => RefreshPrereqStatus();

    private void QuickPrereqInstall_Click(object? sender, RoutedEventArgs e) => InstallPrereq_Click(sender, e);

    private async void InstallPrereq_Click(object? sender, RoutedEventArgs e)
    {
        BtnInstallPrereq.IsEnabled = false;
        QuickPrereqBtn.IsEnabled = false;
        try
        {
            var ok = await PrereqManager.RunOneClickInstallAsync(new Progress<string>(msg => Dispatcher.UIThread.Post(() => AppendLog(msg))));
            AppendLog(ok ? "Virtualization tools installed successfully." : "Installer exited with warnings/errors — see Activity log.");
            RefreshPrereqStatus();
        }
        finally
        {
            BtnInstallPrereq.IsEnabled = true;
            QuickPrereqBtn.IsEnabled = true;
        }
    }

    private async void CheckPrebuiltBase_Click(object? sender, RoutedEventArgs e)
    {
        try
        {
            PrebuiltStatusText.Text = "Checking GitHub Releases for pre-built base image...";
            var info = await UpdateEngine.CheckTelosUpdateAsync(_cfg);
            if (!string.IsNullOrEmpty(info.PrebuiltBaseUrl))
            {
                if (_vm.IsRunning || _vm.IsTransitioning) { PrebuiltStatusText.Text = Localization.T("msg_stop_first"); return; }
                AdvProgressCard.IsVisible = true;
                var progress = new Progress<(double Percent, string Status)>(p =>
                {
                    AdvProgressBar.Value = p.Percent;
                    AdvProgressLabel.Text = p.Status;
                    AdvProgressPct.Text = $"{p.Percent:F0}%";
                });
                await UpdateEngine.DownloadPrebuiltBaseAsync(_cfg, info, progress);
                PrebuiltStatusText.Text = $"Verified and imported base image (v{info.LatestVersion}).";
                ApplyConfigToUi();
                RefreshStorageStats();

            }
            else
            {
                PrebuiltStatusText.Text = $"No android-base-{PlatformInfo.GuestArch}.qcow2 published in v{info.LatestVersion} yet — use Import Base .qcow2 or Bliss OS ISO.";
            }
        }
        catch (Exception ex)
        {
            PrebuiltStatusText.Text = $"Check failed: {ex.Message}";
        }
        finally
        {
            AdvProgressCard.IsVisible = false;
        }
    }

    private async void ImportPrebuiltBase_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = "Select Pre-built Android Base Image (.qcow2)",
            AllowMultiple = false
        });
        var src = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(src)) return;
        try
        {
            await _vm.InstallLocalBaseImageAsync(_cfg, src);
            PrebuiltStatusText.Text = $"✓ Imported {Path.GetFileName(src)} — ready to boot directly!";
            ApplyConfigToUi();
            RefreshStorageStats();
        }
        catch (Exception ex)
        {
            AppendLog($"Import base error: {ex.Message}");
        }
    }

    private async void ExportPrebuiltBase_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        var file = await StorageProvider.SaveFilePickerAsync(new FilePickerSaveOptions
        {
            Title = "Export Current Disk as Pre-built Base Image",
            SuggestedFileName = $"android-base-{PlatformInfo.GuestArch}.qcow2"
        });
        var dest = file?.TryGetLocalPath();
        if (string.IsNullOrEmpty(dest)) return;
        try
        {
            await StorageEngine.BackupVaultAsync(_cfg, dest, new Progress<string>(AppendLog));
            PrebuiltStatusText.Text = $"✓ Exported {Path.GetFileName(dest)}";
        }
        catch (Exception ex)
        {
            AppendLog($"Export error: {ex.Message}");
        }
    }

    private void AdvVariant_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (AdvVariantCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string vTag)
        {
            _cfg.AndroidVariant = vTag;
            Interlocked.Increment(ref _imageCheckEpoch);
            _pendingAndroidUpdate = null;
            if (vTag == "microg")
            {
                _cfg.EnableMicroG = true;
                AdvEnableMicroGCheck.IsChecked = true;
            }
            else if (vTag == "gapps")
            {
                _cfg.EnableMicroG = false;
                AdvEnableMicroGCheck.IsChecked = false;
            }
            ConfigStore.Save(_cfg);
            SyncComboTag(WizVariantCombo, vTag);
            RefreshSetupChecklist();
            AppendLog($"Android edition set to {vTag.ToUpperInvariant()}.");
        }
    }

    private void AddonPolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.EnableMicroG = AdvEnableMicroGCheck.IsChecked == true;
        _cfg.AutoUpdateMicroG = AdvAutoUpdateMicroGCheck.IsChecked == true;
        _cfg.EnableRoot = AdvEnableRootCheck.IsChecked == true;
        _cfg.AutoUpdateRoot = AdvAutoUpdateRootCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
    }

    private void RootProvider_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (AdvRootProviderCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string prov)
        {
            _cfg.RootProvider = prov;
            ConfigStore.Save(_cfg);
            RootStatusText.Text = $"Installed: {_cfg.CurrentRootVersion} ({_cfg.RootProvider})";
        }
    }

    private async void UpdateMicroG_Click(object? sender, RoutedEventArgs e) => await CheckAndOptionallyUpdateMicroGAsync(installNow: true);
    private async void UpdateRoot_Click(object? sender, RoutedEventArgs e) => await CheckAndOptionallyUpdateRootAsync(installNow: true);

    private async Task CheckAndOptionallyUpdateMicroGAsync(bool installNow)
    {
        try
        {
            MicroGStatusText.Text = "Checking microg/GmsCore releases...";
            var info = await AddonManager.CheckMicroGAsync(_cfg);
            if (!installNow)
            {
                MicroGStatusText.Text = info.UpdateAvailable
                    ? $"Update available: v{info.LatestVersion} (installed: {_cfg.CurrentMicroGVersion})"
                    : $"Up to date (v{info.LatestVersion})";
                return;
            }
            if (info.ApkAssets.Count == 0)
            {
                MicroGStatusText.Text = $"No APK assets found in v{info.LatestVersion}.";
                return;
            }
            AdvProgressCard.IsVisible = true;
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                AdvProgressBar.Value = p.Percent;
                AdvProgressLabel.Text = p.Status;
                AdvProgressPct.Text = $"{p.Percent:F0}%";
            });
            var apks = await AddonManager.DownloadAddonApksAsync(_cfg, info, progress);
            if (_vm.IsRunning && _vm.AdbReady)
            {
                await _vm.InstallDownloadedAddonAsync(_cfg, info, apks);
                MicroGStatusText.Text = $"Installed: v{info.LatestVersion} ({apks.Count} APKs)";
                AppendLog($"microG installed v{info.LatestVersion} ({apks.Count} components).");
            }
            else
            {
                MicroGStatusText.Text = $"Downloaded: v{info.LatestVersion}; installation not confirmed.";
                AppendLog($"microG downloaded v{info.LatestVersion}; VM installation pending.");
            }
        }
        catch (Exception ex)
        {
            MicroGStatusText.Text = $"Check failed: {ex.Message}";
        }
        finally
        {
            AdvProgressCard.IsVisible = false;
        }
    }

    private async Task CheckAndOptionallyUpdateRootAsync(bool installNow)
    {
        try
        {
            RootStatusText.Text = $"Checking {_cfg.RootProvider} releases...";
            var info = await AddonManager.CheckRootManagerAsync(_cfg);
            if (!installNow)
            {
                RootStatusText.Text = info.UpdateAvailable
                    ? $"Update available: v{info.LatestVersion} (installed: {_cfg.CurrentRootVersion})"
                    : $"Up to date (v{info.LatestVersion} · {_cfg.RootProvider})";
                return;
            }
            if (info.ApkAssets.Count == 0)
            {
                RootStatusText.Text = $"No APK found in {_cfg.RootProvider} v{info.LatestVersion}.";
                return;
            }
            AdvProgressCard.IsVisible = true;
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                AdvProgressBar.Value = p.Percent;
                AdvProgressLabel.Text = p.Status;
                AdvProgressPct.Text = $"{p.Percent:F0}%";
            });
            var apks = await AddonManager.DownloadAddonApksAsync(_cfg, info, progress);
            if (_vm.IsRunning && _vm.AdbReady)
            {
                await _vm.InstallDownloadedAddonAsync(_cfg, info, apks);
                RootStatusText.Text = $"Installed: v{info.LatestVersion} ({apks.Count} APKs)";
                AppendLog($"root manager installed v{info.LatestVersion} ({apks.Count} components).");
            }
            else
            {
                RootStatusText.Text = $"Downloaded: v{info.LatestVersion}; installation not confirmed.";
                AppendLog($"root manager downloaded v{info.LatestVersion}; VM installation pending.");
            }
        }
        catch (Exception ex)
        {
            RootStatusText.Text = $"Check failed: {ex.Message}";
        }
        finally
        {
            AdvProgressCard.IsVisible = false;
        }
    }

    // --- Waydroid-style Host App Shortcuts, Icon Priority, USB Passthrough (Camera) & Gaming Boost ---
    private void RefreshHostAppLinksCount()
    {
        var count = HostAppIntegration.CountInstalledShortcuts();
        HostAppLinksCountText.Text = $"{count} links";
    }

    private void RenderGuestAppsList()
    {
        HostAppsList.Items.Clear();
        foreach (var app in _guestApps)
        {
            var resolved = HostAppIntegration.ResolveBestIcon(_cfg, app.PackageName);
            app.IconPath = resolved.Path;
            app.IconSource = resolved.Source;
            var linkTag = app.ShortcutInstalled ? "[LINK]" : "[—]";
            HostAppsList.Items.Add(new ListBoxItem
            {
                Content = $"{linkTag} {app.DisplayName}  ({app.PackageName})  ·  Icon: {app.IconSource}",
                Tag = app.PackageName
            });
        }
        RefreshHostAppLinksCount();
    }

    private void HostAppPolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.EnableHostAppShortcuts = AdvEnableHostAppLinksCheck.IsChecked == true;
        _cfg.WindowedAppMode = AdvWindowedModeCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
    }

    private void IconPriority_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (AdvIconPriorityCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string mode)
        {
            _cfg.IconPriority = mode;
            ConfigStore.Save(_cfg);
            RenderGuestAppsList();
        }
    }

    private async void PickIconPack_Click(object? sender, RoutedEventArgs e)
    {
        var folders = await StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions
        {
            Title = "Select Icon Pack Folder (PNG / ICO files named by package or app)",
            AllowMultiple = false
        });
        var dir = folders.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(dir)) return;
        _cfg.HostIconPackPath = dir;
        ConfigStore.Save(_cfg);
        IconPackPathText.Text = $"Host Icon Pack: {dir}";
        RenderGuestAppsList();
        AppendLog($"Selected host icon pack folder: {dir}");
    }

    private void ClearIconPack_Click(object? sender, RoutedEventArgs e)
    {
        _cfg.HostIconPackPath = null;
        ConfigStore.Save(_cfg);
        IconPackPathText.Text = "Host Icon Pack: None (using Telos exports + APK default icons)";
        RenderGuestAppsList();
        AppendLog("Cleared custom host icon pack folder.");
    }

    private async void SyncHostApps_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady)
        {
            AppendLog("Start the VM and wait for ADB before scanning Android apps.");
            return;
        }
        BtnSyncApps.IsEnabled = false;
        try
        {
            _guestApps = await _vm.ListInstalledGuestAppsAsync(_cfg);
            await _vm.SyncGuestAppIconsAsync(_cfg, _guestApps);
            RenderGuestAppsList();
            AppendLog($"Found {_guestApps.Count} Android apps and refreshed icons (priority={_cfg.IconPriority}).");
        }
        finally
        {
            BtnSyncApps.IsEnabled = true;
        }
    }

    private async void ShowAllAppLinks_Click(object? sender, RoutedEventArgs e)
    {
        BtnShowLinks.IsEnabled = false;
        try
        {
            if (_guestApps.Count == 0 && _vm.AdbReady)
            {
                _guestApps = await _vm.ListInstalledGuestAppsAsync(_cfg);
                await _vm.SyncGuestAppIconsAsync(_cfg, _guestApps);
            }
            if (_guestApps.Count == 0)
            {
                // Always expose Telos Launcher shortcut even before first scan
                _guestApps.Add(new GuestAndroidApp { PackageName = "com.dimitris.telos", DisplayName = "Telos Launcher" });
            }
            HostAppIntegration.InstallShortcuts(_guestApps, _cfg.WindowedAppMode, _cfg);
            foreach (var a in _guestApps) a.ShortcutInstalled = true;
            _cfg.EnableHostAppShortcuts = true;
            AdvEnableHostAppLinksCheck.IsChecked = true;
            ConfigStore.Save(_cfg);
            RenderGuestAppsList();
            AppendLog($"Created/updated {_guestApps.Count} OS app shortcuts in {HostAppIntegration.GetShortcutDir()}.");
        }
        finally
        {
            BtnShowLinks.IsEnabled = true;
        }
    }

    private void HideAllAppLinks_Click(object? sender, RoutedEventArgs e)
    {
        var removed = HostAppIntegration.RemoveAllShortcuts();
        foreach (var a in _guestApps) a.ShortcutInstalled = false;
        _cfg.EnableHostAppShortcuts = false;
        AdvEnableHostAppLinksCheck.IsChecked = false;
        ConfigStore.Save(_cfg);
        RenderGuestAppsList();
        AppendLog($"Hidden/removed {removed} OS app shortcuts.");
    }

    private async void LaunchSelectedAppWindowed_Click(object? sender, RoutedEventArgs e)
    {
        var pkg = (HostAppsList.SelectedItem as ListBoxItem)?.Tag as string ?? "com.dimitris.telos";
        await _vm.LaunchGuestAppAsync(_cfg, pkg, windowed: true);
    }

    private void RefreshUsbDevicesList()
    {
        _hostUsbDevices = UsbPassthroughManager.EnumerateDevices();
        RenderUsbDevicesList();
    }

    private void RenderUsbDevicesList()
    {
        var selected = (UsbDevicesList.SelectedItem as ListBoxItem)?.Tag as string;
        UsbDevicesList.Items.Clear();
        var attached = new HashSet<string>(_cfg.UsbPassthroughDevices ?? new List<string>(), StringComparer.OrdinalIgnoreCase);
        foreach (var dev in _hostUsbDevices)
        {
            var badge = attached.Contains(dev.Id) ? NetText.T(NetId.SavedBadge) + " " : "";
            var row = new ListBoxItem { Content = $"{badge}{dev.DisplayLabel}", Tag = dev.Id };
            UsbDevicesList.Items.Add(row);
            if (string.Equals(selected, dev.Id, StringComparison.OrdinalIgnoreCase)) UsbDevicesList.SelectedItem = row;
        }
        if (_hostUsbDevices.Count == 0)
            UsbDevicesList.Items.Add(new ListBoxItem { Content = "No USB devices detected on host.", Tag = "" });
    }

    private void ScanUsb_Click(object? sender, RoutedEventArgs e)
    {
        RefreshUsbDevicesList();
        AppendLog($"Scanned USB devices: {_hostUsbDevices.Count} found.");
    }

    private async void ToggleUsbDevice_Click(object? sender, RoutedEventArgs e)
    {
        var id = (UsbDevicesList.SelectedItem as ListBoxItem)?.Tag as string;
        if (string.IsNullOrWhiteSpace(id) || !UsbPassthroughManager.TryParseId(id, out var vid, out var pid))
        {
            AppendLog("Select a USB device (e.g., your webcam) from the list first.");
            return;
        }
        var norm = $"{vid}:{pid}";
        _cfg.UsbPassthroughDevices ??= new List<string>();
        var idx = _cfg.UsbPassthroughDevices.FindIndex(x => string.Equals(x, norm, StringComparison.OrdinalIgnoreCase));
        if (idx >= 0)
        {
            _cfg.UsbPassthroughDevices.RemoveAt(idx);
            ConfigStore.Save(_cfg);
            if (_vm.IsRunning && GuestNetworkPolicy.AllowsPhysicalUsb(_vm.ActiveGuestNetworkMode))
                await _vm.DetachUsbDeviceAsync(norm);
            AppendLog($"Removed USB passthrough for {norm}.");
        }
        else
        {
            _cfg.UsbPassthroughDevices.Add(norm);
            ConfigStore.Save(_cfg);
            if (_vm.IsRunning && GuestNetworkPolicy.AllowsPhysicalUsb(_vm.ActiveGuestNetworkMode))
            {
                await _vm.AttachUsbDeviceAsync(norm);
                AppendLog(NetText.T(NetId.UsbLive, norm));
            }
            else
                AppendLog(NetText.T(NetId.UsbSavedInternet, norm));
        }
        RefreshUsbDevicesList();
    }

    private async void ProbeGuestCamera_Click(object? sender, RoutedEventArgs e)
    {
        BtnProbeCam.IsEnabled = false;
        try
        {
            var status = await _vm.ProbeGuestCamerasAsync(_cfg);
            CameraStatusText.Text = status;
            AppendLog($"Camera check: {status}");
        }
        finally
        {
            BtnProbeCam.IsEnabled = true;
        }
    }

    private void PerfProfile_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (AdvPerfProfileCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string profile)
        {
            _cfg.PerformanceProfile = profile;
            ConfigStore.Save(_cfg);
            AppendLog($"Performance profile set to {profile} (CPU/disk flags apply on next VM boot).");
        }
    }

    private void PerfPolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.EnableAudio = AdvEnableAudioCheck.IsChecked == true;
        _cfg.EnableGpuAcceleration = AdvEnableGpuCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
    }

    private async void ApplyGuestTweaks_Click(object? sender, RoutedEventArgs e)
    {
        await _vm.ApplyGuestGamingTweaksAsync(_cfg);
    }

    // --- Pro Tools & All-18 Tweaks Handlers ---
    private void TbRecord_Click(object? sender, RoutedEventArgs e)
    {
        var msg = _vm.ToggleRecording(_cfg);
        TbRecordBtn.Content = _vm.IsRecording ? "Stop REC" : Localization.T("tb_record");
        BtnToggleRecord.Content = _vm.IsRecording ? "Stop Recording" : "Record MP4";
        AppendLog(msg);
    }

    private void AnalyzeHost_Click(object? sender, RoutedEventArgs e)
    {
        var res = VmInstanceManager.AnalyzeHost();
        AutoTuneSummaryText.Text = res.Summary;
        AppendLog(res.Summary);
    }

    private void ApplyAutoTune_Click(object? sender, RoutedEventArgs e)
    {
        var res = VmInstanceManager.AnalyzeHost();
        _cfg.RamMb = res.RecommendedRamMb;
        _cfg.CpuCores = res.RecommendedCores;
        _cfg.PerformanceProfile = res.RecommendedProfile;
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
        AutoTuneSummaryText.Text = $"Applied! {res.Summary}";
        AppendLog($"Auto-Tune applied: {_cfg.RamMb} MB RAM, {_cfg.CpuCores} cores, '{_cfg.PerformanceProfile}'.");
    }

    private bool IsSharingConfirmed(bool requested, bool? consent) =>
        VmDataSharingPolicy.Confirmed(_cfg.SharingConsentVersion, requested, consent);

    private bool CanReceiveGuestClipboard() =>
        _vm.IsRunning && _vm.AdbReady && _vm.Vnc.IsConnected &&
        VmDataSharingPolicy.Automatic(_cfg.SharingConsentVersion, _cfg.AutoBidirectionalClipboard,
            _cfg.ClipboardReceiveConsent, _cfg.IncognitoMode || _vm.IsIncognitoActive);

    private bool CanManuallyTypeClipboard() => IsSharingConfirmed(_cfg.EnableClipboardSync, _cfg.ClipboardSendConsent);

    private void UpdateSharingReviewUi()
    {
        bool NeedsReview(bool requested, bool? consent) =>
            VmDataSharingPolicy.NeedsReview(_cfg.SharingConsentVersion, requested, consent);
        var legacy = new List<string>();
        if (NeedsReview(_cfg.EnableNotificationForwarding, _cfg.NotificationForwardingConsent)) legacy.Add(Localization.T("p5_review_notif"));
        if (NeedsReview(_cfg.EnableClipboardSync, _cfg.ClipboardSendConsent)) legacy.Add(Localization.T("p5_review_manual"));
        if (NeedsReview(_cfg.AutoBidirectionalClipboard, _cfg.ClipboardReceiveConsent)) legacy.Add(Localization.T("p5_review_receive"));
        if (NeedsReview(_cfg.UseFastSharedFolder, _cfg.FastSharedFolderConsent)) legacy.Add(Localization.T("p5_review_fast"));
        if (NeedsReview(_cfg.EnableSharedBridge, _cfg.SharedBridgeConsent)) legacy.Add(Localization.T("p5_review_bridge"));
        StudioSharingReviewText.Text = legacy.Count == 0
            ? Localization.T("p5_review_none")
            : string.Format(Localization.T("p5_review_legacy"), string.Join(", ", legacy));
    }

    private void StudioPolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.MinimizeToTrayOnClose = StudioMinToTrayCheck.IsChecked == true;
        _cfg.EcoModeEnabled = StudioEcoModeCheck.IsChecked == true;
        _cfg.EnableMicPassthrough = StudioMicCheck.IsChecked == true;
        _cfg.EnableKeymapper = StudioKeymapperCheck.IsChecked == true;
        // Never reinterpret legacy defaults or unrelated checkbox clicks as consent.
        if (ReferenceEquals(sender, StudioFastSharedCheck))
        {
            if (_vm.IsRunning || _vm.IsTransitioning)
            {
                StudioFastSharedCheck.IsChecked = IsSharingConfirmed(_cfg.UseFastSharedFolder, _cfg.FastSharedFolderConsent);
                AppendLog(Localization.T("p5_stop_9p"));
                return;
            }
            ConfigStore.BeginSharingConsentReview(_cfg);
            _cfg.UseFastSharedFolder = StudioFastSharedCheck.IsChecked == true;
            _cfg.FastSharedFolderConsent = _cfg.UseFastSharedFolder;
        }
        else if (ReferenceEquals(sender, StudioNotifCheck))
        {
            ConfigStore.BeginSharingConsentReview(_cfg);
            _cfg.EnableNotificationForwarding = StudioNotifCheck.IsChecked == true;
            _cfg.NotificationForwardingConsent = _cfg.EnableNotificationForwarding;
        }
        else if (ReferenceEquals(sender, StudioClipCheck))
        {
            ConfigStore.BeginSharingConsentReview(_cfg);
            _cfg.EnableClipboardSync = StudioClipCheck.IsChecked == true;
            _cfg.ClipboardSendConsent = _cfg.EnableClipboardSync;
        }
        else if (ReferenceEquals(sender, StudioShareBridgeCheck))
        {
            bool enabled = StudioShareBridgeCheck.IsChecked == true;
            if (enabled && (_vm.IsRunning || _vm.IsTransitioning))
            {
                StudioShareBridgeCheck.IsChecked = IsSharingConfirmed(_cfg.EnableSharedBridge, _cfg.SharedBridgeConsent);
                AppendLog(Localization.T("p5_stop_enable"));
                return;
            }
            ConfigStore.BeginSharingConsentReview(_cfg);
            _cfg.EnableSharedBridge = enabled;
            _cfg.SharedBridgeConsent = enabled;
        }
        _vm.RevokeAutomaticSharingIfDisabled(_cfg);
        ConfigStore.Save(_cfg);
        UpdateSharingReviewUi();
    }

    private void StudioGpuAudio_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (StudioGpuCombo.SelectedItem is ComboBoxItem gi && gi.Tag is string gTag) _cfg.GpuBackend = gTag;
        if (StudioAudioCombo.SelectedItem is ComboBoxItem ai && ai.Tag is string aTag) _cfg.AudioBackend = aTag;
        ConfigStore.Save(_cfg);
    }

    private async void ProbeGpuCam_Click(object? sender, RoutedEventArgs e)
    {
        BtnProbeGpuCam.IsEnabled = false;
        try
        {
            var qemu = PlatformInfo.ResolveTool(PlatformInfo.QemuBinaryName);
            var (gpu, cam) = await Task.Run(() =>
                (GpuAudioEngine.ProbeGraphics(qemu), GpuAudioEngine.CheckVirtualCameraBridge()));
            GpuCamProbeText.Text = $"{gpu.Summary}\n{cam}";
            AppendLog(GpuText.T(GpuId.ProbeLog, gpu.Summary));
        }
        catch
        {
            GpuCamProbeText.Text = GpuText.T(GpuId.ProbeUnknown);
        }
        finally { BtnProbeGpuCam.IsEnabled = true; }
    }

    private async void ApplyDisplayPreset_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { AppendLog("Start the VM and wait for ADB first."); return; }
        if (StudioDisplayPresetCombo.SelectedItem is ComboBoxItem ci && ci.Tag is DisplayPreset dp)
        {
            int hz = 60;
            if (StudioRefreshCombo.SelectedItem is ComboBoxItem hi && int.TryParse(hi.Tag?.ToString(), out var parsedHz))
                hz = parsedHz;
            _cfg.DisplayRefreshHz = hz;
            ConfigStore.Save(_cfg);
            var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
            AppendLog(await GuestPowerTools.ApplyDisplayPresetAsync(adb, _cfg.AdbPort, dp.Width, dp.Height, dp.Dpi, hz));
        }
    }

    private async void ResetDisplay_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        AppendLog(await GuestPowerTools.ResetDisplayAsync(adb, _cfg.AdbPort));
    }

    private async void PushClipboard_Click(object? sender, RoutedEventArgs e)
    {
        if (!CanManuallyTypeClipboard()) { AppendLog(Localization.T("p5_enable_manual")); return; }
        if (!_vm.AdbReady) { AppendLog("Start the VM and wait for ADB first."); return; }
        var clip = TopLevel.GetTopLevel(this)?.Clipboard;
        if (clip == null) return;
        var txt = await clip.GetTextAsync() ?? string.Empty;
        if (!CanManuallyTypeClipboard() || !_vm.AdbReady) return;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        AppendLog(await GuestPowerTools.PushClipboardToGuestAsync(adb, _cfg.AdbPort, txt));
    }

    private async void ProbeArmBridge_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { AppendLog("Start the VM and wait for ADB first."); return; }
        _cfg.EnableArmTranslation = !_cfg.EnableArmTranslation;
        ConfigStore.Save(_cfg);
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var status = await GuestPowerTools.ProbeAndToggleArmTranslationAsync(adb, _cfg.AdbPort, _cfg.EnableArmTranslation);
        ArmStatusText.Text = status;
        AppendLog(status);
    }

    private async void StudioSpoof_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (StudioSpoofCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string id)
        {
            _cfg.DeviceSpoofProfile = id;
            ConfigStore.Save(_cfg);
            if (_vm.AdbReady)
                AppendLog(await GuestPowerTools.ApplyDeviceSpoofHintAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, id));
        }
    }

    private void StudioDns_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (StudioDnsCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string mode)
        {
            _cfg.PrivateDnsMode = mode;
            ConfigStore.Save(_cfg);
        }
    }

    private async void ApplyDnsNow_Click(object? sender, RoutedEventArgs e)
    {
        _cfg.CustomPrivateDnsHost = StudioCustomDnsBox.Text?.Trim() ?? string.Empty;
        ConfigStore.Save(_cfg);
        if (!_vm.AdbReady) { AppendLog("Saved Private DNS (applies when VM boots)."); return; }
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        AppendLog(await GuestPowerTools.ApplyPrivateDnsAsync(adb, _cfg.AdbPort, _cfg.PrivateDnsMode, _cfg.CustomPrivateDnsHost));
    }

    private async void AirplaneOn_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) return;
        AppendLog(await GuestPowerTools.SetAirplaneModeAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, true));
    }

    private async void AirplaneOff_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) return;
        AppendLog(await GuestPowerTools.SetAirplaneModeAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, false));
    }

    private async void SaveNamedSnap_Click(object? sender, RoutedEventArgs e)
    {
        var tag = string.IsNullOrWhiteSpace(SnapshotTagBox.Text) ? $"snap-{DateTime.Now:HHmmss}" : SnapshotTagBox.Text.Trim();
        var resp = await _vm.SaveSnapshotAsync(tag);
        AppendLog(QemuMonitorClient.IsError(resp) ? resp : $"Saved snapshot '{tag}'.");
        await RefreshSnapshotsAsync();
    }

    private async void RefreshSnaps_Click(object? sender, RoutedEventArgs e) => await RefreshSnapshotsAsync();

    private async Task RefreshSnapshotsAsync()
    {
        SnapshotsList.Items.Clear();
        var snaps = await _vm.ListSnapshotsAsync();
        foreach (var s in snaps)
            SnapshotsList.Items.Add(new ListBoxItem { Content = $"{s.Tag}  ·  {s.Size}  ·  {s.Date}", Tag = s.Tag });
        if (snaps.Count == 0)
            SnapshotsList.Items.Add(new ListBoxItem { Content = "No snapshots yet (VM must be running).", Tag = "" });
    }

    private async void RestoreNamedSnap_Click(object? sender, RoutedEventArgs e)
    {
        var tag = (SnapshotsList.SelectedItem as ListBoxItem)?.Tag as string;
        if (string.IsNullOrWhiteSpace(tag)) return;
        AppendLog(await _vm.LoadSnapshotAsync(tag));
    }

    private async void DeleteNamedSnap_Click(object? sender, RoutedEventArgs e)
    {
        var tag = (SnapshotsList.SelectedItem as ListBoxItem)?.Tag as string;
        if (string.IsNullOrWhiteSpace(tag)) return;
        AppendLog(await _vm.DeleteSnapshotAsync(tag));
        await RefreshSnapshotsAsync();
    }

    private void RefreshInstancesList()
    {
        InstancesList.Items.Clear();
        var list = VmInstanceManager.ListInstances(_cfg);
        foreach (var inst in list)
            InstancesList.Items.Add(new ListBoxItem { Content = $"{inst.Name}  ·  {inst.SizeBytes / (1024 * 1024):F0} MB  ·  ADB:{inst.AdbPort}", Tag = inst.Name });
        if (list.Count == 0)
            InstancesList.Items.Add(new ListBoxItem { Content = "No clones yet — enter a name and click Clone.", Tag = "" });
    }

    private void RefreshInstances_Click(object? sender, RoutedEventArgs e) => RefreshInstancesList();

    private async void CreateInstance_Click(object? sender, RoutedEventArgs e)
    {
        var name = string.IsNullOrWhiteSpace(InstanceNameBox.Text) ? $"clone-{DateTime.Now:HHmm}" : InstanceNameBox.Text.Trim();
        var (_, msg) = await VmInstanceManager.CreateThinCloneAsync(_cfg, name);
        AppendLog(msg);
        RefreshInstancesList();
    }

    private void LaunchInstance_Click(object? sender, RoutedEventArgs e)
    {
        var name = (InstancesList.SelectedItem as ListBoxItem)?.Tag as string;
        if (string.IsNullOrWhiteSpace(name)) return;
        VmInstanceManager.LaunchInstanceWindow(name);
        AppendLog($"Launched instance window: {name}");
    }

    private void DeleteInstance_Click(object? sender, RoutedEventArgs e)
    {
        var name = (InstancesList.SelectedItem as ListBoxItem)?.Tag as string;
        if (string.IsNullOrWhiteSpace(name)) return;
        AppendLog(VmInstanceManager.DeleteInstance(_cfg, name) ? $"Deleted instance '{name}'." : "Could not delete instance.");
        RefreshInstancesList();
    }

    private void ScanGamepads_Click(object? sender, RoutedEventArgs e)
    {
        var pads = InputAutomation.DetectGamepads();
        GamepadMacroStatusText.Text = pads.Count > 0 ? $"Gamepads: {string.Join(" | ", pads)}" : "No gamepads detected on host.";
        AppendLog(GamepadMacroStatusText.Text);
    }

    private void MacroRecord_Click(object? sender, RoutedEventArgs e)
    {
        _isRecordingMacro = !_isRecordingMacro;
        if (_isRecordingMacro)
        {
            _macroBuffer.Clear();
            _lastMacroEventUtc = DateTime.UtcNow;
            BtnMacroRecord.Content = "Stop Rec";
            GamepadMacroStatusText.Text = "Recording taps in Live Display... click Stop Rec when finished.";
        }
        else
        {
            InputAutomation.SaveMacro(_cfg, _macroBuffer);
            BtnMacroRecord.Content = "Record Macro";
            GamepadMacroStatusText.Text = $"Saved macro with {_macroBuffer.Count} action(s).";
        }
    }

    private async void MacroPlay_Click(object? sender, RoutedEventArgs e)
    {
        if (_macroBuffer.Count == 0) _macroBuffer = InputAutomation.LoadMacro(_cfg);
        GamepadMacroStatusText.Text = $"Playing {_macroBuffer.Count} macro action(s)...";
        await _vm.PlayMacroAsync(_cfg, _macroBuffer);
    }

    private void MacroStop_Click(object? sender, RoutedEventArgs e)
    {
        _vm.StopMacro();
        GamepadMacroStatusText.Text = "Macro stopped.";
    }

    private async void SetMockGps_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) return;
        if (double.TryParse(GpsLatBox.Text, System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var lat) &&
            double.TryParse(GpsLonBox.Text, System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var lon))
            AppendLog(await GuestPowerTools.SetMockLocationAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, lat, lon));
    }

    private async void SetMockBattery_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) return;
        if (int.TryParse(BatteryPctBox.Text, out var pct))
            AppendLog(await GuestPowerTools.SetMockBatteryAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, pct, false));
    }

    private void RegisterApkAssoc_Click(object? sender, RoutedEventArgs e)
    {
        AppendLog(VmInstanceManager.RegisterApkAndUriAssociation());
    }

    private void StudioBackup_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (StudioBackupCombo.SelectedItem is ComboBoxItem ci && int.TryParse(ci.Tag?.ToString(), out var hrs))
        {
            _cfg.AutoBackupIntervalHours = hrs;
            ConfigStore.Save(_cfg);
        }
    }

    private async void RunBackupNow_Click(object? sender, RoutedEventArgs e)
    {
        var saved = await InputAutomation.RunScheduledBackupIfDueAsync(_cfg);
        if (saved == null)
        {
            var dest = Path.Combine(_cfg.SharedFolderPath, "Backups", $"telos-manual-{DateTime.Now:yyyyMMdd-HHmm}.qcow2");
            try
            {
                await StorageEngine.BackupVaultAsync(_cfg, dest, new Progress<string>(AppendLog));
            }
            catch (Exception ex) { AppendLog($"Backup error: {ex.Message}"); }
        }
        else
        {
            AppendLog($"Auto-backup saved: {saved}");
        }
    }

    private async void ReadLogcat_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { StudioLogcatBox.Text = "Start VM and wait for ADB first."; return; }
        StudioLogcatBox.Text = await GuestPowerTools.CaptureLogcatTailAsync(PlatformInfo.ResolveTool(PlatformInfo.AdbName), _cfg.AdbPort, 80);
    }

    private void ClearLog_Click(object? sender, RoutedEventArgs e) => ActivityLogBox.Text = string.Empty;

    private void ApplyPortableHostAutoTuneIfNeeded()
    {
        var isPortable = ConfigStore.IsPortableFlagPresent || string.Equals(_cfg.InstallMode, "portable", StringComparison.OrdinalIgnoreCase);
        if (!isPortable || !_cfg.PortableAutoTune) return;

        var totalGb = Math.Round(GC.GetGCMemoryInfo().TotalAvailableMemoryBytes / (1024.0 * 1024.0 * 1024.0));
        var fingerprint = $"{Environment.MachineName}|{Environment.ProcessorCount}|{totalGb}GB|{PlatformInfo.HostRid}";
        if (string.Equals(_cfg.LastHostFingerprint, fingerprint, StringComparison.OrdinalIgnoreCase)) return;

        var res = VmInstanceManager.AnalyzeHost();
        _cfg.RamMb = res.RecommendedRamMb;
        _cfg.CpuCores = res.RecommendedCores;
        _cfg.PerformanceProfile = res.RecommendedProfile;
        _cfg.LastHostFingerprint = fingerprint;
        ConfigStore.Save(_cfg);
        SettingsRamBox.Text = _cfg.RamMb.ToString();
        SettingsCpuBox.Text = _cfg.CpuCores.ToString();
        AppendLog($"Portable Auto-Tune adapted to host ({fingerprint}): {_cfg.RamMb} MB RAM, {_cfg.CpuCores} cores, '{_cfg.PerformanceProfile}'.");
    }

    private void PortableAutoTune_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.PortableAutoTune = HomePortableAutoTuneCheck.IsChecked == true;
        if (_cfg.PortableAutoTune)
        {
            _cfg.LastHostFingerprint = string.Empty;
            ApplyPortableHostAutoTuneIfNeeded();
        }
        ConfigStore.Save(_cfg);
    }

    private void ProEnginePolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        // Preserve the saved legacy warm/safety preferences while RAM
        // snapshot functionality remains explicitly unavailable.
        if (ReferenceEquals(sender, StudioIncognitoCheck))
        {
            if (_vm.IsRunning || _vm.IsTransitioning)
            {
                StudioIncognitoCheck.IsChecked = _cfg.IncognitoMode;
                AppendLog(Localization.T("p5_stop_incognito"));
                return;
            }
            _cfg.IncognitoMode = StudioIncognitoCheck.IsChecked == true;
        }
        _cfg.LaptopAutoPilot = StudioLaptopAutoPilotCheck.IsChecked == true;
        _cfg.EnableAppAutoProfiles = StudioAppAutoProfileCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
    }

    private void BrainSyncExport_Click(object? sender, RoutedEventArgs e)
    {
        try
        {
            var path = TelosBrainSync.Export(_cfg);
            AppendLog($"Exported Telos Brain Sync -> {path}");
        }
        catch (Exception ex) { AppendLog($"Brain Sync export failed: {ex.Message}"); }
    }

    private void BrainSyncImport_Click(object? sender, RoutedEventArgs e)
    {
        var (ok, msg) = TelosBrainSync.Import(_cfg);
        AppendLog(msg);
        if (ok) { ApplyLocalization(); ApplyConfigToUi(); RefreshAppProfilesList(); }
    }

    private void RefreshAppProfilesList()
    {
        AppProfilesList.Items.Clear();
        var list = AutoProfileStore.Load(_cfg);
        foreach (var p in list)
            AppProfilesList.Items.Add(new ListBoxItem { Content = $"{p.PackageName}  ·  {p.RefreshHz} Hz", Tag = p.PackageName });
        if (list.Count == 0)
            AppProfilesList.Items.Add(new ListBoxItem { Content = "No per-app auto-profile rules yet.", Tag = "" });
    }

    private void AddAppProfile_Click(object? sender, RoutedEventArgs e)
    {
        var pkg = AppProfilePkgBox.Text?.Trim() ?? string.Empty;
        if (!AutoProfileStore.IsValidPackage(pkg))
        {
            AppendLog("Enter a valid Android package name (e.g. com.mojang.minecraftpe).");
            return;
        }
        var hz = 120;
        if (AppProfileHzCombo.SelectedItem is ComboBoxItem ci && int.TryParse(ci.Tag?.ToString(), out var parsed)) hz = parsed;
        var list = AutoProfileStore.Load(_cfg);
        list.RemoveAll(p => string.Equals(p.PackageName, pkg, StringComparison.OrdinalIgnoreCase));
        list.Add(new AppAutoProfile { PackageName = pkg, Label = pkg, RefreshHz = hz });
        AutoProfileStore.Save(_cfg, list);
        AppProfilePkgBox.Text = string.Empty;
        RefreshAppProfilesList();
        AppendLog($"Saved Auto-Profile rule: {pkg} -> {hz} Hz.");
    }

    private void RemoveAppProfile_Click(object? sender, RoutedEventArgs e)
    {
        var pkg = (AppProfilesList.SelectedItem as ListBoxItem)?.Tag as string;
        if (string.IsNullOrWhiteSpace(pkg)) return;
        var list = AutoProfileStore.Load(_cfg);
        list.RemoveAll(p => string.Equals(p.PackageName, pkg, StringComparison.OrdinalIgnoreCase));
        AutoProfileStore.Save(_cfg, list);
        RefreshAppProfilesList();
        AppendLog($"Removed Auto-Profile rule: {pkg}.");
    }

    private void RequestFullWipe_Click(object? sender, RoutedEventArgs e)
    {
        BtnRequestFullWipe.IsVisible = false;
        BtnConfirmFullWipe.IsVisible = true;
        BtnCancelFullWipe.IsVisible = true;
        FullWipeStatusText.Text = "Confirm: this permanently deletes your vault, images, instances, shortcuts, icons & settings!";
        FullWipeStatusText.IsVisible = true;
    }

    private void CancelFullWipe_Click(object? sender, RoutedEventArgs e)
    {
        BtnRequestFullWipe.IsVisible = true;
        BtnConfirmFullWipe.IsVisible = false;
        BtnCancelFullWipe.IsVisible = false;
        FullWipeStatusText.IsVisible = false;
    }

    private async void ConfirmFullWipe_Click(object? sender, RoutedEventArgs e)
    {
        BtnConfirmFullWipe.IsEnabled = false;
        try
        {
            if ((_vm.IsRunning || _vm.IsTransitioning) && !await StopWithConfirmationAsync()) return;
            var (_, summary) = FullUninstallHelper.WipeAllData(_cfg, WipeIncludeSharedCheck.IsChecked == true);
            FullWipeStatusText.Text = summary;
            AppendLog(summary);
            RefreshStorageStats();
            RefreshSetupChecklist();
            RefreshHostAppLinksCount();
        }
        catch (Exception ex) { FullWipeStatusText.Text = ex.Message; AppendLog(ex.Message); }
        finally
        {
            BtnConfirmFullWipe.IsEnabled = true;
            BtnConfirmFullWipe.IsVisible = false;
            BtnCancelFullWipe.IsVisible = false;
            BtnRequestFullWipe.IsVisible = true;
        }
    }

    private void PopulateCatalogAppsList()
    {
        CatalogAppsList.Items.Clear();
        foreach (var app in CuratedAppCatalog.Apps)
            CatalogAppsList.Items.Add(new ListBoxItem { Content = $"{app.Name} — {app.Description}", Tag = app.Id });
        if (CatalogAppsList.Items.Count > 0) CatalogAppsList.SelectedIndex = 0;
    }

    private void UpdatePerfHud()
    {
        if (!_cfg.ShowLivePerfHud || !_vm.IsRunning)
        {
            DisplayPerfHud.IsVisible = _cfg.ShowLivePerfHud && _activeTab == "Display";
            if (_cfg.ShowLivePerfHud)
            {
                DisplayPerfHudTitle.Text = "HUD · VM Stopped";
                DisplayPerfHudDetail.Text = "Start VM to monitor live FPS & bandwidth.";
                DisplayPerfHudFixBtn.IsVisible = false;
            }
            return;
        }
        var snap = _vm.GetLivePerfSnapshot(_cfg);
        var advice = BottleneckDoctor.Analyze(snap);
        DisplayPerfHud.IsVisible = _activeTab == "Display";
        DisplayPerfHudTitle.Text = $"HUD · {snap.Fps:F0} FPS · {snap.Kbps:F0} kbps ({snap.Encoding})";
        DisplayPerfHudDetail.Text = $"{advice.Headline}: {advice.Detail}";
        _hudFixTag = advice.FixTag;
        DisplayPerfHudFixBtn.IsVisible = !string.IsNullOrEmpty(advice.FixTag);
        DisplayPerfHudFixBtn.Content = advice.FixLabel;
    }

    private void TbHud_Click(object? sender, RoutedEventArgs e)
    {
        _cfg.ShowLivePerfHud = !_cfg.ShowLivePerfHud;
        ConfigStore.Save(_cfg);
        if (_cfg.ShowLivePerfHud) _hudTimer?.Start();
        else _hudTimer?.Stop();
        UpdatePerfHud();
    }

    private async void HudFix_Click(object? sender, RoutedEventArgs e)
    {
        switch (_hudFixTag)
        {
            case "h264":
                _vm.LaunchScrcpyWindow(_cfg);
                AppendLog("Switched to low-latency scrcpy H.264 stream.");
                break;
            case "autotune":
                ApplyAutoTune_Click(sender, e);
                break;
            case "resume":
                await _vm.PauseOrResumeAsync();
                break;
            case "prereq":
                SelectNav("Advanced");
                RefreshPrereqStatus();
                break;
        }
    }

    private void TbMiniPhone_Click(object? sender, RoutedEventArgs e)
    {
        if (_isFullscreen) ToggleFullscreen();
        _isMiniPhoneMode = !_isMiniPhoneMode;
        if (_isMiniPhoneMode)
        {
            _savedWinWidth = Width;
            _savedWinHeight = Height;
            SelectNav("Display");
            SidebarPanel.IsVisible = false;
            RootGrid.ColumnDefinitions[0].Width = new GridLength(0);
            MainContentHost.Margin = new Thickness(0);
            MinWidth = 340;
            MinHeight = 560;
            Width = 400;
            Height = 760;
            Topmost = true;
            TbMiniPhoneBtn.Content = "Expand";
        }
        else
        {
            Topmost = false;
            SidebarPanel.IsVisible = true;
            RootGrid.ColumnDefinitions[0].Width = new GridLength(236);
            MainContentHost.Margin = new Thickness(22, 18);
            var (workW, workH) = GetLogicalWorkingArea();
            MinWidth = Math.Min(640, Math.Max(480, workW - 32));
            MinHeight = Math.Min(420, Math.Max(360, workH - 32));
            Width = Math.Clamp(_savedWinWidth, MinWidth, Math.Max(MinWidth, workW - 20));
            Height = Math.Clamp(_savedWinHeight, MinHeight, Math.Max(MinHeight, workH - 20));
            TbMiniPhoneBtn.Content = "Mini-Phone";
        }
    }

    private void NextGenPolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.EnableVncZlib = StudioZlibCheck.IsChecked == true;
        _cfg.EnableZeroCopyMemfd = StudioMemfdCheck.IsChecked == true;
        _cfg.AutoGuestTrimOnStop = StudioTrimOnStopCheck.IsChecked == true;
        if (ReferenceEquals(sender, StudioBiClipCheck))
        {
            ConfigStore.BeginSharingConsentReview(_cfg);
            _cfg.AutoBidirectionalClipboard = StudioBiClipCheck.IsChecked == true;
            _cfg.ClipboardReceiveConsent = _cfg.AutoBidirectionalClipboard;
            Interlocked.Increment(ref _clipboardEpoch);
            if (!_cfg.AutoBidirectionalClipboard)
            {
                _lastGuestClip = "";
                _clipHistory.ClearGuestItems();
                RefreshClipHistoryUi();
            }
            UpdateSharingReviewUi();
        }
        _cfg.EnableBalloonReclaim = StudioBalloonCheck.IsChecked == true;
        _cfg.InputSyncBroadcast = StudioInputSyncCheck.IsChecked == true;
        if (_cfg.InputSyncBroadcast)
            _inputSync.Start(Math.Max(0, (_cfg.AdbPort - 5557) / 10));
        else
            _inputSync.Stop();
        ConfigStore.Save(_cfg);
    }

    private async void RunTrimNow_Click(object? sender, RoutedEventArgs e) => await _vm.RunGuestTrimNowAsync(_cfg);

    private async void ReclaimRamNow_Click(object? sender, RoutedEventArgs e)
    {
        int target = Math.Max(1024, _cfg.RamMb / 2);
        await _vm.ReclaimBalloonRamAsync(target);
    }

    private void TileSideBySide_Click(object? sender, RoutedEventArgs e) => AppendLog(MultiWindowTiler.TileWindows(grid2x2: false));
    private void TileGrid2x2_Click(object? sender, RoutedEventArgs e) => AppendLog(MultiWindowTiler.TileWindows(grid2x2: true));

    private static async Task<bool> AwaitReviewAsync(Task<bool> result, CancellationTokenRegistration registration)
    {
        using (registration) return await result;
    }

    private async Task<string?> ChooseLanActionAsync(string title, string message, string? detail,
        IReadOnlyList<(string Key, string Label)> choices, CancellationToken ct = default)
    {
        if (ct.IsCancellationRequested || !IsVisible) return null;
        var panel = new StackPanel { Margin = new Thickness(20), Spacing = 12 };
        panel.Children.Add(new TextBlock { Text = message, TextWrapping = TextWrapping.Wrap });
        if (detail != null)
            panel.Children.Add(new TextBox { Text = detail, IsReadOnly = true, AcceptsReturn = true,
                TextWrapping = TextWrapping.Wrap, MaxHeight = 240 });
        var buttons = new WrapPanel { Orientation = Orientation.Horizontal };
        panel.Children.Add(buttons);
        var (dWorkW, dWorkH) = GetLogicalWorkingArea();
        var dialog = new Window
        {
            Title = title, Width = Math.Min(560, Math.Max(320, dWorkW - 40)), MaxHeight = Math.Max(280, dWorkH * 0.85),
            SizeToContent = SizeToContent.Height, CanResize = true,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            Content = new ScrollViewer { Content = panel, VerticalScrollBarVisibility = Avalonia.Controls.Primitives.ScrollBarVisibility.Auto, AllowAutoHide = false },
        };
        foreach (var choice in choices)
        {
            var button = new Button { Content = choice.Label, Margin = new Thickness(0, 0, 8, 8) };
            button.Click += (_, _) => dialog.Close(choice.Key);
            buttons.Children.Add(button);
        }
        var cancel = new Button { Content = Localization.T("lan_cancel"), Margin = new Thickness(0, 0, 8, 8) };
        cancel.Click += (_, _) => dialog.Close();
        buttons.Children.Add(cancel);
        using var reg = ct.Register(() => Dispatcher.UIThread.Post(() =>
        {
            if (dialog.IsVisible) dialog.Close();
        }));
        ct.ThrowIfCancellationRequested();
        return await dialog.ShowDialog<string?>(this);
    }

    private Task<string?> ChooseLanExposureAsync(bool remote) => ChooseLanActionAsync(
        Localization.T(remote ? "lan_remote_title" : "lan_qr_title"),
        Localization.T("lan_notice") + " " + Localization.T(remote ? "lan_remote_notice_suffix" : "lan_qr_notice_suffix"),
        null, [("local", Localization.T("lan_local_only")), ("lan", Localization.T("lan_share"))]);

    private void SetQrStatus(Func<string> text)
    {
        _qrStatusText = text;
        QrPairingStatusText.Text = text();
    }

    private void SetRemoteStatus(Func<string> text)
    {
        _remoteStatusText = text;
        RemoteViewUrlText.Text = text();
    }

    private void ResetQrPairing(string statusKey)
    {
        _qrServer.Stop();
        BtnToggleQrServer.Content = Localization.T("lan_start_qr");
        BtnCopyQrUrl.IsEnabled = false;
        QrCodeFrame.IsVisible = false;
        QrCodeImage.Source = null;
        SetQrStatus(() => Localization.T(statusKey));
    }

    private void ResetRemoteView(string statusKey)
    {
        _remoteViewServer.Stop();
        BtnToggleRemoteView.Content = Localization.T("lan_start_remote");
        SetRemoteStatus(() => Localization.T(statusKey));
        RemoteViewQrImage.Source = null;
    }

    private void StopLanServices(string reason)
    {
        ResetQrPairing(reason);
        ResetRemoteView(reason);
    }

    private async Task<bool> ReviewLanPayloadAsync(string kind, string value, LanGuestLease guest, CancellationToken ct)
    {
        if (ct.IsCancellationRequested || !guest.IsReady || !IsVisible) return false;
        string? choice;
        var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
        var run = GuestTelosInstaller.ForPort(adb, guest.Port);
        if (kind == "text")
        {
            var choices = new List<(string, string)> { ("copy", Localization.T("lan_copy_host")) };
            bool web = LanSessionSafety.TryWebUri(value, out var uri);
            if (web)
                choices.Add(("open", Localization.T("lan_open_android")));
            else if (LanSessionSafety.TryGuestText(value, out _))
                choices.Add(("type", Localization.T("lan_type_android")));
            var warning = web
                ? (Localization.T("lan_destination_host") + " ") + uri!.IdnHost +
                    (uri.Scheme == "http" ? ("\n" + Localization.T("lan_http_warning")) : "")
                : Localization.T("lan_review_text");
            choice = await ChooseLanActionAsync(Localization.T("lan_qr_title"), warning, value, choices, ct);
            ct.ThrowIfCancellationRequested();
            if (!guest.IsReady || choice == null) return false;
            if (choice == "copy")
            {
                var clip = TopLevel.GetTopLevel(this)?.Clipboard;
                if (clip == null) return false;
                await clip.SetTextAsync(value);
            }
            else if (choice == "open" && web)
            {
                var result = await run(["shell", "am", "start", "-W", "-a", "android.intent.action.VIEW", "-d",
                    VmHostSafety.AdbShellQuote(value)], TimeSpan.FromSeconds(15), ct);
                if (result.ExitCode != 0 || !result.Stdout.Split('\n', StringSplitOptions.TrimEntries).Contains("Status: ok") ||
                    result.Stderr.Contains("Error", StringComparison.OrdinalIgnoreCase)) return false;
            }
            else if (choice == "type" && LanSessionSafety.TryGuestText(value, out var encoded))
            {
                var result = await run(["shell", "input", "text", VmHostSafety.AdbShellQuote(encoded)], TimeSpan.FromSeconds(15), ct);
                if (result.ExitCode != 0) return false;
            }
            else return false;
            SetQrStatus(() => Localization.T("lan_text_done"));
            return true;
        }

        if (kind != "file" || !File.Exists(value)) return false;
        var name = Path.GetFileName(value);
        if (!VmHostSafety.IsSafeSharedName(name)) return false;
        bool apk = name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase);
        var id = Guid.NewGuid().ToString("N");
        string acceptedDirectory = Path.Combine(ConfigStore.ResolveDataRoot(_cfg), "handoff", "accepted", id);
        var guestDir = "/sdcard/Download/TelosShared/" + id;
        var fileChoices = new List<(string, string)>
        {
            ("save", apk ? Localization.T("lan_keep_apk")
                : Localization.T("lan_keep_host"))
        };
        if (!apk) fileChoices.Add(("transfer", Localization.T("lan_send_android")));
        choice = await ChooseLanActionAsync(Localization.T("lan_qr_title"),
            apk ? Localization.T("lan_apk_notice")
                : Localization.T("lan_review_file"),
            $"{name} ({new FileInfo(value).Length.ToString("N0", System.Globalization.CultureInfo.GetCultureInfo(Localization.CurrentCode))} {Localization.T("lan_bytes")})\n{Localization.T("lan_host")} {acceptedDirectory}" +
                (apk ? "" : $"\n{Localization.T("lan_android")} {guestDir}"), fileChoices, ct);
        ct.ThrowIfCancellationRequested();
        if (!guest.IsReady || choice == null) return false;
        if (choice == "save")
        {
            var destination = Path.Combine(acceptedDirectory, name);
            await VmHostSafety.AtomicCopyAsync(value, destination, overwrite: false, ct);
            SetQrStatus(() => Localization.T("lan_saved_host") + " " + destination);
            if (apk)
            {
                bool scanConfirmed = true;
                try { AppendLog(await Task.Run(() => ApkPreflightScanner.Inspect(destination).ToSummaryLine(), ct)); }
                catch { scanConfirmed = false; }
                SetQrStatus(() => Localization.T("lan_saved_host") + " " + destination +
                    (scanConfirmed ? "" : "\n" + Localization.T("lan_apk_scan_unknown")) + "\n" +
                    Localization.T("lan_apk_explicit"));
            }
        }
        else if (choice == "transfer" && !apk)
        {
            var mkdir = await run(["shell", "mkdir", "-p", guestDir], TimeSpan.FromSeconds(15), ct);
            if (mkdir.ExitCode != 0 || !guest.IsReady) return false;
            string partial = guestDir + (name.Equals(".incoming.part", StringComparison.OrdinalIgnoreCase)
                ? "/.incoming-file.part" : "/.incoming.part"), final = guestDir + "/" + name;
            bool published = false;
            try
            {
                var result = await run(["push", value, partial], TimeSpan.FromMinutes(2), ct);
                if (result.ExitCode != 0 || !guest.IsReady) return false;
                ct.ThrowIfCancellationRequested();
                var publish = await run(["shell", "mv", VmHostSafety.AdbShellQuote(partial), VmHostSafety.AdbShellQuote(final)],
                    TimeSpan.FromSeconds(15), ct);
                if (publish.ExitCode != 0 || !guest.IsReady) return false;
                published = true;
                SetQrStatus(() => Localization.T("lan_transferred") + " " + final);
            }
            finally
            {
                if (!published)
                {
                    bool cleaned = false;
                    // Only the generated staging filename in this captured guest.
                    // Never clean up via a replacement VM or after request cancellation.
                    if (!ct.IsCancellationRequested && guest.IsReady)
                    {
                        try
                        {
                            var cleanup = await run(["shell", "rm", "-f", VmHostSafety.AdbShellQuote(partial)],
                                TimeSpan.FromSeconds(5), ct);
                            cleaned = cleanup.ExitCode == 0;
                        }
                        catch { }
                    }
                    if (_qrServer.IsRunning)
                        SetQrStatus(() => cleaned
                            ? Localization.T("lan_partial_cleaned")
                            : Localization.T("lan_partial_remain") + " " + partial);
                }
            }
        }
        else return false;
        return true;
    }

    private async void ToggleQrHandoff_Click(object? sender, RoutedEventArgs e)
    {
        if (_qrServer.IsRunning) { ResetQrPairing("lan_stopped"); return; }
        var guest = _vm.CaptureLanGuest();
        if (guest == null) { ResetQrPairing("lan_start_wait"); return; }
        BtnToggleQrServer.IsEnabled = false;
        try
        {
            var choice = await ChooseLanExposureAsync(remote: false);
            if (choice == null || !guest.IsReady) return;
            var (_, qrBmp) = _qrServer.Start(guest, choice == "lan");
            QrCodeImage.Source = qrBmp;
            QrCodeFrame.IsVisible = qrBmp != null;
            BtnToggleQrServer.Content = Localization.T("lan_stop_qr");
            BtnCopyQrUrl.IsEnabled = true;
            SetQrStatus(() => Localization.T("lan_active_status") + " · " + _qrServer.PairingUrl);
            AppendLog(Localization.T("lan_qr_started"));
        }
        catch { ResetQrPairing("lan_qr_start_fail"); }
        finally { BtnToggleQrServer.IsEnabled = true; }
    }

    private async void CopyQrUrl_Click(object? sender, RoutedEventArgs e)
    {
        var url = _qrServer.PairingUrl;
        if (string.IsNullOrEmpty(url)) return;
        try
        {
            var clip = TopLevel.GetTopLevel(this)?.Clipboard;
            if (clip != null) await clip.SetTextAsync(url);
        }
        catch { }
    }

    private async void InstallCatalogApp_Click(object? sender, RoutedEventArgs e)
    {
        var id = (CatalogAppsList.SelectedItem as ListBoxItem)?.Tag as string;
        var entry = CuratedAppCatalog.Apps.FirstOrDefault(a => a.Id == id);
        if (entry == null) return;
        BtnInstallCatalogApp.IsEnabled = false;
        try
        {
            var apkPath = await CuratedAppCatalog.DownloadApkAsync(entry, _cfg, new Progress<string>(AppendLog));
            AppendLog(ApkPreflightScanner.Inspect(apkPath).ToSummaryLine());
            if (_vm.IsRunning && _vm.AdbReady)
                await _vm.PushFileToAndroidAsync(_cfg, apkPath);
            else
            {
                AppendLog(string.Format(Localization.T("p5_downloaded"), entry.Name, apkPath));
            }
        }
        catch (Exception ex)
        {
            AppendLog($"Catalog install error ({entry.Name}): {ex.Message}");
        }
        finally
        {
            BtnInstallCatalogApp.IsEnabled = true;
        }
    }

    private void RefreshGuestNetworkUi()
    {
        var requested = GuestNetworkPolicy.Resolve(_cfg.NetworkThrottleProfile, _cfg.VpnKillSwitchEnabled);
        _syncingGuestNetworkUi = true;
        try { SyncComboTag(NetThrottleCombo, GuestNetworkPolicy.ProfileId(requested)); }
        finally { _syncingGuestNetworkUi = false; }
        GuestNetworkModeStatusText.Text = GuestNetworkPolicy.Status(requested, _vm.ActiveGuestNetworkMode);
    }

    private void NetThrottle_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing || _syncingGuestNetworkUi) return;
        if (NetThrottleCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string prof)
        {
            var requested = GuestNetworkPolicy.Resolve(prof, legacyIsolation: false);
            _cfg.NetworkThrottleProfile = GuestNetworkPolicy.ProfileId(requested);
            _cfg.VpnKillSwitchEnabled = requested == GuestNetworkMode.Isolated;
            ConfigStore.Save(_cfg);
            RefreshGuestNetworkUi();
            AppendLog(GuestNetworkPolicy.Status(requested, _vm.ActiveGuestNetworkMode));
        }
    }

    private async void ToggleNetBlock_Click(object? sender, RoutedEventArgs e)
    {
        var pkg = NetRulePkgBox.Text?.Trim() ?? string.Empty;
        if (!AutoProfileStore.IsValidPackage(pkg))
        {
            NetRuleStatusText.Text = "Enter a valid Android package name.";
            return;
        }
        var rules = PerAppNetworkControl.Load(_cfg);
        var existing = rules.FirstOrDefault(r => string.Equals(r.PackageName, pkg, StringComparison.OrdinalIgnoreCase));
        var newRule = new AppNetRule { PackageName = pkg, Blocked = existing == null || !existing.Blocked };
        rules.RemoveAll(r => string.Equals(r.PackageName, pkg, StringComparison.OrdinalIgnoreCase));
        rules.Add(newRule);
        PerAppNetworkControl.Save(_cfg, rules);
        if (_vm.AdbReady)
        {
            var msg = await PerAppNetworkControl.ApplyRuleToGuestAsync(_cfg.AdbPort, newRule);
            NetRuleStatusText.Text = msg;
            AppendLog(msg);
        }
        else
        {
            NetRuleStatusText.Text = NetText.T(newRule.Blocked ? NetId.BackgroundSavedRestrict : NetId.BackgroundSavedRemove, pkg);
        }
    }

    // --- Perfection Pack Handlers ---
    private async void TbPrivacyShutter_Click(object? sender, RoutedEventArgs e)
    {
        _cfg.PrivacyShutterActive = !_cfg.PrivacyShutterActive;
        ConfigStore.Save(_cfg);
        TbPrivacyShutterBtn.Content = _cfg.PrivacyShutterActive ? "Cam/Mic: OFF" : "Cam/Mic: ON";
        if (_vm.AdbReady)
        {
            var msg = await PrivacyShutterHelper.SetShutterAsync(_cfg.AdbPort, _cfg.PrivacyShutterActive);
            PerfStatusText.Text = msg;
            AppendLog(msg);
        }
        else
        {
            PerfStatusText.Text = _cfg.PrivacyShutterActive ? "Privacy shutter armed (will apply on boot)." : "Privacy shutter disabled.";
        }
    }

    private void TbKeymapEdit_Click(object? sender, RoutedEventArgs e)
    {
        _isKeymapEditMode = !_isKeymapEditMode;
        KeymapOverlayCanvas.IsVisible = _isKeymapEditMode;
        TbKeymapEditBtn.Content = _isKeymapEditMode ? "Done Keys" : "Edit Keys";
        if (_isKeymapEditMode)
        {
            _cfg.EnableKeymapper = true;
            StudioKeymapperCheck.IsChecked = true;
            ConfigStore.Save(_cfg);
            RenderKeymapOverlayPins();
        }
    }

    private void RenderKeymapOverlayPins()
    {
        KeymapOverlayCanvas.Children.Clear();
        double cw = KeymapOverlayCanvas.Bounds.Width > 10 ? KeymapOverlayCanvas.Bounds.Width : VmDisplayHost.Bounds.Width;
        double ch = KeymapOverlayCanvas.Bounds.Height > 10 ? KeymapOverlayCanvas.Bounds.Height : VmDisplayHost.Bounds.Height;
        if (cw < 20 || ch < 20) return;

        foreach (var km in _keymaps)
        {
            var pin = new Border
            {
                Background = SolidColorBrush.Parse("#DD4F46E5"),
                BorderBrush = SolidColorBrush.Parse("#E0E7FF"),
                BorderThickness = new Thickness(1.5),
                CornerRadius = new CornerRadius(14),
                Padding = new Thickness(8, 3),
                Child = new TextBlock { Text = km.Key, Foreground = Brushes.White, FontSize = 11, FontWeight = FontWeight.Bold }
            };
            Canvas.SetLeft(pin, Math.Clamp(km.NormX * cw - 18, 2, cw - 40));
            Canvas.SetTop(pin, Math.Clamp(km.NormY * ch - 12, 2, ch - 28));
            KeymapOverlayCanvas.Children.Add(pin);
        }
    }

    private void KeymapOverlay_PointerPressed(object? sender, PointerPressedEventArgs e)
    {
        if (!_isKeymapEditMode) return;
        var pos = e.GetPosition(KeymapOverlayCanvas);
        double cw = Math.Max(1, KeymapOverlayCanvas.Bounds.Width);
        double ch = Math.Max(1, KeymapOverlayCanvas.Bounds.Height);
        double nx = Math.Clamp(pos.X / cw, 0.02, 0.98);
        double ny = Math.Clamp(pos.Y / ch, 0.02, 0.98);

        // Move the nearest existing pin to the clicked spot and persist immediately
        if (_keymaps.Count > 0)
        {
            var nearest = _keymaps.OrderBy(k => Math.Pow(k.NormX - nx, 2) + Math.Pow(k.NormY - ny, 2)).First();
            nearest.NormX = nx;
            nearest.NormY = ny;
            InputAutomation.SaveKeymaps(_cfg, _keymaps);
            RenderKeymapOverlayPins();
            PerfStatusText.Text = $"Moved key '{nearest.Key}' → ({nx:P0}, {ny:P0}).";
        }
    }

    private async void TbPullFile_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfStatusText.Text = "Start VM and wait for ADB first."; return; }
        var msg = await MediaDropAndPullHelper.PullLatestGuestFileAsync(_cfg);
        PerfStatusText.Text = msg;
        AppendLog(msg);
    }

    private void PerfectionPolicy_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.DynamicAutoResize = PerfAutoResizeCheck.IsChecked == true;
        _cfg.AutoMuteOnHostCall = PerfAutoMuteCallCheck.IsChecked == true;
        _cfg.GamepadBridgeEnabled = PerfGamepadBridgeCheck.IsChecked == true;
        ConfigStore.Save(_cfg);

        _audioFocus.Enabled = _cfg.AutoMuteOnHostCall;
        if (_cfg.GamepadBridgeEnabled && _vm.AdbReady)
            _gamepadBridge.Start(_cfg.AdbPort);
        else
            _gamepadBridge.Stop();

    }

    private void PerfScaleQuality_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (PerfScaleQualityCombo.SelectedItem is ComboBoxItem ci && ci.Tag is string q)
        {
            _cfg.VncScaleQuality = q;
            ConfigStore.Save(_cfg);
            ApplyScaleQuality(q);
        }
    }

    private void ApplyScaleQuality(string q)
    {
        var mode = q switch
        {
            "fast" => BitmapInterpolationMode.LowQuality,
            "balanced" => BitmapInterpolationMode.MediumQuality,
            _ => BitmapInterpolationMode.HighQuality
        };
        RenderOptions.SetBitmapInterpolationMode(VmScreenImage, mode);
    }

    private async void ResetWmSize_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfStatusText.Text = "Start VM and wait for ADB first."; return; }
        var msg = await DynamicDisplayResizer.ResetAsync(_cfg.AdbPort);
        PerfStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void SoftRestartUi_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfStatusText.Text = "Start VM and wait for ADB first."; return; }
        WatchdogAlertBanner.IsVisible = false;
        var msg = await VmWatchdog.SoftRestartAndroidUiAsync(_cfg.AdbPort);
        PerfStatusText.Text = msg;
        AppendLog(msg);
    }

    private void DismissWatchdog_Click(object? sender, RoutedEventArgs e)
    {
        _watchdogDismissed = true;
        WatchdogAlertBanner.IsVisible = false;
    }

    private async void ExportCrashBundle_Click(object? sender, RoutedEventArgs e)
    {
        var dir = Path.Combine(_cfg.SharedFolderPath, "Diagnostics");
        Directory.CreateDirectory(dir);
        var outZip = Path.Combine(dir, $"telos-crash-{DateTime.Now:yyyyMMdd-HHmmss}.zip");
        var msg = await VmWatchdog.ExportCrashBundleZipAsync(_cfg, ActivityLogBox.Text ?? string.Empty, outZip, _vm.AdbReady);
        PerfStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void CompactDiskOffline_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { PerfStatusText.Text = "Stop the VM before compacting qcow2 disk."; return; }
        PerfStatusText.Text = "Compacting qcow2 disk (safe atomic swap)...";
        var msg = await DiskCompactAndPrecheck.CompactDiskOfflineAsync(_cfg);
        PerfStatusText.Text = msg;
        AppendLog(msg);
        RefreshStorageStats();
    }

    private void RefreshNamedSnapshotsList()
    {
        NamedSnapsList.Items.Clear();
        foreach (var entry in NamedSnapshotManager.List(_cfg))
            NamedSnapsList.Items.Add(entry);
    }

    private async void SaveNamedSnapWithThumb_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.IsRunning) { NamedSnapStatusText.Text = "Start the VM to save a named snapshot."; return; }
        var tag = string.IsNullOrWhiteSpace(NamedSnapTagBox.Text) ? $"snap-{DateTime.Now:yyyyMMdd-HHmm}" : NamedSnapTagBox.Text.Trim();
        var msg = await _vm.SaveNamedSnapshotWithThumbAsync(_cfg, tag);
        NamedSnapStatusText.Text = msg;
        AppendLog(msg);
        RefreshNamedSnapshotsList();
    }

    private void NamedSnapsList_SelectionChanged(object? sender, SelectionChangedEventArgs e)
    {
        if (NamedSnapsList.SelectedItem is NamedSnapshotEntry entry)
        {
            var thumb = NamedSnapshotManager.GetThumbPath(_cfg, entry);
            NamedSnapThumbImage.Source = thumb != null ? new Bitmap(thumb) : null;
        }
    }

    private async void LoadNamedSnap_Click(object? sender, RoutedEventArgs e)
    {
        if (NamedSnapsList.SelectedItem is not NamedSnapshotEntry entry) return;
        if (!_vm.IsRunning) { NamedSnapStatusText.Text = "Start the VM first."; return; }
        var msg = await _vm.LoadSnapshotAsync(entry.Tag);
        NamedSnapStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void DeleteNamedSnapWithThumb_Click(object? sender, RoutedEventArgs e)
    {
        if (NamedSnapsList.SelectedItem is not NamedSnapshotEntry entry) return;
        if (!_vm.IsRunning || _vm.IsTransitioning) { NamedSnapStatusText.Text = "Start the VM before deleting a snapshot."; return; }
        var result = await _vm.DeleteSnapshotAsync(entry.Tag);
        if (QemuMonitorClient.IsError(result)) { NamedSnapStatusText.Text = result; return; }
        NamedSnapshotManager.DeleteMeta(_cfg, entry.Tag);
        NamedSnapThumbImage.Source = null;
        RefreshNamedSnapshotsList();
        NamedSnapStatusText.Text = $"Deleted snapshot '{entry.Tag}'.";
    }

    private void ExportTvm_Click(object? sender, RoutedEventArgs e)
    {
        var dir = Path.Combine(_cfg.SharedFolderPath, "Bundles");
        Directory.CreateDirectory(dir);
        var outPath = Path.Combine(dir, $"telos-profile-{DateTime.Now:yyyyMMdd-HHmm}.tvm");
        var msg = NamedSnapshotManager.ExportPortableTvm(_cfg, outPath);
        NamedSnapStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void ImportTvm_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || _vm.IsTransitioning) { AppendLog(Localization.T("msg_stop_first")); return; }
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = "Import Portable .tvm Profile Bundle",
            AllowMultiple = false
        });
        var path = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(path)) return;
        try
        {
            var msg = NamedSnapshotManager.ImportPortableTvm(_cfg, path);
            _cfg = ConfigStore.Load();
            ApplyConfigToUi();
            NamedSnapStatusText.Text = msg;
            AppendLog(msg);
        }
        catch (Exception ex) { NamedSnapStatusText.Text = $"Import failed: {ex.Message}"; }
    }

    private async void ApplyBatterySensor_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfSensorsStatusText.Text = "Start VM first."; return; }
        int pct = (int)Math.Round(SensorBatterySlider.Value);
        bool chg = SensorChargingCheck.IsChecked == true;
        var msg = await VirtualSensorsHelper.SetBatteryChargingAsync(_cfg.AdbPort, pct, chg);
        PerfSensorsStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void ToggleRotLock_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfSensorsStatusText.Text = "Start VM first."; return; }
        _rotLocked = !_rotLocked;
        if (_rotLocked) _rotAngleIdx = (_rotAngleIdx + 1) % 4;
        var msg = await VirtualSensorsHelper.SetRotationLockAsync(_cfg.AdbPort, _rotLocked, _rotAngleIdx);
        PerfSensorsStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void PlayGpxRoute_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfSensorsStatusText.Text = "Start VM first."; return; }
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Select GPX Route File", AllowMultiple = false });
        var path = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(path)) return;
        try
        {
            var pts = VirtualSensorsHelper.ParseGpxRoute(path);
            if (pts.Count == 0) { PerfSensorsStatusText.Text = "No waypoints found in GPX file."; return; }
            double speed = 1.0;
            if (GpxSpeedCombo.SelectedItem is ComboBoxItem ci && double.TryParse(ci.Tag?.ToString(), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var sp))
                speed = sp;
            _gpxCts?.Cancel();
            _gpxCts = new CancellationTokenSource();
            await VirtualSensorsHelper.PlayGpxRouteAsync(_cfg.AdbPort, pts, speed, s => Dispatcher.UIThread.Post(() => PerfSensorsStatusText.Text = s), _gpxCts.Token);
        }
        catch (OperationCanceledException) { PerfSensorsStatusText.Text = "GPX playback stopped."; }
        catch (Exception ex) { PerfSensorsStatusText.Text = $"GPX error: {ex.Message}"; }
    }

    private void StopGpxRoute_Click(object? sender, RoutedEventArgs e)
    {
        _gpxCts?.Cancel();
        PerfSensorsStatusText.Text = "GPX playback stopped.";
    }

    private async void ApplyGuestProxy_Click(object? sender, RoutedEventArgs e)
    {
        _cfg.GuestHttpProxy = ProxyHostPortBox.Text?.Trim() ?? string.Empty;
        ConfigStore.Save(_cfg);
        if (!_vm.AdbReady) { PerfSensorsStatusText.Text = "Proxy saved (will apply when VM boots)."; return; }
        var msg = await GuestProxyAndVpnHelper.ApplyHttpProxyAsync(_cfg.AdbPort, _cfg.GuestHttpProxy);
        PerfSensorsStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void PushCaCert_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfSensorsStatusText.Text = "Start VM first."; return; }
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Select CA Certificate (.crt/.pem/.cer)", AllowMultiple = false });
        var path = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(path)) return;
        var msg = await GuestProxyAndVpnHelper.PushCaCertAsync(_cfg.AdbPort, path);
        PerfSensorsStatusText.Text = msg;
        AppendLog(msg);
    }

    private async void MacroPlayPro_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PerfSensorsStatusText.Text = "Start VM first."; return; }
        if (_macroBuffer.Count == 0) _macroBuffer = InputAutomation.LoadMacro(_cfg);
        int loops = int.TryParse(MacroLoopsBox.Text, out var l) ? Math.Clamp(l, 1, 100) : 1;
        int jitter = int.TryParse(MacroJitterBox.Text, out var j) ? Math.Clamp(j, 0, 2000) : 0;
        PerfSensorsStatusText.Text = $"Playing {_macroBuffer.Count} action(s) × {loops} (jitter {jitter}ms)...";
        await _vm.PlayMacroAsync(_cfg, _macroBuffer, loops, jitter);
    }

    private void ExportMacro_Click(object? sender, RoutedEventArgs e)
    {
        var dir = Path.Combine(_cfg.SharedFolderPath, "Macros");
        Directory.CreateDirectory(dir);
        var outPath = Path.Combine(dir, $"telos-macro-{DateTime.Now:yyyyMMdd-HHmm}.json");
        InputAutomation.ExportMacro(_macroBuffer, outPath);
        PerfSensorsStatusText.Text = $"Exported macro: Macros/{Path.GetFileName(outPath)}";
    }

    private async void ImportMacro_Click(object? sender, RoutedEventArgs e)
    {
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Import Macro JSON", AllowMultiple = false });
        var path = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(path)) return;
        try
        {
            _macroBuffer = InputAutomation.ImportMacro(path);
            InputAutomation.SaveMacro(_cfg, _macroBuffer);
            PerfSensorsStatusText.Text = $"Imported {_macroBuffer.Count} macro action(s).";
        }
        catch (Exception ex) { PerfSensorsStatusText.Text = $"Macro import error: {ex.Message}"; }
    }

    private void ToggleLiveLogcat_Click(object? sender, RoutedEventArgs e)
    {
        if (_logcatStreamer.IsStreaming)
        {
            _logcatStreamer.Stop();
            BtnToggleLiveLogcat.Content = "Start Live Stream";
        }
        else
        {
            if (!_vm.AdbReady) { LiveLogcatOutputBox.Text = "Start VM and wait for ADB first."; return; }
            _logcatStreamer.Start(_cfg.AdbPort);
            BtnToggleLiveLogcat.Content = "Stop Stream";
        }
    }

    private void LogcatFilter_Changed(object? sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        RefreshLiveLogcatUi();
    }

    private void RefreshLiveLogcatUi()
    {
        string level = (LogcatLevelCombo.SelectedItem as ComboBoxItem)?.Tag as string ?? "ALL";
        string search = LogcatSearchBox.Text ?? string.Empty;
        LiveLogcatOutputBox.Text = _logcatStreamer.GetFiltered(level, search, 120);
        LogcatCrashBadgeText.Text = $"Crashes: {_logcatStreamer.CrashCount}";
    }

    private async void CopyStacktrace_Click(object? sender, RoutedEventArgs e)
    {
        var trace = _logcatStreamer.ExtractLatestStacktrace();
        if (Clipboard != null) await Clipboard.SetTextAsync(trace);
        PerfStatusText.Text = "Copied latest crash stacktrace to clipboard.";
    }

    private void ClearLiveLogcat_Click(object? sender, RoutedEventArgs e) => _logcatStreamer.Clear();

    // --- Apex Pack Handlers (FPS Lock, H.264 Pro, Ctrl+K, Explorer, Sparklines, Task Mgr, Cloner, Phone Bridge, Benchmark) ---
    private void TbFpsLock_Click(object? sender, RoutedEventArgs e) => SetFpsLock(!_fpsLockActive);

    private void SetFpsLock(bool active)
    {
        _fpsLockActive = active;
        TbFpsLockBtn.Content = active ? "FPS: LOCKED" : "FPS Lock";
        VmDisplayHost.Cursor = active ? new Cursor(StandardCursorType.Cross) : Cursor.Default;
        if (active) VmDisplayHost.Focus();
        PerfStatusText.Text = active ? "FPS Pointer Lock ON — press Esc or Ctrl+Alt to release." : "FPS Pointer Lock released.";
    }

    private void TbScrcpyPro_Click(object? sender, RoutedEventArgs e)
    {
        if (_scrcpyProProc != null && !_scrcpyProProc.HasExited)
        {
            try { _scrcpyProProc.Kill(entireProcessTree: true); } catch { }
            _scrcpyProProc = null;
            TbScrcpyProBtn.Content = "H.264 Pro";
            PerfStatusText.Text = "Closed H.264 Pro stream.";
            return;
        }
        if (!_vm.AdbReady) { PerfStatusText.Text = "Start VM and wait for ADB before opening H.264 Pro."; return; }
        try
        {
            var topLeft = VmDisplayHost.PointToScreen(new Point(0, 0));
            int w = (int)Math.Round(VmDisplayHost.Bounds.Width * RenderScaling);
            int h = (int)Math.Round(VmDisplayHost.Bounds.Height * RenderScaling);
            _scrcpyProProc = ScrcpyProHelper.LaunchProOverlay(_cfg, topLeft.X, topLeft.Y, w, h,
                msg => Dispatcher.UIThread.Post(() => AppendLog(msg)));
            TbScrcpyProBtn.Content = "Stop H.264";
            PerfStatusText.Text = Localization.T("p5_pro_requested");
        }
        catch (Exception ex) { PerfStatusText.Text = $"H.264 Pro error: {ex.Message}"; }
    }

    private void OpenCommandPalette_Click(object? sender, RoutedEventArgs e) => OpenCommandPalette();

    private void OpenCommandPalette()
    {
        BuildCommandPaletteItems();
        PaletteSearchBox.Text = string.Empty;
        FilterPalette(string.Empty);
        CommandPaletteOverlay.IsVisible = true;
        Dispatcher.UIThread.Post(() => PaletteSearchBox.Focus());
    }

    private void CloseCommandPalette_Click(object? sender, RoutedEventArgs e) => CommandPaletteOverlay.IsVisible = false;

    private void CommandPaletteBackdrop_Pressed(object? sender, PointerPressedEventArgs e)
    {
        if (e.Source == CommandPaletteOverlay) CommandPaletteOverlay.IsVisible = false;
    }

    private void BuildCommandPaletteItems()
    {
        var items = new List<CommandPaletteItem>
        {
            new("nav_home", "Go to Dashboard", "Navigate", () => SelectNav("Home")),
            new("nav_display", "Go to Live VM Display", "Navigate", () => SelectNav("Display")),
            new("nav_studio", "Go to Pro Studio & Tweaks", "Navigate", () => SelectNav("Studio")),
            new("nav_updates", "Go to Updates", "Navigate", () => SelectNav("Updates")),
            new("nav_mode", "Go to Setup & Mode", "Navigate", () => SelectNav("Mode")),
            new("vm_start_stop", _vm.IsRunning ? "Stop Android VM" : "Start Android VM", "VM", () => StartStop_Click(this, new RoutedEventArgs())),
            new("vm_pause", _vm.IsPaused ? "Resume VM" : "Pause VM", "VM", () => TbPause_Click(this, new RoutedEventArgs())),
            new("vm_soft_ui", "Soft Restart Android UI (zygote)", "Recovery", () => SoftRestartUi_Click(this, new RoutedEventArgs())),
            new("vm_crash_zip", "Export Crash Diagnostic ZIP", "Recovery", () => ExportCrashBundle_Click(this, new RoutedEventArgs())),
            new("disp_fs", "Toggle Fullscreen (F11)", "Display", ToggleFullscreen),
            new("disp_pip", "Toggle Always-on-Top Mini-Phone PiP", "Display", () => TbMiniPhone_Click(this, new RoutedEventArgs())),
            new("disp_hud", "Toggle Live FPS/Kbps HUD", "Display", () => TbHud_Click(this, new RoutedEventArgs())),
            new("disp_fps", "Toggle FPS Pointer Lock", "Display", () => SetFpsLock(!_fpsLockActive)),
            new("disp_keys", "Toggle Visual Keymapper Editor", "Display", () => TbKeymapEdit_Click(this, new RoutedEventArgs())),
            new("disp_h264", "Toggle H.264 Pro Scrcpy Stream", "Display", () => TbScrcpyPro_Click(this, new RoutedEventArgs())),
            new("sec_shutter", "Toggle Camera/Mic Privacy Shutter", "Privacy", () => TbPrivacyShutter_Click(this, new RoutedEventArgs())),
            new("file_pull", "Pull Latest Photo/Download from Android", "Files", () => TbPullFile_Click(this, new RoutedEventArgs())),
            new("bench", "Run VM Speed & Health Benchmark", "Perf", () => RunVmBenchmark_Click(this, new RoutedEventArgs())),
            new("trim", "Trim All Android App Caches", "Perf", () => TaskTrimAll_Click(this, new RoutedEventArgs())),
            new("tile_side", "Tile Multi-Instance Side-by-Side", "Window", () => TileSideBySide_Click(this, new RoutedEventArgs())),
            new("tile_grid", "Tile Multi-Instance 2×2 Grid", "Window", () => TileGrid2x2_Click(this, new RoutedEventArgs())),
            new("ff_phone", "Form Factor: Phone 9:20", "Display", async () => { if (_vm.AdbReady) QuickControlsStatusText.Text = await FormFactorHelper.ApplyPresetAsync(_cfg.AdbPort, "phone"); }),
            new("ff_fold", "Form Factor: Foldable", "Display", async () => { if (_vm.AdbReady) QuickControlsStatusText.Text = await FormFactorHelper.ApplyPresetAsync(_cfg.AdbPort, "fold"); }),
            new("ff_tablet", "Form Factor: Tablet 4:3", "Display", async () => { if (_vm.AdbReady) QuickControlsStatusText.Text = await FormFactorHelper.ApplyPresetAsync(_cfg.AdbPort, "tablet"); }),
            new("ff_desktop", "Form Factor: Desktop 16:9", "Display", async () => { if (_vm.AdbReady) QuickControlsStatusText.Text = await FormFactorHelper.ApplyPresetAsync(_cfg.AdbPort, "desktop"); }),
            new("qc_anim0", "Speed Boost: Disable Animations (0x)", "Perf", async () => { if (_vm.AdbReady) QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetAnimationScaleAsync(_cfg.AdbPort, 0.0); }),
            new("apk_backup", "Backup All User APKs", "Apps", () => BackupAllApks_Click(this, new RoutedEventArgs())),
            new("diag_selftest", "Run 1-Click Diagnostics Self-Test", "Recovery", () => { SelectNav("Advanced"); RunDiagnostics_Click(this, new RoutedEventArgs()); }),
            new("vm_self_update", "Check for Desktop VM & Telos Updates", "Updates", () => { SelectNav("Updates"); CheckTelosUpdate_Click(this, new RoutedEventArgs()); }),
        };
        foreach (var app in _guestApps.Take(25))
        {
            var pkg = app.PackageName;
            items.Add(new($"app_{pkg}", $"Launch {app.DisplayName}", "App", async () =>
            {
                if (_vm.AdbReady)
                {
                    var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
                    await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{_cfg.AdbPort}", "shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1" });
                }
            }));
        }
        _allPaletteItems = items;
    }

    private void FilterPalette(string query)
    {
        var q = query.Trim();
        var matches = string.IsNullOrEmpty(q)
            ? _allPaletteItems
            : _allPaletteItems.Where(i => i.Title.Contains(q, StringComparison.OrdinalIgnoreCase) || i.Category.Contains(q, StringComparison.OrdinalIgnoreCase)).ToList();
        PaletteResultsList.Items.Clear();
        foreach (var m in matches) PaletteResultsList.Items.Add(m);
        if (PaletteResultsList.Items.Count > 0) PaletteResultsList.SelectedIndex = 0;
    }

    private void PaletteSearch_Changed(object? sender, TextChangedEventArgs e) => FilterPalette(PaletteSearchBox.Text ?? string.Empty);

    private void PaletteSearch_KeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) { e.Handled = true; ExecuteSelectedPaletteItem(); }
        else if (e.Key == Key.Down && PaletteResultsList.Items.Count > 0) { e.Handled = true; PaletteResultsList.Focus(); }
    }

    private void PaletteResults_KeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter) { e.Handled = true; ExecuteSelectedPaletteItem(); }
    }

    private void PaletteResults_DoubleTapped(object? sender, RoutedEventArgs e) => ExecuteSelectedPaletteItem();

    private void ExecuteSelectedPaletteItem()
    {
        if (PaletteResultsList.SelectedItem is CommandPaletteItem item)
        {
            CommandPaletteOverlay.IsVisible = false;
            item.Execute();
        }
    }

    // Dual-Pane Guest File Explorer
    private async void ExplorerPreset_Click(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string dir)
        {
            ExplorerPathBox.Text = dir;
            await RefreshExplorerAsync();
        }
    }

    private async void ExplorerUp_Click(object? sender, RoutedEventArgs e)
    {
        var cur = GuestFileExplorerHelper.NormalizeSdcardPath(ExplorerPathBox.Text);
        if (cur == "/sdcard") return;
        int idx = cur.LastIndexOf('/');
        ExplorerPathBox.Text = idx > 7 ? cur[..idx] : "/sdcard";
        await RefreshExplorerAsync();
    }

    private async void ExplorerRefresh_Click(object? sender, RoutedEventArgs e) => await RefreshExplorerAsync();

    private async Task RefreshExplorerAsync()
    {
        if (!_vm.AdbReady) { ExplorerStatusText.Text = "Start VM first."; return; }
        var dir = GuestFileExplorerHelper.NormalizeSdcardPath(ExplorerPathBox.Text);
        ExplorerPathBox.Text = dir;
        var items = await GuestFileExplorerHelper.ListAsync(_cfg.AdbPort, dir);
        ExplorerListBox.Items.Clear();
        foreach (var it in items) ExplorerListBox.Items.Add(it);
        ExplorerStatusText.Text = $"{items.Count} item(s) in {dir}";
    }

    private async void ExplorerItem_DoubleTapped(object? sender, RoutedEventArgs e)
    {
        if (ExplorerListBox.SelectedItem is string name && name.EndsWith("/", StringComparison.Ordinal))
        {
            var cur = GuestFileExplorerHelper.NormalizeSdcardPath(ExplorerPathBox.Text);
            ExplorerPathBox.Text = $"{cur}/{name.TrimEnd('/')}";
            await RefreshExplorerAsync();
        }
    }

    private async void ExplorerUpload_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { ExplorerStatusText.Text = "Start VM first."; return; }
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Upload File to Android", AllowMultiple = false });
        var path = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(path)) return;
        ExplorerStatusText.Text = await MediaDropAndPullHelper.PushAndScanAsync(_cfg, path);
        await RefreshExplorerAsync();
    }

    private async void ExplorerPull_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady || ExplorerListBox.SelectedItem is not string item) return;
        ExplorerStatusText.Text = await GuestFileExplorerHelper.PullAsync(_cfg, ExplorerPathBox.Text ?? "/sdcard", item);
    }

    private async void ExplorerDelete_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady || ExplorerListBox.SelectedItem is not string item) return;
        ExplorerStatusText.Text = await GuestFileExplorerHelper.DeleteAsync(_cfg.AdbPort, ExplorerPathBox.Text ?? "/sdcard", item);
        await RefreshExplorerAsync();
    }

    private async void ExplorerRename_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady || ExplorerListBox.SelectedItem is not string item) return;
        var newName = ExplorerRenameBox.Text?.Trim() ?? string.Empty;
        ExplorerStatusText.Text = await GuestFileExplorerHelper.RenameAsync(_cfg.AdbPort, ExplorerPathBox.Text ?? "/sdcard", item, newName);
        await RefreshExplorerAsync();
    }

    // Live Resource Sparklines & Guest App Task Manager
    private async void RefreshTelemetry_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { TaskManagerStatusText.Text = "Start VM first."; return; }
        await SampleTelemetryOnlyAsync();
        var apps = await GuestTelemetryHelper.ListTopAppsAsync(_cfg.AdbPort);
        TaskManagerList.Items.Clear();
        foreach (var a in apps) TaskManagerList.Items.Add(a);
        TaskManagerStatusText.Text = $"Loaded {apps.Count} running app(s).";
    }

    private async Task SampleTelemetryOnlyAsync()
    {
        var snap = await GuestTelemetryHelper.SampleAsync(_cfg.AdbPort);
        if (snap == null) return;
        double netDelta = _lastNetRxKb > 0 ? Math.Max(0, snap.NetRxKbTotal - _lastNetRxKb) : 0;
        _lastNetRxKb = snap.NetRxKbTotal;
        TelemetrySummaryText.Text = $"RAM: {snap.RamUsedMb:F0}/{snap.RamTotalMb:F0} MB ({snap.RamUsedPct:F0}%)  ·  Load: {snap.Load1m:F2}  ·  Net RX Δ: {netDelta:F0} KB";

        _ramHistory.Add(snap.RamUsedPct);
        if (_ramHistory.Count > 24) _ramHistory.RemoveAt(0);
        _netHistory.Add(Math.Min(100, netDelta / 20.0));
        if (_netHistory.Count > 24) _netHistory.RemoveAt(0);

        RamSparkline.Points = BuildSparklinePoints(_ramHistory, 220, 34);
        NetSparkline.Points = BuildSparklinePoints(_netHistory, 220, 34);
    }

    private static Points BuildSparklinePoints(IReadOnlyList<double> values, double width, double height)
    {
        var pts = new Points();
        if (values.Count == 0) return pts;
        if (values.Count == 1)
        {
            double y = height - (Math.Clamp(values[0], 0, 100) / 100.0 * (height - 4)) - 2;
            pts.Add(new Point(0, y));
            pts.Add(new Point(width, y));
            return pts;
        }
        double step = width / (values.Count - 1);
        for (int i = 0; i < values.Count; i++)
        {
            double y = height - (Math.Clamp(values[i], 0, 100) / 100.0 * (height - 4)) - 2;
            pts.Add(new Point(i * step, y));
        }
        return pts;
    }

    private async void TaskForceStop_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady || TaskManagerList.SelectedItem is not GuestTaskItem item) return;
        TaskManagerStatusText.Text = await GuestTelemetryHelper.ForceStopAsync(_cfg.AdbPort, item.PackageName);
    }

    private async void TaskClearCache_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady || TaskManagerList.SelectedItem is not GuestTaskItem item) return;
        TaskManagerStatusText.Text = await GuestTelemetryHelper.ClearCacheAsync(_cfg.AdbPort, item.PackageName);
    }

    private async void TaskTrimAll_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { TaskManagerStatusText.Text = "Start VM first."; return; }
        TaskManagerStatusText.Text = await GuestTelemetryHelper.TrimAllCachesAsync(_cfg.AdbPort);
    }

    // Work Profile App Cloner & VM Health Benchmark
    private async void CreateWorkProfile_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { WorkProfileStatusText.Text = "Start VM first."; return; }
        WorkProfileStatusText.Text = await WorkProfileClonerHelper.EnsureWorkProfileAsync(_cfg.AdbPort);
    }

    private async void CloneAppWorkProfile_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { WorkProfileStatusText.Text = "Start VM first."; return; }
        WorkProfileStatusText.Text = await WorkProfileClonerHelper.CloneAndLaunchAsync(_cfg.AdbPort, ClonePkgBox.Text?.Trim() ?? string.Empty);
    }

    private async void RemoveWorkProfile_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { WorkProfileStatusText.Text = "Start VM first."; return; }
        WorkProfileStatusText.Text = await WorkProfileClonerHelper.RemoveWorkProfileAsync(_cfg.AdbPort);
    }

    private async void RunVmBenchmark_Click(object? sender, RoutedEventArgs e)
    {
        VmBenchmarkText.Text = "Running 16 MB disk R/W benchmark...";
        var res = await VmBenchmarkHelper.RunAsync(_cfg, _vm.LastBootMs, _vm.ActiveAccel);
        VmBenchmarkText.Text = res.Summary;
        AppendLog(res.Summary);
    }

    // Phone-to-VM App Cloner & Wi-Fi ADB Pairing
    private async void PhonePairWifi_Click(object? sender, RoutedEventArgs e)
    {
        PhoneBridgeStatusText.Text = await PhoneBridgeHelper.PairWifiAsync(PhoneWifiHostBox.Text ?? "", PhonePairCodeBox.Text ?? "");
    }

    private async void PhoneConnectWifi_Click(object? sender, RoutedEventArgs e)
    {
        PhoneBridgeStatusText.Text = await PhoneBridgeHelper.ConnectWifiAsync(PhoneWifiHostBox.Text ?? "");
        PhoneScan_Click(sender, e);
    }

    private async void PhoneScan_Click(object? sender, RoutedEventArgs e)
    {
        var phones = await PhoneBridgeHelper.ListExternalPhonesAsync(_cfg.AdbPort);
        ConnectedPhoneCombo.Items.Clear();
        foreach (var p in phones) ConnectedPhoneCombo.Items.Add(p);
        if (phones.Count > 0) ConnectedPhoneCombo.SelectedIndex = 0;
        PhoneBridgeStatusText.Text = phones.Count > 0 ? $"Found {phones.Count} phone(s)." : "No external phone detected (enable USB or Wireless Debugging).";
    }

    private async void PhoneSelected_Changed(object? sender, SelectionChangedEventArgs e)
    {
        if (ConnectedPhoneCombo.SelectedItem is not string serial) return;
        var apps = await PhoneBridgeHelper.ListPhoneAppsAsync(serial);
        PhoneAppsList.Items.Clear();
        foreach (var a in apps) PhoneAppsList.Items.Add(a);
        PhoneBridgeStatusText.Text = $"{apps.Count} user app(s) on {serial}";
    }

    private async void PhoneCloneApk_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { PhoneBridgeStatusText.Text = "Start the VM first."; return; }
        if (ConnectedPhoneCombo.SelectedItem is not string serial || PhoneAppsList.SelectedItem is not string pkg)
        {
            PhoneBridgeStatusText.Text = "Select a phone and an app to clone.";
            return;
        }
        PhoneBridgeStatusText.Text = $"Cloning {pkg} from {serial}...";
        PhoneBridgeStatusText.Text = await PhoneBridgeHelper.CloneApkFromPhoneToVmAsync(_cfg, serial, pkg);
    }

    // --- Nova Pack Handlers (Quick Controls, Form-Factor, Fleet, Batch APKs, Clipboard History, ADB Shell) ---
    private async void QcDark_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        _qcDark = !_qcDark;
        QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetDarkModeAsync(_cfg.AdbPort, _qcDark);
        BtnQcDark.Content = _qcDark ? "Dark: ON" : "Dark Mode";
    }

    private async void QcWifi_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        _qcWifi = !_qcWifi;
        QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetWifiAsync(_cfg.AdbPort, _qcWifi);
        BtnQcWifi.Content = _qcWifi ? "Wi-Fi: ON" : "Wi-Fi: OFF";
    }

    private async void QcAirplane_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        _qcAirplane = !_qcAirplane;
        QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetAirplaneModeAsync(_cfg.AdbPort, _qcAirplane);
        BtnQcAirplane.Content = _qcAirplane ? "Airplane: ON" : "Airplane";
    }

    private async void QcDnd_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        _qcDnd = !_qcDnd;
        QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetDndAsync(_cfg.AdbPort, _qcDnd);
        BtnQcDnd.Content = _qcDnd ? "DND: ON" : "DND";
    }

    private async void QcAnim_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        if (sender is Button b && double.TryParse(b.Tag?.ToString(), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var scale))
            QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetAnimationScaleAsync(_cfg.AdbPort, scale);
    }

    private async void QcFont_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        if (sender is Button b && double.TryParse(b.Tag?.ToString(), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out var scale))
            QuickControlsStatusText.Text = await AndroidQuickControlsHelper.SetFontScaleAsync(_cfg.AdbPort, scale);
    }

    private async void FormFactor_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QuickControlsStatusText.Text = "Start VM first."; return; }
        if (sender is Button b && b.Tag is string id)
        {
            var msg = await FormFactorHelper.ApplyPresetAsync(_cfg.AdbPort, id);
            QuickControlsStatusText.Text = msg;
            AppendLog(msg);
        }
    }

    private void FleetRefresh_Click(object? sender, RoutedEventArgs e)
    {
        var rows = VmFleetHelper.ListFleet(_cfg, _vm);
        FleetListBox.Items.Clear();
        foreach (var r in rows) FleetListBox.Items.Add(r);
        FleetBatchStatusText.Text = string.Format(Localization.T("fleet_summary"), rows.Count, rows.Count(r => r.Running), rows.Count(r => !r.Running));
    }

    private void FleetLaunch_Click(object? sender, RoutedEventArgs e)
    {
        if (FleetListBox.SelectedItem is not VmFleetRow row) return;
        VmInstanceManager.LaunchInstanceWindow(row.Name);
        FleetBatchStatusText.Text = $"Launching window for '{row.Name}'.";
    }

    private void FleetDelete_Click(object? sender, RoutedEventArgs e)
    {
        if (FleetListBox.SelectedItem is not VmFleetRow row) return;
        if (string.Equals(row.Name, "default", StringComparison.OrdinalIgnoreCase))
        {
            FleetBatchStatusText.Text = "Cannot delete default instance from Fleet.";
            return;
        }
        bool ok = VmInstanceManager.DeleteInstance(_cfg, row.Name);
        FleetRefresh_Click(sender, e);
        FleetBatchStatusText.Text = ok ? $"Deleted instance '{row.Name}'." : $"Could not delete '{row.Name}'.";
    }

    private async void BatchInstallApks_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { FleetBatchStatusText.Text = "Start VM first."; return; }
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions { Title = "Select APKs for Batch Install", AllowMultiple = true });
        var paths = files.Select(f => f.TryGetLocalPath()).Where(p => !string.IsNullOrEmpty(p)).Cast<string>().ToList();
        if (paths.Count == 0) return;
        FleetBatchStatusText.Text = await BatchApkHelper.InstallBatchAsync(_cfg.AdbPort, paths, s => Dispatcher.UIThread.Post(() => { FleetBatchStatusText.Text = s; AppendLog(s); }));
    }

    private async void BackupAllApks_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { FleetBatchStatusText.Text = "Start VM first."; return; }
        FleetBatchStatusText.Text = await BatchApkHelper.BackupAllUserApksAsync(_cfg, s => Dispatcher.UIThread.Post(() => FleetBatchStatusText.Text = s));
        AppendLog(FleetBatchStatusText.Text);
    }

    private void RefreshClipHistoryUi()
    {
        ClipHistoryList.Items.Clear();
        foreach (var item in _clipHistory.Items) ClipHistoryList.Items.Add(item);
    }

    private async void ClipHistCapture_Click(object? sender, RoutedEventArgs e)
    {
        var clip = TopLevel.GetTopLevel(this)?.Clipboard;
        var text = clip != null ? await clip.GetTextAsync() : null;
        if (_clipHistory.Add(text))
        {
            RefreshClipHistoryUi();
            ClipHistStatusText.Text = "Captured current host clipboard.";
        }
        else ClipHistStatusText.Text = Localization.T("p5_clip_empty");
    }

    private async void ClipHistPaste_Click(object? sender, RoutedEventArgs e)
    {
        if (!CanManuallyTypeClipboard()) { ClipHistStatusText.Text = Localization.T("p5_enable_manual"); return; }
        if (!_vm.AdbReady) { ClipHistStatusText.Text = "Start VM first."; return; }
        if (ClipHistoryList.SelectedItem is not string text) { ClipHistStatusText.Text = "Select an item to paste."; return; }
        ClipHistStatusText.Text = await ClipboardHistoryStore.SmartPasteToGuestAsync(_cfg.AdbPort, text);
    }

    private void ClipHistClear_Click(object? sender, RoutedEventArgs e)
    {
        _clipHistory.Clear();
        RefreshClipHistoryUi();
        ClipHistStatusText.Text = "Clipboard history cleared.";
    }

    private async void ShellQuick_Click(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string cmd)
        {
            ShellInputBox.Text = cmd;
            await ExecuteShellCommandAsync(cmd);
        }
    }

    private async void ShellRun_Click(object? sender, RoutedEventArgs e) => await ExecuteShellCommandAsync(ShellInputBox.Text ?? string.Empty);

    private async void ShellInput_KeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.Enter)
        {
            e.Handled = true;
            await ExecuteShellCommandAsync(ShellInputBox.Text ?? string.Empty);
        }
        else if (e.Key == Key.Up && _shellHistory.Count > 0)
        {
            e.Handled = true;
            _shellHistoryIndex = Math.Clamp(_shellHistoryIndex + 1, 0, _shellHistory.Count - 1);
            ShellInputBox.Text = _shellHistory[_shellHistory.Count - 1 - _shellHistoryIndex];
        }
        else if (e.Key == Key.Down && _shellHistory.Count > 0)
        {
            e.Handled = true;
            _shellHistoryIndex = Math.Max(-1, _shellHistoryIndex - 1);
            ShellInputBox.Text = _shellHistoryIndex >= 0 ? _shellHistory[_shellHistory.Count - 1 - _shellHistoryIndex] : string.Empty;
        }
    }

    private async Task ExecuteShellCommandAsync(string cmd)
    {
        if (!_vm.AdbReady) { ShellOutputBox.Text = "Start VM and wait for ADB first."; return; }
        var trimmed = cmd.Trim();
        if (string.IsNullOrEmpty(trimmed)) return;
        _shellHistory.Add(trimmed);
        if (_shellHistory.Count > 40) _shellHistory.RemoveAt(0);
        _shellHistoryIndex = -1;
        var outp = await GuestShellHelper.RunCommandAsync(_cfg.AdbPort, trimmed);
        ShellOutputBox.Text = $"$ {trimmed}{Environment.NewLine}{outp}{Environment.NewLine}{Environment.NewLine}{ShellOutputBox.Text}";
        if (ShellOutputBox.Text.Length > 12000) ShellOutputBox.Text = ShellOutputBox.Text[..12000];
        ShellInputBox.Text = string.Empty;
    }

    private async void ShellCopy_Click(object? sender, RoutedEventArgs e)
    {
        var clip = TopLevel.GetTopLevel(this)?.Clipboard;
        if (clip != null) await clip.SetTextAsync(ShellOutputBox.Text ?? string.Empty);
    }

    private void ShellClear_Click(object? sender, RoutedEventArgs e) => ShellOutputBox.Text = string.Empty;

    // --- Super Pack Handlers ---
    private async void ToggleRemoteView_Click(object? sender, RoutedEventArgs e)
    {
        if (_remoteViewServer.IsRunning) { ResetRemoteView("lan_stopped"); return; }
        var guest = _vm.CaptureLanGuest();
        if (guest == null) { ResetRemoteView("lan_start_wait"); return; }
        BtnToggleRemoteView.IsEnabled = false;
        try
        {
            var choice = await ChooseLanExposureAsync(remote: true);
            if (choice == null || !guest.IsReady) return;
            var (_, qrBmp) = _remoteViewServer.Start(guest, choice == "lan");
            BtnToggleRemoteView.Content = Localization.T("lan_stop_remote");
            SetRemoteStatus(() => Localization.T("lan_active_status") + " · " + _remoteViewServer.ActiveUrl);
            RemoteViewQrImage.Source = qrBmp;
            AppendLog(Localization.T("lan_remote_started"));
        }
        catch { ResetRemoteView("lan_remote_start_fail"); }
        finally { BtnToggleRemoteView.IsEnabled = true; }
    }

    private async void CopyRemoteViewUrl_Click(object? sender, RoutedEventArgs e)
    {
        var url = _remoteViewServer.ActiveUrl;
        if (string.IsNullOrEmpty(url)) return;
        try
        {
            var clip = TopLevel.GetTopLevel(this)?.Clipboard;
            if (clip != null) await clip.SetTextAsync(url);
        }
        catch { }
    }

    private void CreateSandbox_Click(object? sender, RoutedEventArgs e)
    {
        try
        {
            var (id, dir) = DisposableSandboxManager.CreateEphemeralConfig(_cfg);
            SandboxStatusText.Text = NetText.T(NetId.SandboxCreated, id, dir);
            AppendLog(SandboxStatusText.Text);
        }
        catch (Exception ex)
        {
            SandboxStatusText.Text = $"Sandbox error: {ex.Message}";
        }
    }

    private void WipeSandboxes_Click(object? sender, RoutedEventArgs e)
    {
        SandboxStatusText.Text = DisposableSandboxManager.DestroyAllSandboxes();
        AppendLog(SandboxStatusText.Text);
    }

    private async void ApplyBuiltInPreset_Click(object? sender, RoutedEventArgs e)
    {
        if (sender is not Button { Tag: string presetName }) return;
        var preset = PresetProfileManager.BuiltIns.FirstOrDefault(p => p.Name == presetName);
        if (preset == null) return;
        var msg = await PresetProfileManager.ApplyPresetAsync(_cfg, preset, _vm.AdbReady);
        PresetStatusText.Text = msg;
        ApplyConfigToUi();
        AppendLog(msg);
    }

    private async void ExportPreset_Click(object? sender, RoutedEventArgs e)
    {
        var file = await StorageProvider.SaveFilePickerAsync(new FilePickerSaveOptions
        {
            Title = "Export .tpreset Profile",
            SuggestedFileName = $"telos-{_cfg.PerformanceProfile}.tpreset",
            DefaultExtension = "tpreset"
        });
        if (file == null) return;
        var p = new TelosPresetProfile
        {
            Name = $"Telos {_cfg.PerformanceProfile}",
            PerformanceProfile = _cfg.PerformanceProfile,
            RamMb = _cfg.RamMb,
            CpuCores = _cfg.CpuCores,
            DisplayRefreshHz = _cfg.DisplayRefreshHz,
            VncScaleQuality = _cfg.VncScaleQuality,
            NetworkThrottleProfile = _cfg.NetworkThrottleProfile,
            PrivateDnsMode = _cfg.PrivateDnsMode,
            EcoModeEnabled = _cfg.EcoModeEnabled,
            PrivacyShutterActive = _cfg.PrivacyShutterActive,
            VpnKillSwitchEnabled = _cfg.VpnKillSwitchEnabled,
            EnableBalloonReclaim = _cfg.EnableBalloonReclaim,
        };
        PresetProfileManager.ExportPreset(p, file.Path.LocalPath);
        PresetStatusText.Text = $"Exported preset → {file.Name}";
    }

    private async void ImportPreset_Click(object? sender, RoutedEventArgs e)
    {
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = "Import .tpreset Profile",
            AllowMultiple = false,
            FileTypeFilter = new[] { new FilePickerFileType("Telos Preset") { Patterns = new[] { "*.tpreset", "*.json" } } }
        });
        if (files.Count == 0) return;
        try
        {
            var preset = PresetProfileManager.ImportPreset(files[0].Path.LocalPath);
            var msg = await PresetProfileManager.ApplyPresetAsync(_cfg, preset, _vm.AdbReady);
            PresetStatusText.Text = msg;
            ApplyConfigToUi();
            AppendLog(msg);
        }
        catch (Exception ex)
        {
            PresetStatusText.Text = $"Import failed: {ex.Message}";
        }
    }

    private async void RamGuardReclaim_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.IsRunning) { RamGuardStatusText.Text = "VM is stopped."; return; }
        await _vm.ReclaimBalloonRamAsync(Math.Max(1024, _cfg.RamMb / 2));
        if (_vm.AdbReady)
        {
            var adb = PlatformInfo.ResolveTool(PlatformInfo.AdbName);
            await GuestPowerTools.RunAdbAsync(adb, new[] { "-s", $"127.0.0.1:{_cfg.AdbPort}", "shell", "pm", "trim-caches", "4G" });
        }
        var freeMb = RamGuardAndRotationHelper.GetHostAvailableRamMb();
        RamGuardStatusText.Text = $"Reclaimed VM RAM & trimmed caches · Host free RAM: {freeMb:F0} MB";
    }

    private void RotateSnapshots_Click(object? sender, RoutedEventArgs e)
    {
        int keep = int.TryParse(SnapKeepCountBox.Text, out var k) ? k : 5;
        int removed = RamGuardAndRotationHelper.RotateOldSnapshots(_cfg, keep);
        RefreshNamedSnapshotsList();
        RamGuardStatusText.Text = $"Snapshot rotation complete: removed {removed} old snapshot(s), kept newest {Math.Clamp(keep, 1, 50)}.";
    }

    private async void MediaKey_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady || sender is not Button { Tag: string codeStr } || !int.TryParse(codeStr, out var code))
        {
            MediaStatusText.Text = "Start VM and wait for ADB first.";
            return;
        }
        MediaStatusText.Text = await ContinuityMediaHelper.SendMediaKeyAsync(_cfg.AdbPort, code, (sender as Button)?.Content?.ToString() ?? codeStr);
    }

    private async void ReadNowPlaying_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { MediaStatusText.Text = "Start VM and wait for ADB first."; return; }
        MediaStatusText.Text = await ContinuityMediaHelper.GetNowPlayingAsync(_cfg.AdbPort);
    }

    private async void QaMonkeyRun_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QaLabStatusText.Text = "Start VM and wait for ADB first."; return; }
        QaLabStatusText.Text = "Running Monkey crash hunt (150 events)...";
        QaLabStatusText.Text = await QaTestingLab.RunMonkeyCrashHunterAsync(_cfg.AdbPort, (QaPkgBox.Text ?? string.Empty).Trim(), 150);
    }

    private async void QaDeepLink_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QaLabStatusText.Text = "Start VM and wait for ADB first."; return; }
        QaLabStatusText.Text = await QaTestingLab.TestDeepLinkAsync(_cfg.AdbPort, QaDeepLinkBox.Text ?? string.Empty);
    }

    private async void QaSaveBaseline_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QaLabStatusText.Text = "Start VM and wait for ADB first."; return; }
        QaLabStatusText.Text = await QaTestingLab.CaptureAndCompareScreenshotAsync(_cfg, saveAsBaseline: true);
    }

    private async void QaCompareAfter_Click(object? sender, RoutedEventArgs e)
    {
        if (!_vm.AdbReady) { QaLabStatusText.Text = "Start VM and wait for ADB first."; return; }
        QaLabStatusText.Text = await QaTestingLab.CaptureAndCompareScreenshotAsync(_cfg, saveAsBaseline: false);
    }

    private async Task<bool> StopWithConfirmationAsync()
    {
        StopLanServices("lan_vm_stopped");
        try { await _vm.StopAsync(_cfg); return true; }
        catch (VmShutdownTimeoutException ex)
        {
            AppendLog(ex.Message);
            if (!IsVisible) { Show(); WindowState = WindowState.Normal; Activate(); }
            var (sWorkW, sWorkH) = GetLogicalWorkingArea();
            var dialog = new Window
            {
                Title = Localization.T("shutdown_force_title"),
                Width = Math.Min(480, Math.Max(320, sWorkW - 40)), MaxHeight = Math.Max(240, sWorkH * 0.80),
                SizeToContent = SizeToContent.Height, CanResize = true,
                WindowStartupLocation = WindowStartupLocation.CenterOwner
            };
            var keep = new Button { Content = Localization.T("shutdown_keep_running"), IsDefault = true, IsCancel = true };
            var force = new Button { Content = Localization.T("shutdown_force_confirm") };
            keep.Click += (_, _) => dialog.Close(false);
            force.Click += (_, _) => dialog.Close(true);
            dialog.Content = new StackPanel
            {
                Margin = new Thickness(20), Spacing = 16,
                Children =
                {
                    new TextBlock { Text = Localization.T("shutdown_force_body"), TextWrapping = TextWrapping.Wrap },
                    new StackPanel
                    {
                        Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Right,
                        Children = { keep, force }
                    }
                }
            };
            if (!await dialog.ShowDialog<bool>(this)) return false;
            await _vm.StopAsync(_cfg, forceAfterTimeout: true);
            return true;
        }
    }

    protected override async void OnClosing(WindowClosingEventArgs e)
    {
        if (!_allowCloseExit && _cfg.MinimizeToTrayOnClose && _vm.IsRunning && _trayIcon != null)
        {
            e.Cancel = true;
            StopLanServices("lan_hidden");
            Hide();
            _vm.SetIdleMode(true);
            if (_cfg.EnableBalloonReclaim)
                _ = _vm.ReclaimBalloonRamAsync(Math.Max(1024, _cfg.RamMb / 2));
            if (_cfg.EcoModeEnabled && !_vm.IsPaused)
                await _vm.PauseOrResumeAsync();
            GuestPowerTools.ShowHostToast("Telos Android VM", _cfg.EcoModeEnabled ? "Running in Tray (Eco Paused)." : "Running in System Tray — app shortcuts open instantly.");
            return;
        }
        if (_vm.IsRunning || _vm.IsTransitioning)
        {
            e.Cancel = true; // do not dispose a live VM while shutdown is pending
            if (_closingInProgress) return;
            _closingInProgress = true;
            try
            {
                if (await StopWithConfirmationAsync())
                {
                    _allowCloseExit = true;
                    Close();
                }
            }
            catch (Exception ex) { AppendLog(ex.Message); }
            finally { _closingInProgress = false; }
            return;
        }
        _autoHideTimer?.Stop();
        _hudTimer?.Stop();
        _resizeDebounceTimer?.Stop();
        _watchdogTimer?.Stop();
        _telemetryTimer?.Stop();
        _gpxCts?.Cancel();
        try { if (_scrcpyProProc != null && !_scrcpyProProc.HasExited) _scrcpyProProc.Kill(entireProcessTree: true); } catch { }
        _gamepadBridge.Dispose();
        _audioFocus.Dispose();
        _logcatStreamer.Dispose();
        _qrServer.Dispose();
        _remoteViewServer.Dispose();
        _inputSync.Dispose();
        if (_trayIcon != null) _trayIcon.IsVisible = false;
        _vm.Dispose();
        base.OnClosing(e);
    }

    private (double Width, double Height) GetLogicalWorkingArea()
    {
        try
        {
            var screen = Screens.ScreenFromWindow(this) ?? Screens.Primary;
            if (screen != null)
            {
                var scale = screen.Scaling > 0.1 ? screen.Scaling : 1.0;
                var wa = screen.WorkingArea;
                if (wa.Width > 0 && wa.Height > 0)
                    return (wa.Width / scale, wa.Height / scale);
            }
        }
        catch { }
        return (1280, 720);
    }

    private void ApplyAdaptiveWindowBounds()
    {
        try
        {
            var screen = Screens.ScreenFromWindow(this) ?? Screens.Primary;
            if (screen == null) return;
            var scale = screen.Scaling > 0.1 ? screen.Scaling : 1.0;
            var wa = screen.WorkingArea;
            var workW = wa.Width > 0 ? wa.Width / scale : 1280;
            var workH = wa.Height > 0 ? wa.Height / scale : 720;

            WizardCardBorder.MaxHeight = Math.Max(320, workH - 48);
            WizardCardBorder.MaxWidth = Math.Max(320, Math.Min(610, workW - 36));

            if (workW < 1024 || workH < 660)
            {
                MinWidth = Math.Min(640, Math.Max(480, workW - 24));
                MinHeight = Math.Min(420, Math.Max(360, workH - 24));
                WindowState = WindowState.Maximized;
                UpdateResponsiveLayout(workW);
                return;
            }

            var targetW = Math.Clamp(workW * 0.90, 640, Math.Min(1280, workW - 24));
            var targetH = Math.Clamp(workH * 0.88, 420, Math.Min(800, workH - 24));
            MinWidth = Math.Min(640, targetW);
            MinHeight = Math.Min(420, targetH);
            Width = targetW;
            Height = targetH;
            _savedWinWidth = targetW;
            _savedWinHeight = targetH;

            var pxX = wa.X + (int)Math.Round((wa.Width - targetW * scale) / 2.0);
            var pxY = wa.Y + (int)Math.Round((wa.Height - targetH * scale) / 2.0);
            Position = new PixelPoint(Math.Max(wa.X, pxX), Math.Max(wa.Y, pxY));
            UpdateResponsiveLayout(targetW);
        }
        catch { }
    }

    private void UpdateResponsiveLayout(double width)
    {
        if (_isMiniPhoneMode || _isFullscreen) return;
        if (width <= 0) return;

        if (width >= 1100)
        {
            RootGrid.ColumnDefinitions[0].Width = new GridLength(236);
            MainContentHost.Margin = new Thickness(22, 18);
        }
        else if (width >= 820)
        {
            RootGrid.ColumnDefinitions[0].Width = new GridLength(188);
            MainContentHost.Margin = new Thickness(14, 12);
        }
        else
        {
            RootGrid.ColumnDefinitions[0].Width = new GridLength(156);
            MainContentHost.Margin = new Thickness(10, 10);
        }
    }

    private static string Capitalize(string s) => string.IsNullOrEmpty(s) ? s : char.ToUpperInvariant(s[0]) + s[1..];
}
