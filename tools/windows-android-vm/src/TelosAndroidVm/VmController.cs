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
    public string ActiveAccel { get; private set; } = "unknown";

    public event Action<string>? Log;
    public event Action<bool>? StateChanged;

    public string GetIsoPath(VmConfig cfg) =>
        Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images", "blissos-x86_64.iso");

    public async Task StartAsync(VmConfig cfg, string passphrase, IProgress<(double Percent, string Status)>? dlProgress = null)
    {
        if (IsRunning)
        {
            LaunchScrcpyWindow(cfg);
            return;
        }

        var qemu = StorageEngine.FindQemuTool("qemu-system-x86_64.exe");
        var scrcpy = StorageEngine.FindQemuTool("scrcpy.exe");
        var adb = StorageEngine.FindQemuTool("adb.exe");
        if (!File.Exists(qemu)) throw new FileNotFoundException("qemu-system-x86_64.exe missing in vendor/qemu", qemu);
        if (!File.Exists(scrcpy) || !File.Exists(adb)) throw new FileNotFoundException("scrcpy/adb missing in vendor/scrcpy", scrcpy);

        var disk = StorageEngine.GetDiskPath(cfg);
        if (!File.Exists(disk))
        {
            await StorageEngine.CreateVaultAsync(cfg, passphrase, new Progress<string>(m => Log?.Invoke(m)));
        }

        var iso = GetIsoPath(cfg);
        if (!File.Exists(iso))
        {
            Log?.Invoke("Android system ISO missing — downloading verified official BlissOS image...");
            var update = await UpdateEngine.CheckAndroidUpdateAsync(cfg);
            if (string.IsNullOrEmpty(update.IsoUrl))
                throw new InvalidOperationException("Could not resolve official Android ISO download URL.");
            await UpdateEngine.DownloadFileWithProgressAsync(
                update.IsoUrl,
                iso,
                update.ExpectedSha256,
                dlProgress ?? new Progress<(double, string)>(p => Log?.Invoke(p.Item2)));
            cfg.CurrentAndroidId = update.Id;
            cfg.CurrentAndroidVersion = update.Version;
            ConfigStore.Save(cfg);
        }

        ActiveAccel = ProbeAccel(qemu);
        Log?.Invoke($"Starting QEMU with acceleration: {ActiveAccel}");

        string? secretFile = null;
        try
        {
            var sb = new StringBuilder();
            sb.Append($"-accel {ActiveAccel} -machine q35 -cpu qemu64 ");
            sb.Append($"-smp {cfg.CpuCores} -m {cfg.RamMb} ");
            sb.Append("-display none -vga virtio -usb -device usb-tablet -device virtio-keyboard-pci ");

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

            sb.Append($"-drive file=\"{iso}\",media=cdrom,readonly=on -boot order=dc ");
            sb.Append($"-netdev user,id=net0,hostfwd=tcp:127.0.0.1:{cfg.AdbPort}-:5555 ");
            sb.Append("-device virtio-net-pci,netdev=net0 -device virtio-serial-pci -monitor none -serial null -no-reboot");

            _qemu = Process.Start(new ProcessStartInfo
            {
                FileName = qemu,
                Arguments = sb.ToString(),
                WorkingDirectory = Path.GetDirectoryName(qemu)!,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            }) ?? throw new InvalidOperationException("Failed to start QEMU.");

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
            // QEMU already read the LUKS key on startup; securely wipe temp file immediately
            StorageEngine.WipeSecretFile(secretFile);
        }

        await RunAdbAsync(adb, "start-server");
        await RunAdbAsync(adb, $"connect 127.0.0.1:{cfg.AdbPort}");
        await WaitBootCompletedAsync(adb, cfg.AdbPort);

        await SideloadTelosApkIfPresentAsync(adb, cfg);
        StartSharedBridge(adb, cfg);
        LaunchScrcpyWindow(cfg);
        Log?.Invoke("Telos Android VM is ready (copy/paste & drag-in enabled).");
    }

    public void LaunchScrcpyWindow(VmConfig cfg)
    {
        if (_scrcpy != null && !_scrcpy.HasExited) return;
        var scrcpy = StorageEngine.FindQemuTool("scrcpy.exe");
        if (!File.Exists(scrcpy)) return;

        _scrcpy = Process.Start(new ProcessStartInfo
        {
            FileName = scrcpy,
            Arguments = $"-s 127.0.0.1:{cfg.AdbPort} --window-title \"Telos Android\" --stay-awake --push-target /sdcard/Download/TelosShared",
            WorkingDirectory = Path.GetDirectoryName(scrcpy)!,
            CreateNoWindow = false,
            UseShellExecute = false
        });
    }

    public async Task PushFileToAndroidAsync(VmConfig cfg, string localPath)
    {
        if (!File.Exists(localPath)) return;
        var adb = StorageEngine.FindQemuTool("adb.exe");
        if (!File.Exists(adb)) return;

        if (localPath.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
        {
            Log?.Invoke($"Installing APK: {Path.GetFileName(localPath)}");
            await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r \"{localPath}\"");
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
        StopSharedBridge();
        var adb = StorageEngine.FindQemuTool("adb.exe");
        try
        {
            if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(entireProcessTree: true);
        }
        catch { }

        if (_qemu != null && !_qemu.HasExited)
        {
            try
            {
                if (File.Exists(adb))
                    await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell reboot -p");
            }
            catch { }

            var deadline = DateTime.UtcNow.AddSeconds(12);
            while (!_qemu.HasExited && DateTime.UtcNow < deadline)
                await Task.Delay(400);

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
        var sharedRoot = cfg.SharedFolderPath;
        var toAndroid = Path.Combine(sharedRoot, "ToAndroid");
        var fromAndroid = Path.Combine(sharedRoot, "FromAndroid");
        Directory.CreateDirectory(toAndroid);
        Directory.CreateDirectory(fromAndroid);

        _bridgeCts = new CancellationTokenSource();
        var ct = _bridgeCts.Token;

        _toAndroidWatcher = new FileSystemWatcher(toAndroid)
        {
            NotifyFilter = NotifyFilters.FileName | NotifyFilters.LastWrite,
            EnableRaisingEvents = true
        };
        _toAndroidWatcher.Created += (_, e) =>
        {
            Task.Run(async () =>
            {
                await Task.Delay(600);
                if (File.Exists(e.FullPath))
                    await PushFileToAndroidAsync(cfg, e.FullPath);
            });
        };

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
                        if (string.IsNullOrWhiteSpace(name) || name.Contains("No such file")) continue;
                        if (_pulledFiles.Contains(name)) continue;
                        var dest = Path.Combine(fromAndroid, Path.GetFileName(name));
                        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} pull \"/sdcard/Download/ToWindows/{name}\" \"{dest}\"");
                        if (File.Exists(dest))
                        {
                            _pulledFiles.Add(name);
                            Log?.Invoke($"Received from Android -> TelosShared\\FromAndroid\\{Path.GetFileName(name)}");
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
        var candidates = new[]
        {
            Path.Combine(ConfigStore.AppBaseDir, "telos-x86_64.apk"),
            Path.Combine(ConfigStore.ResolveDataRoot(cfg), "updates", "telos-x86_64.apk")
        };
        var apk = candidates.FirstOrDefault(File.Exists);
        if (apk == null) return;

        Log?.Invoke($"Installing/updating Telos Launcher ({Path.GetFileName(apk)})...");
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} install -r \"{apk}\"");
        await RunAdbAsync(adb, $"-s 127.0.0.1:{cfg.AdbPort} shell cmd package set-home-activity com.dimitris.telos/de.mm20.launcher2.ui.launcher.LauncherActivity");
    }

    private static string ProbeAccel(string qemu)
    {
        foreach (var accel in new[] { "whpx,kernel-irqchip=off", "hax", "tcg" })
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
                throw new InvalidOperationException("QEMU exited early. Check your Vault password or WHPX settings.");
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

    public void Dispose()
    {
        StopSharedBridge();
        try { if (_scrcpy != null && !_scrcpy.HasExited) _scrcpy.Kill(true); } catch { }
        try { if (_qemu != null && !_qemu.HasExited) _qemu.Kill(true); } catch { }
    }
}
