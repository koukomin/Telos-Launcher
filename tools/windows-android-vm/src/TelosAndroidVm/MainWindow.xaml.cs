using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Microsoft.Win32;
using WinForms = System.Windows.Forms;
using Drawing = System.Drawing;

namespace Telos.AndroidVm;

public partial class MainWindow : Window
{
    private VmConfig _cfg;
    private readonly VmController _vm = new();
    private WinForms.NotifyIcon? _trayIcon;
    private TelosUpdateInfo? _pendingTelosUpdate;
    private AndroidUpdateInfo? _pendingAndroidUpdate;
    private bool _exitingExplicitly;
    private bool _isInitializing = true;

    public MainWindow()
    {
        InitializeComponent();
        _cfg = ConfigStore.Load();

        LoadBrandIcons();
        SetupTrayIcon();

        _vm.Log += msg => Dispatcher.Invoke(() => AppendLog(msg));
        _vm.StateChanged += running => Dispatcher.Invoke(() => UpdateVmStatusUi(running));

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
            WizardOverlay.Visibility = Visibility.Visible;
        }
        else
        {
            Loaded += async (_, _) => await RunAutoUpdateChecksIfEnabledAsync();
        }
    }

    private void LoadBrandIcons()
    {
        try
        {
            var icoPath = Path.Combine(ConfigStore.AppBaseDir, "telos.ico");
            if (File.Exists(icoPath))
            {
                var bmp = new BitmapImage(new Uri(icoPath));
                BrandIconImage.Source = bmp;
                WizardIconImage.Source = bmp;
                Icon = bmp;
            }
        }
        catch
        {
            // Ignore missing dev icon
        }
    }

    private void SetupTrayIcon()
    {
        try
        {
            var icoPath = Path.Combine(ConfigStore.AppBaseDir, "telos.ico");
            var icon = File.Exists(icoPath)
                ? new Drawing.Icon(icoPath)
                : Drawing.SystemIcons.Application;

            var menu = new WinForms.ContextMenuStrip();
            menu.Items.Add("Open Telos Dashboard", null, (_, _) => Dispatcher.Invoke(() =>
            {
                Show();
                WindowState = WindowState.Normal;
                Activate();
            }));
            menu.Items.Add("Open TelosShared Folder", null, (_, _) => Dispatcher.Invoke(OpenSharedFolder));
            menu.Items.Add(new WinForms.ToolStripSeparator());
            menu.Items.Add("Exit", null, (_, _) => Dispatcher.Invoke(async () =>
            {
                _exitingExplicitly = true;
                await _vm.StopAsync(_cfg);
                Close();
            }));

            _trayIcon = new WinForms.NotifyIcon
            {
                Icon = icon,
                Text = "Telos Android VM",
                ContextMenuStrip = menu,
                Visible = true
            };
            _trayIcon.DoubleClick += (_, _) => Dispatcher.Invoke(() =>
            {
                Show();
                WindowState = WindowState.Normal;
                Activate();
            });
        }
        catch
        {
            // Non-fatal if tray icon unavailable
        }
    }

    private void ApplyConfigToUi()
    {
        var savedPwd = ConfigStore.UnprotectPassphrase(_cfg.ProtectedPassphraseBase64);
        if (!string.IsNullOrEmpty(savedPwd))
        {
            HomeVaultPassword.Password = savedPwd;
            HomeRememberPwdCheck.IsChecked = true;
        }

        SidebarModeText.Text = $"{Capitalize(_cfg.InstallMode)} · {(_cfg.VaultEncrypted ? "Encrypted" : "Standard")}";
        HomeModeText.Text = Capitalize(_cfg.InstallMode);
        HomeTelosVerText.Text = _cfg.CurrentTelosVersion == "0.0.0" ? "Latest" : $"v{_cfg.CurrentTelosVersion}";
        HomeAndroidVerText.Text = $"Bliss {_cfg.CurrentAndroidVersion}";
        HomeTelosAutoText.Text = _cfg.AutoUpdateTelos ? "Auto-update ON" : "Auto-update OFF";
        HomeTelosAutoText.Foreground = new SolidColorBrush(_cfg.AutoUpdateTelos ? Color.FromRgb(16, 185, 129) : Color.FromRgb(156, 163, 175));
        HomeAndroidAutoText.Text = _cfg.AutoUpdateAndroid ? "Auto-update ON" : "Auto-update OFF";
        HomeAndroidAutoText.Foreground = new SolidColorBrush(_cfg.AutoUpdateAndroid ? Color.FromRgb(16, 185, 129) : Color.FromRgb(156, 163, 175));
        HomeStorageEncText.Text = _cfg.VaultEncrypted ? "LUKS AES-256" : "Unencrypted qcow2";

        AutoUpdateTelosCheck.IsChecked = _cfg.AutoUpdateTelos;
        AutoUpdateAndroidCheck.IsChecked = _cfg.AutoUpdateAndroid;
        AndroidChannelCombo.SelectedIndex = _cfg.AndroidChannel == "beta" ? 1 : 0;

        TelosUpdateStatusText.Text = $"Installed version: {HomeTelosVerText.Text}";
        AndroidUpdateStatusText.Text = $"Installed: {_cfg.CurrentAndroidId}";

        SettingsRamBox.Text = _cfg.RamMb.ToString();
        SettingsCpuBox.Text = _cfg.CpuCores.ToString();
        SettingsAdbPortBox.Text = _cfg.AdbPort.ToString();
        SettingsSharedFolderBox.Text = _cfg.SharedFolderPath;

        ModeDesktopShortcutCheck.IsChecked = _cfg.CreateDesktopShortcut;
        ModeStartMenuShortcutCheck.IsChecked = _cfg.CreateStartMenuShortcut;
        ModeDetailsText.Text =
            $"Active Mode: {Capitalize(_cfg.InstallMode)}\n" +
            $"Application Directory: {ConfigStore.AppBaseDir}\n" +
            $"Data & Encrypted Vault Root: {ConfigStore.ResolveDataRoot(_cfg)}\n" +
            $"Shared Folder Bridge: {_cfg.SharedFolderPath}";

        UpdateVmStatusUi(_vm.IsRunning);
    }

    private void UpdateVmStatusUi(bool running)
    {
        VmStatusDot.Fill = new SolidColorBrush(running ? Color.FromRgb(16, 185, 129) : Color.FromRgb(107, 114, 128));
        VmStatusLabel.Text = running ? "VM Running" : "VM Stopped";
        VmAccelLabel.Text = running ? $"Accel: {_vm.ActiveAccel}" : "Accel: Auto (WHPX / TCG)";
        StartStopBtn.Content = running ? "Stop Android VM" : "Start Android VM";
        StartStopBtn.Style = (Style)FindResource(running ? "DangerBtn" : "EmeraldBtn");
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
        var line = $"[{DateTime.Now:HH:mm:ss}] {message}{Environment.NewLine}";
        ActivityLogBox.AppendText(line);
        ActivityLogBox.ScrollToEnd();
    }

    private void SelectNav(string tag)
    {
        PanelHome.Visibility = tag == "Home" ? Visibility.Visible : Visibility.Collapsed;
        PanelUpdates.Visibility = tag == "Updates" ? Visibility.Visible : Visibility.Collapsed;
        PanelStorage.Visibility = tag == "Storage" ? Visibility.Visible : Visibility.Collapsed;
        PanelMode.Visibility = tag == "Mode" ? Visibility.Visible : Visibility.Collapsed;
        PanelSettings.Visibility = tag == "Settings" ? Visibility.Visible : Visibility.Collapsed;

        SetNavHighlight(NavHomeBtn, tag == "Home");
        SetNavHighlight(NavUpdatesBtn, tag == "Updates");
        SetNavHighlight(NavStorageBtn, tag == "Storage");
        SetNavHighlight(NavModeBtn, tag == "Mode");
        SetNavHighlight(NavSettingsBtn, tag == "Settings");
    }

    private void SetNavHighlight(Button btn, bool active)
    {
        btn.Background = new SolidColorBrush(active ? Color.FromRgb(30, 41, 59) : Colors.Transparent);
        btn.Foreground = new SolidColorBrush(active ? Colors.White : Color.FromRgb(156, 163, 175));
    }

    private void Nav_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string tag)
        {
            SelectNav(tag);
            if (tag == "Storage") RefreshStorageStats();
        }
    }

    private void WizardFinish_Click(object sender, RoutedEventArgs e)
    {
        var isPortable = WizPortableRadio.IsChecked == true;
        _cfg.InstallMode = isPortable ? "portable" : "installed";

        if (WizDiskSizeCombo.SelectedItem is ComboBoxItem item && int.TryParse(item.Tag?.ToString(), out var sizeGb))
            _cfg.DiskSizeGb = Math.Clamp(sizeGb, 16, 512);
        else
            _cfg.DiskSizeGb = 64;

        _cfg.VaultEncrypted = WizEncryptCheck.IsChecked == true;
        var pwd = WizPasswordBox.Password;
        if (_cfg.VaultEncrypted && string.IsNullOrEmpty(pwd))
        {
            MessageBox.Show("Please enter a Vault password for AES-256 encryption (or uncheck encryption).", "Telos Setup", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }

        _cfg.ProtectedPassphraseBase64 = WizRememberPwdCheck.IsChecked == true && !string.IsNullOrEmpty(pwd)
            ? ConfigStore.ProtectPassphrase(pwd)
            : null;
        if (!string.IsNullOrEmpty(pwd)) HomeVaultPassword.Password = pwd;

        _cfg.AutoUpdateTelos = WizAutoTelosCheck.IsChecked == true;
        _cfg.AutoUpdateAndroid = WizAutoAndroidCheck.IsChecked == true;
        _cfg.CreateDesktopShortcut = WizDesktopIconCheck.IsChecked == true;
        _cfg.CreateStartMenuShortcut = WizStartMenuIconCheck.IsChecked == true;
        _cfg.SetupCompleted = true;

        var flagPath = Path.Combine(ConfigStore.AppBaseDir, "portable.flag");
        try
        {
            if (isPortable && !File.Exists(flagPath)) File.WriteAllText(flagPath, "portable");
            else if (!isPortable && File.Exists(flagPath)) File.Delete(flagPath);
        }
        catch { }

        ConfigStore.Save(_cfg);

        if (_cfg.CreateDesktopShortcut || _cfg.CreateStartMenuShortcut)
        {
            try
            {
                StorageEngine.InstallShortcuts(_cfg.CreateDesktopShortcut, _cfg.CreateStartMenuShortcut);
                AppendLog("Windows shortcuts installed with Telos icon.");
            }
            catch (Exception ex)
            {
                AppendLog($"Shortcut warning: {ex.Message}");
            }
        }

        WizardOverlay.Visibility = Visibility.Collapsed;
        ApplyConfigToUi();
        RefreshStorageStats();
        AppendLog($"Setup complete ({_cfg.InstallMode}, {_cfg.DiskSizeGb} GB growable vault, auto-updates ON).");
        _ = RunAutoUpdateChecksIfEnabledAsync();
    }

    private async void StartStop_Click(object sender, RoutedEventArgs e)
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
                var pwd = HomeVaultPassword.Password;
                if (HomeRememberPwdCheck.IsChecked == true && !string.IsNullOrEmpty(pwd))
                {
                    _cfg.ProtectedPassphraseBase64 = ConfigStore.ProtectPassphrase(pwd);
                    ConfigStore.Save(_cfg);
                }

                HomeProgressCard.Visibility = Visibility.Visible;
                var dlProgress = new Progress<(double Percent, string Status)>(p =>
                {
                    HomeProgressBar.Value = p.Percent;
                    HomeProgressLabel.Text = p.Status;
                    HomeProgressPct.Text = $"{p.Percent:F0}%";
                });

                await _vm.StartAsync(_cfg, pwd, dlProgress);
                HomeProgressCard.Visibility = Visibility.Collapsed;
                RefreshStorageStats();
            }
        }
        catch (Exception ex)
        {
            HomeProgressCard.Visibility = Visibility.Collapsed;
            AppendLog($"ERROR: {ex.Message}");
            MessageBox.Show(ex.Message, "Telos Android VM", MessageBoxButton.OK, MessageBoxImage.Error);
        }
        finally
        {
            StartStopBtn.IsEnabled = true;
            UpdateVmStatusUi(_vm.IsRunning);
        }
    }

    private void FocusWindow_Click(object sender, RoutedEventArgs e) => _vm.LaunchScrcpyWindow(_cfg);

    private void OpenShared_Click(object sender, RoutedEventArgs e) => OpenSharedFolder();

    private void OpenSharedFolder()
    {
        Directory.CreateDirectory(Path.Combine(_cfg.SharedFolderPath, "ToAndroid"));
        Directory.CreateDirectory(Path.Combine(_cfg.SharedFolderPath, "FromAndroid"));
        Process.Start(new ProcessStartInfo { FileName = "explorer.exe", Arguments = $"\"{_cfg.SharedFolderPath}\"", UseShellExecute = true });
    }

    private void Window_DragOver(object sender, DragEventArgs e)
    {
        if (e.Data.GetDataPresent(DataFormats.FileDrop))
        {
            e.Effects = DragDropEffects.Copy;
            e.Handled = true;
        }
    }

    private async void Window_Drop(object sender, DragEventArgs e)
    {
        if (!e.Data.GetDataPresent(DataFormats.FileDrop)) return;
        if (e.Data.GetData(DataFormats.FileDrop) is not string[] files || files.Length == 0) return;

        foreach (var file in files)
        {
            try
            {
                if (_vm.IsRunning)
                {
                    await _vm.PushFileToAndroidAsync(_cfg, file);
                }
                else
                {
                    var destDir = Path.Combine(_cfg.SharedFolderPath, "ToAndroid");
                    Directory.CreateDirectory(destDir);
                    File.Copy(file, Path.Combine(destDir, Path.GetFileName(file)), overwrite: true);
                    AppendLog($"Queued for Android boot -> TelosShared\\ToAndroid\\{Path.GetFileName(file)}");
                }
            }
            catch (Exception ex)
            {
                AppendLog($"Drop failed ({Path.GetFileName(file)}): {ex.Message}");
            }
        }
    }

    private async Task RunAutoUpdateChecksIfEnabledAsync()
    {
        if (_cfg.AutoUpdateTelos) await CheckTelosAsync(silent: true);
        if (_cfg.AutoUpdateAndroid) await CheckAndroidAsync(silent: true);
    }

    private async void CheckAllUpdates_Click(object sender, RoutedEventArgs e)
    {
        await CheckTelosAsync(silent: false);
        await CheckAndroidAsync(silent: false);
    }

    private async void CheckTelosUpdate_Click(object sender, RoutedEventArgs e) => await CheckTelosAsync(silent: false);

    private async void CheckAndroidUpdate_Click(object sender, RoutedEventArgs e) => await CheckAndroidAsync(silent: false);

    private async Task CheckTelosAsync(bool silent)
    {
        try
        {
            TelosUpdateStatusText.Text = "Checking GitHub Releases...";
            var info = await UpdateEngine.CheckTelosUpdateAsync(_cfg);
            _pendingTelosUpdate = info;
            InstallTelosBtn.IsEnabled = !string.IsNullOrEmpty(info.ApkUrl);
            TelosUpdateStatusText.Text = info.Available
                ? $"Update available: v{info.LatestVersion} (ready to download & sideload)"
                : $"Up to date (latest: v{info.LatestVersion})";
            if (info.Available) AppendLog($"Telos update available: v{info.LatestVersion}");
        }
        catch (Exception ex)
        {
            TelosUpdateStatusText.Text = $"Check failed: {ex.Message}";
            if (!silent) AppendLog($"Telos update check failed: {ex.Message}");
        }
    }

    private async Task CheckAndroidAsync(bool silent)
    {
        try
        {
            AndroidUpdateStatusText.Text = $"Checking {_cfg.AndroidChannel} channel...";
            var info = await UpdateEngine.CheckAndroidUpdateAsync(_cfg);
            _pendingAndroidUpdate = info;
            InstallAndroidBtn.IsEnabled = info.Available && !string.IsNullOrEmpty(info.IsoUrl);
            AndroidUpdateStatusText.Text = info.Available
                ? $"New Android build found ({_cfg.AndroidChannel}): {info.Id}"
                : $"Up to date: {_cfg.CurrentAndroidId}";
            if (info.Available) AppendLog($"Android OS update available: {info.Id}");
        }
        catch (Exception ex)
        {
            AndroidUpdateStatusText.Text = $"Check failed: {ex.Message}";
            if (!silent) AppendLog($"Android update check failed: {ex.Message}");
        }
    }

    private async void InstallTelosUpdate_Click(object sender, RoutedEventArgs e)
    {
        if (_pendingTelosUpdate?.ApkUrl == null) return;
        UpdateProgressCard.Visibility = Visibility.Visible;
        try
        {
            var dest = Path.Combine(ConfigStore.ResolveDataRoot(_cfg), "updates", "telos-x86_64.apk");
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
            AppendLog($"Telos updated to v{_cfg.CurrentTelosVersion}.");
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Telos Update Failed", MessageBoxButton.OK, MessageBoxImage.Error);
        }
        finally
        {
            UpdateProgressCard.Visibility = Visibility.Collapsed;
        }
    }

    private async void UpgradeAndroid_Click(object sender, RoutedEventArgs e)
    {
        if (_pendingAndroidUpdate == null || string.IsNullOrEmpty(_pendingAndroidUpdate.IsoUrl)) return;
        if (_vm.IsRunning)
        {
            MessageBox.Show("Stop the Android VM before upgrading the Android system ISO.", "Android Upgrade", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }

        UpdateProgressCard.Visibility = Visibility.Visible;
        try
        {
            var progress = new Progress<(double Percent, string Status)>(p =>
            {
                UpdateProgressBar.Value = p.Percent;
                UpdateProgressLabel.Text = p.Status;
                UpdateProgressPct.Text = $"{p.Percent:F0}%";
            });
            await UpdateEngine.UpgradeAndroidIsoAsync(_cfg, _pendingAndroidUpdate, progress);
            ApplyConfigToUi();
            AppendLog($"Android upgraded to {_cfg.CurrentAndroidVersion}. Encrypted storage preserved.");
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Android Upgrade Failed", MessageBoxButton.OK, MessageBoxImage.Error);
        }
        finally
        {
            UpdateProgressCard.Visibility = Visibility.Collapsed;
        }
    }

    private void RollbackAndroid_Click(object sender, RoutedEventArgs e)
    {
        if (_vm.IsRunning)
        {
            MessageBox.Show("Stop the Android VM before rolling back.", "Rollback", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        var ok = UpdateEngine.RollbackAndroidIso(_cfg);
        MessageBox.Show(ok ? "Rolled back to previous Android ISO." : "No previous Android ISO backup found.", "Rollback", MessageBoxButton.OK, ok ? MessageBoxImage.Information : MessageBoxImage.Warning);
        ApplyConfigToUi();
    }

    private void AutoUpdateToggle_Changed(object sender, RoutedEventArgs e)
    {
        if (_isInitializing) return;
        _cfg.AutoUpdateTelos = AutoUpdateTelosCheck.IsChecked == true;
        _cfg.AutoUpdateAndroid = AutoUpdateAndroidCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
    }

    private void AndroidChannel_Changed(object sender, SelectionChangedEventArgs e)
    {
        if (_isInitializing) return;
        if (AndroidChannelCombo.SelectedItem is ComboBoxItem item && item.Tag is string ch)
        {
            _cfg.AndroidChannel = ch;
            ConfigStore.Save(_cfg);
        }
    }

    private void QuickSize_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string size) StorageTargetGbBox.Text = size;
    }

    private void RefreshStorage_Click(object sender, RoutedEventArgs e) => RefreshStorageStats();

    private async void GrowDisk_Click(object sender, RoutedEventArgs e)
    {
        if (!int.TryParse(StorageTargetGbBox.Text.Trim(), out var targetGb)) return;
        try
        {
            await StorageEngine.GrowDiskAsync(_cfg, targetGb, HomeVaultPassword.Password, new Progress<string>(AppendLog));
            RefreshStorageStats();
            MessageBox.Show($"Vault expanded to {targetGb} GB.", "Storage Vault", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Grow Vault Failed", MessageBoxButton.OK, MessageBoxImage.Error);
        }
    }

    private async void CompactDisk_Click(object sender, RoutedEventArgs e)
    {
        if (!int.TryParse(StorageTargetGbBox.Text.Trim(), out var targetGb)) return;
        try
        {
            await StorageEngine.CompactAndShrinkAsync(_cfg, targetGb, HomeVaultPassword.Password, new Progress<string>(AppendLog));
            RefreshStorageStats();
            MessageBox.Show("Compaction complete and verified (.bak kept safely).", "Storage Vault", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Compact Failed", MessageBoxButton.OK, MessageBoxImage.Error);
        }
    }

    private async void BackupVault_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new SaveFileDialog
        {
            Title = "Backup Encrypted Android Vault",
            FileName = $"telos-vault-backup-{DateTime.Now:yyyyMMdd}.qcow2",
            Filter = "QCOW2 Vault (*.qcow2)|*.qcow2|All Files (*.*)|*.*"
        };
        if (dlg.ShowDialog() != true) return;
        try
        {
            await StorageEngine.BackupVaultAsync(_cfg, dlg.FileName, new Progress<string>(AppendLog));
            MessageBox.Show("Encrypted vault backup saved.", "Backup Complete", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            MessageBox.Show(ex.Message, "Backup Failed", MessageBoxButton.OK, MessageBoxImage.Error);
        }
    }

    private void InstallShortcuts_Click(object sender, RoutedEventArgs e)
    {
        _cfg.CreateDesktopShortcut = ModeDesktopShortcutCheck.IsChecked == true;
        _cfg.CreateStartMenuShortcut = ModeStartMenuShortcutCheck.IsChecked == true;
        ConfigStore.Save(_cfg);
        StorageEngine.InstallShortcuts(_cfg.CreateDesktopShortcut, _cfg.CreateStartMenuShortcut);
        AppendLog("Shortcuts refreshed with Telos icon.");
        MessageBox.Show("Shortcuts updated with the Telos icon.", "Telos Android VM", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    private void RemoveShortcuts_Click(object sender, RoutedEventArgs e)
    {
        StorageEngine.RemoveShortcuts();
        AppendLog("Desktop & Start Menu shortcuts removed.");
    }

    private void OpenWizard_Click(object sender, RoutedEventArgs e) => WizardOverlay.Visibility = Visibility.Visible;

    private void SaveSettings_Click(object sender, RoutedEventArgs e)
    {
        if (int.TryParse(SettingsRamBox.Text, out var ram)) _cfg.RamMb = Math.Clamp(ram, 2048, 32768);
        if (int.TryParse(SettingsCpuBox.Text, out var cpu)) _cfg.CpuCores = Math.Clamp(cpu, 1, Environment.ProcessorCount);
        if (int.TryParse(SettingsAdbPortBox.Text, out var port)) _cfg.AdbPort = Math.Clamp(port, 1024, 65535);
        if (!string.IsNullOrWhiteSpace(SettingsSharedFolderBox.Text)) _cfg.SharedFolderPath = SettingsSharedFolderBox.Text.Trim();
        ConfigStore.Save(_cfg);
        ApplyConfigToUi();
        AppendLog("Settings saved.");
    }

    private void ClearLog_Click(object sender, RoutedEventArgs e) => ActivityLogBox.Clear();

    private void Window_Closing(object? sender, System.ComponentModel.CancelEventArgs e)
    {
        if (!_exitingExplicitly && _vm.IsRunning)
        {
            e.Cancel = true;
            Hide();
            _trayIcon?.ShowBalloonTip(2500, "Telos Android VM", "Still running in the system tray.", WinForms.ToolTipIcon.Info);
            return;
        }
        _trayIcon?.Dispose();
        _vm.Dispose();
    }

    private static string Capitalize(string s) => string.IsNullOrEmpty(s) ? s : char.ToUpperInvariant(s[0]) + s[1..];
}
