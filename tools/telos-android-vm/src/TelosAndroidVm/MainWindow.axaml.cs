using System.IO;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform.Storage;
using Avalonia.Threading;

namespace Telos.AndroidVm;

public partial class MainWindow : Window
{
    private VmConfig _cfg;
    private readonly VmController _vm = new();
    private TelosUpdateInfo? _pendingTelosUpdate;
    private AndroidUpdateInfo? _pendingAndroidUpdate;
    private bool _isInitializing = true;

    public MainWindow()
    {
        InitializeComponent();
        _cfg = ConfigStore.Load();

        RepairHypervisor.IsVisible = OperatingSystem.IsWindows();
        LoadBrandIcons();
        AddHandler(DragDrop.DragOverEvent, OnDragOver);
        AddHandler(DragDrop.DropEvent, OnDrop);

        _vm.Log += msg => Dispatcher.UIThread.Post(() => AppendLog(msg));
        _vm.StateChanged += running => Dispatcher.UIThread.Post(() => UpdateVmStatusUi(running));

        PlatformBadgeText.Text = PlatformInfo.DisplayBadge;
        WizardSubtitleText.Text = $"Configured for {PlatformInfo.DisplayBadge} ({PlatformInfo.GuestArch} Android)";
        HomeArchText.Text = $"{PlatformInfo.GuestArch} · {PlatformInfo.PreferredApkAssetName}";
        AndroidOsCardTitle.Text = PlatformInfo.IsArm64
            ? "Android System OS (ARM64 Native)"
            : "Android System OS (BlissOS x86_64)";
        HomeRememberPwdCheck.Content = $"Remember ({SecretStore.BackendName})";
        WizRememberPwdCheck.Content = $"Remember password in {SecretStore.BackendName}";

        ApplyConfigToUi();
        SelectNav("Home");
        RefreshStorageStats();
        _isInitializing = false;

        if (!_cfg.SetupCompleted)
        {
            WizPortableRadio.IsChecked = ConfigStore.IsPortableFlagPresent || _cfg.InstallMode == "portable";
            WizInstalledRadio.IsChecked = !WizPortableRadio.IsChecked;
            WizAutoTelosCheck.IsChecked = _cfg.AutoUpdateTelos;
            WizAutoAndroidCheck.IsChecked = _cfg.AutoUpdateAndroid;
            WizardOverlay.IsVisible = true;
        }
        else
        {
            Opened += async (_, _) => await RunAutoUpdateChecksIfEnabledAsync();
        }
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
        HomeTelosVerText.Text = _cfg.CurrentTelosVersion == "0.0.0" ? "Latest" : $"v{_cfg.CurrentTelosVersion}";
        HomeAndroidVerText.Text = _cfg.CurrentAndroidVersion;
        HomeTelosAutoText.Text = _cfg.AutoUpdateTelos ? "Auto-update ON" : "Auto-update OFF";
        HomeTelosAutoText.Foreground = SolidColorBrush.Parse(_cfg.AutoUpdateTelos ? "#10B981" : "#9CA3AF");
        HomeAndroidAutoText.Text = _cfg.AutoUpdateAndroid ? "Auto-update ON" : "Auto-update OFF";
        HomeAndroidAutoText.Foreground = SolidColorBrush.Parse(_cfg.AutoUpdateAndroid ? "#10B981" : "#9CA3AF");
        HomeStorageEncText.Text = _cfg.VaultEncrypted ? "LUKS AES-256" : "Standard qcow2";

        AutoUpdateTelosCheck.IsChecked = _cfg.AutoUpdateTelos;
        AutoUpdateAndroidCheck.IsChecked = _cfg.AutoUpdateAndroid;
        AndroidChannelCombo.SelectedIndex = _cfg.AndroidChannel == "beta" ? 1 : 0;

        TelosUpdateStatusText.Text = $"Installed: {HomeTelosVerText.Text}";
        AndroidUpdateStatusText.Text = !string.IsNullOrWhiteSpace(_cfg.CustomAndroidImagePath)
            ? $"Custom image: {Path.GetFileName(_cfg.CustomAndroidImagePath)}"
            : $"Installed: {_cfg.CurrentAndroidId}";

        SettingsRamBox.Text = _cfg.RamMb.ToString();
        SettingsCpuBox.Text = _cfg.CpuCores.ToString();
        SettingsAdbPortBox.Text = _cfg.AdbPort.ToString();
        SettingsSharedFolderBox.Text = _cfg.SharedFolderPath;

        ModeDesktopShortcutCheck.IsChecked = _cfg.CreateDesktopShortcut;
        ModeAppMenuShortcutCheck.IsChecked = _cfg.CreateAppMenuShortcut;
        ModeDetailsText.Text =
            $"Platform: {PlatformInfo.DisplayBadge} ({PlatformInfo.HostRid})\n" +
            $"Mode: {Capitalize(_cfg.InstallMode)}\n" +
            $"App Directory: {ConfigStore.AppBaseDir}\n" +
            $"Data & Vault Root: {ConfigStore.ResolveDataRoot(_cfg)}\n" +
            $"Shared Folder Bridge: {_cfg.SharedFolderPath}";

        UpdateVmStatusUi(_vm.IsRunning);
    }

    private void UpdateVmStatusUi(bool running)
    {
        VmStatusDot.Fill = SolidColorBrush.Parse(running ? "#10B981" : "#6B7280");
        VmStatusLabel.Text = running ? "VM Running" : "VM Stopped";
        VmAccelLabel.Text = running ? $"Accel: {_vm.ActiveAccel}" : $"Accel: {PlatformInfo.AccelCandidates[0]}";
        StartStopBtn.Content = running ? "Stop Android VM" : "Start Android VM";
        StartStopBtn.Classes.Clear();
        StartStopBtn.Classes.Add(running ? "danger" : "emerald");
        OpenWindowBtn.IsEnabled = running;
        GrowDiskBtn.IsEnabled = !running;
        CompactDiskBtn.IsEnabled = !running;
    }

    private void RefreshStorageStats()
    {
        var stats = StorageEngine.GetStats(_cfg);
        var quotaGb = stats.Exists && stats.VirtualGb > 0 ? stats.VirtualGb : _cfg.DiskSizeGb;
        var usedGb = stats.Exists ? stats.ActualGb : 0;

        HomeStorageText.Text = $"{usedGb:F1} / {quotaGb:F0} GB";
        StorageSummaryTitle.Text = stats.Exists
            ? $"Actual footprint: {usedGb:F2} GB  /  Quota: {quotaGb:F0} GB"
            : $"Vault not created yet  ·  Selected quota: {_cfg.DiskSizeGb} GB";
        StorageEncryptionBadge.Text = (stats.Exists ? stats.Encrypted : _cfg.VaultEncrypted) ? "AES-256 LUKS" : "Standard qcow2";
        StorageUsageBar.Maximum = Math.Max(1, quotaGb);
        StorageUsageBar.Value = Math.Min(quotaGb, usedGb);
        StoragePathText.Text = $"Path: {stats.Path}";
        StorageTargetGbBox.Text = ((int)Math.Round(quotaGb)).ToString();
    }

    private void AppendLog(string message)
    {
        ActivityLogBox.Text += $"[{DateTime.Now:HH:mm:ss}] {message}{Environment.NewLine}";
        ActivityLogBox.CaretIndex = ActivityLogBox.Text?.Length ?? 0;
    }

    private void SelectNav(string tag)
    {
        PanelHome.IsVisible = tag == "Home";
        PanelUpdates.IsVisible = tag == "Updates";
        PanelStorage.IsVisible = tag == "Storage";
        PanelMode.IsVisible = tag == "Mode";
        PanelSettings.IsVisible = tag == "Settings";

        SetActive(NavHomeBtn, tag == "Home");
        SetActive(NavUpdatesBtn, tag == "Updates");
        SetActive(NavStorageBtn, tag == "Storage");
        SetActive(NavModeBtn, tag == "Mode");
        SetActive(NavSettingsBtn, tag == "Settings");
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
            SelectNav(tag);
            if (tag == "Storage") RefreshStorageStats();
        }
    }

    private void WizardFinish_Click(object? sender, RoutedEventArgs e)
    {
        var isPortable = WizPortableRadio.IsChecked == true;
        _cfg.InstallMode = isPortable ? "portable" : "installed";

        if (WizDiskSizeCombo.SelectedItem is ComboBoxItem item && int.TryParse(item.Tag?.ToString(), out var sizeGb))
            _cfg.DiskSizeGb = Math.Clamp(sizeGb, 16, 512);
        else
            _cfg.DiskSizeGb = 64;

        _cfg.VaultEncrypted = WizEncryptCheck.IsChecked == true;
        var pwd = WizPasswordBox.Text ?? string.Empty;
        if (_cfg.VaultEncrypted && string.IsNullOrEmpty(pwd))
        {
            AppendLog("Please enter a Vault password for AES-256 encryption (or uncheck encryption).");
            return;
        }

        _cfg.StoredSecretRef = WizRememberPwdCheck.IsChecked == true && !string.IsNullOrEmpty(pwd)
            ? SecretStore.Save(pwd)
            : null;
        if (!string.IsNullOrEmpty(pwd)) HomeVaultPassword.Text = pwd;

        _cfg.AutoUpdateTelos = WizAutoTelosCheck.IsChecked == true;
        _cfg.AutoUpdateAndroid = WizAutoAndroidCheck.IsChecked == true;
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

        ConfigStore.Save(_cfg);

        if (_cfg.CreateDesktopShortcut || _cfg.CreateAppMenuShortcut)
            PlatformInfo.InstallShortcuts(_cfg.CreateDesktopShortcut, _cfg.CreateAppMenuShortcut);

        WizardOverlay.IsVisible = false;
        ApplyConfigToUi();
        RefreshStorageStats();
        AppendLog($"Setup complete ({PlatformInfo.HostRid}, {_cfg.InstallMode}, {_cfg.DiskSizeGb} GB vault, auto-updates ON).");
        _ = RunAutoUpdateChecksIfEnabledAsync();
    }

    private async void StartStop_Click(object? sender, RoutedEventArgs e)
    {
        StartStopBtn.IsEnabled = false;
        try
        {
            if (_vm.IsRunning)
            {
                AppendLog("Stopping Android VM safely...");
                await _vm.StopAsync(_cfg);
                RefreshStorageStats();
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
            if (_vm.IsRunning)
            {
                await _vm.PushFileToAndroidAsync(_cfg, localPath);
            }
            else
            {
                var destDir = Path.Combine(_cfg.SharedFolderPath, "ToAndroid");
                Directory.CreateDirectory(destDir);
                File.Copy(localPath, Path.Combine(destDir, Path.GetFileName(localPath)), overwrite: true);
                AppendLog($"Queued for Android boot -> TelosShared/ToAndroid/{Path.GetFileName(localPath)}");
            }
        }
    }

    private async Task RunAutoUpdateChecksIfEnabledAsync()
    {
        if (_cfg.AutoUpdateTelos) await CheckTelosAsync();
        if (_cfg.AutoUpdateAndroid) await CheckAndroidAsync();
    }

    private async void CheckAllUpdates_Click(object? sender, RoutedEventArgs e)
    {
        await CheckTelosAsync();
        await CheckAndroidAsync();
    }

    private async void CheckTelosUpdate_Click(object? sender, RoutedEventArgs e) => await CheckTelosAsync();
    private async void CheckAndroidUpdate_Click(object? sender, RoutedEventArgs e) => await CheckAndroidAsync();

    private async Task CheckTelosAsync()
    {
        try
        {
            TelosUpdateStatusText.Text = "Checking GitHub Releases...";
            var info = await UpdateEngine.CheckTelosUpdateAsync(_cfg);
            _pendingTelosUpdate = info;
            InstallTelosBtn.IsEnabled = !string.IsNullOrEmpty(info.ApkUrl);
            TelosUpdateStatusText.Text = info.Available
                ? $"Update available: v{info.LatestVersion} ({PlatformInfo.PreferredApkAssetName})"
                : $"Up to date (latest: v{info.LatestVersion})";
        }
        catch (Exception ex)
        {
            TelosUpdateStatusText.Text = $"Check failed: {ex.Message}";
        }
    }

    private async Task CheckAndroidAsync()
    {
        try
        {
            AndroidUpdateStatusText.Text = $"Checking {PlatformInfo.GuestArch} ({_cfg.AndroidChannel}) channel...";
            var info = await UpdateEngine.CheckAndroidUpdateAsync(_cfg);
            _pendingAndroidUpdate = info;
            InstallAndroidBtn.IsEnabled = info.Available && !string.IsNullOrEmpty(info.ImageUrl);
            AndroidUpdateStatusText.Text = info.Available
                ? $"New Android build found: {info.Id}"
                : PlatformInfo.IsArm64
                    ? $"ARM64 channel ready ({info.Id}) — select a LineageOS/Cuttlefish .img anytime."
                    : $"Up to date: {_cfg.CurrentAndroidId}";
        }
        catch (Exception ex)
        {
            AndroidUpdateStatusText.Text = $"Check failed: {ex.Message}";
        }
    }

    private async void InstallTelosUpdate_Click(object? sender, RoutedEventArgs e)
    {
        if (_pendingTelosUpdate?.ApkUrl == null) return;
        UpdateProgressCard.IsVisible = true;
        try
        {
            var dest = Path.Combine(ConfigStore.ResolveDataRoot(_cfg), "updates", PlatformInfo.PreferredApkAssetName);
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateProgressLabel.Text = p.Status;
                UpdateProgressPct.Text = $"{p.Percent:F0}%";
            });
            await UpdateEngine.DownloadFileWithProgressAsync(_pendingTelosUpdate.ApkUrl, dest, null, progress);
            if (_vm.IsRunning) await _vm.PushFileToAndroidAsync(_cfg, dest);
            _cfg.CurrentTelosVersion = _pendingTelosUpdate.LatestVersion;
            ConfigStore.Save(_cfg);
            ApplyConfigToUi();
            AppendLog($"Telos ({PlatformInfo.PreferredApkAssetName}) updated to v{_cfg.CurrentTelosVersion}.");
        }
        catch (Exception ex)
        {
            AppendLog($"Telos update error: {ex.Message}");
        }
        finally
        {
            UpdateProgressCard.IsVisible = false;
        }
    }

    private async void UpgradeAndroid_Click(object? sender, RoutedEventArgs e)
    {
        if (_pendingAndroidUpdate == null || string.IsNullOrEmpty(_pendingAndroidUpdate.ImageUrl)) return;
        if (_vm.IsRunning) { AppendLog("Stop the VM before upgrading Android OS."); return; }

        UpdateProgressCard.IsVisible = true;
        try
        {
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateProgressLabel.Text = p.Status;
                UpdateProgressPct.Text = $"{p.Percent:F0}%";
            });
            await UpdateEngine.UpgradeAndroidImageAsync(_cfg, _pendingAndroidUpdate, progress);
            ApplyConfigToUi();
        }
        catch (Exception ex)
        {
            AppendLog($"Android upgrade error: {ex.Message}");
        }
        finally
        {
            UpdateProgressCard.IsVisible = false;
        }
    }

    private void RollbackAndroid_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning) { AppendLog("Stop the VM before rolling back Android OS."); return; }
        AppendLog(UpdateEngine.RollbackAndroidImage(_cfg)
            ? "Rolled back to previous Android system image."
            : "No previous Android image backup found.");
        ApplyConfigToUi();
    }

    private async void PickCustomImage_Click(object? sender, RoutedEventArgs e)
    {
        var files = await StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = "Select Android System Image (.iso / .img / .qcow2)",
            AllowMultiple = false
        });
        var chosen = files.FirstOrDefault()?.TryGetLocalPath();
        if (string.IsNullOrEmpty(chosen)) return;
        _cfg.CustomAndroidImagePath = chosen;
        _cfg.CurrentAndroidVersion = Path.GetFileName(chosen);
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
        AppendLog($"Selected custom Android system image: {chosen}");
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

    private async void RepairHypervisor_Click(object? sender, RoutedEventArgs e)
    {
        if (!OperatingSystem.IsWindows()) return;
        try
        {
            using var process = System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
            {
                FileName = Path.Combine(Environment.SystemDirectory, "dism.exe"),
                Arguments = "/Online /Enable-Feature /FeatureName:HypervisorPlatform /All /NoRestart",
                UseShellExecute = true,
                Verb = "runas"
            });
            if (process == null) return;
            await process.WaitForExitAsync();
            AppendLog(process.ExitCode is 0 or 3010 ? "Windows Hypervisor Platform enabled. Restart Windows if required, then start Android." : $"Windows feature installation failed (DISM {process.ExitCode}). Check Windows servicing and firmware virtualization.");
        }
        catch (Exception ex) { AppendLog(ex.Message); }
    }

    private async void MoveData_Click(object? sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning || !StartStopBtn.IsEnabled) { AppendLog("Stop Android before moving its files."); return; }
        IsEnabled = false;
        try
        {
            var folders = await StorageProvider.OpenFolderPickerAsync(new() { Title = "Choose destination for Telos VM data" });
            if (folders.FirstOrDefault()?.TryGetLocalPath() is not string parent) return;
            var target = Path.Combine(parent, "Telos VM Data");
            await Task.Run(() => VmDataMove.Run(_cfg, target));
            PlatformInfo.InstallShortcuts(_cfg.CreateDesktopShortcut, _cfg.CreateAppMenuShortcut);
            ApplyConfigToUi();
            AppendLog($"VM data moved to {target}");
        }
        catch (Exception ex) { AppendLog(ex.Message); }
        finally { IsEnabled = true; }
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
        if (int.TryParse(SettingsRamBox.Text, out var ram)) _cfg.RamMb = Math.Clamp(ram, 2048, 32768);
        if (int.TryParse(SettingsCpuBox.Text, out var cpu)) _cfg.CpuCores = Math.Clamp(cpu, 1, Environment.ProcessorCount);
        if (int.TryParse(SettingsAdbPortBox.Text, out var port)) _cfg.AdbPort = Math.Clamp(port, 1024, 65535);
        if (!string.IsNullOrWhiteSpace(SettingsSharedFolderBox.Text)) _cfg.SharedFolderPath = SettingsSharedFolderBox.Text.Trim();
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
        AppendLog("Settings saved.");
    }

    private void ClearLog_Click(object? sender, RoutedEventArgs e) => ActivityLogBox.Text = string.Empty;

    protected override void OnClosing(WindowClosingEventArgs e)
    {
        _vm.Dispose();
        base.OnClosing(e);
    }

    private static string Capitalize(string s) => string.IsNullOrEmpty(s) ? s : char.ToUpperInvariant(s[0]) + s[1..];
}
