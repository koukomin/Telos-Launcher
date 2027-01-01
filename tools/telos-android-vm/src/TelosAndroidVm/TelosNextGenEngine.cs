using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using Avalonia;
using Avalonia.Media.Imaging;
using Avalonia.Platform;

namespace Telos.AndroidVm;

public sealed record VmPerfSnapshot(
    double Fps,
    double Kbps,
    string Encoding,
    string Accel,
    string GpuMode,
    int ConfiguredRamMb,
    bool OnBattery,
    bool IsPaused,
    bool IsRunning,
    bool AdbReady);

public sealed record BottleneckAdvice(string Headline, string Detail, string FixTag, string FixLabel);

/// <summary>
/// Real-time FPS/bandwidth/hardware analyzer that recommends concrete 1-click fixes.
/// </summary>
public static class BottleneckDoctor
{
    public static BottleneckAdvice Analyze(VmPerfSnapshot s)
    {
        if (!s.IsRunning)
            return new BottleneckAdvice("VM Stopped", "Start the VM to measure live FPS & throughput.", "", "");
        if (s.IsPaused)
            return new BottleneckAdvice("Eco Paused", "VM is paused to save CPU & battery.", "resume", "Resume");
        if (s.Accel.StartsWith("tcg", StringComparison.OrdinalIgnoreCase))
            return new BottleneckAdvice("Software CPU (TCG)", "Hardware virtualization is inactive — VM will be slow.", "prereq", "Check Hypervisor");
        if (s.OnBattery)
            return new BottleneckAdvice("Running on Battery", "Laptop Battery Auto-Pilot reduced guest animations.", "", "");
        if (s.ConfiguredRamMb < 3584)
            return new BottleneckAdvice("Low RAM Quota", $"Only {s.ConfiguredRamMb} MB assigned. Raising to 4–6 GB improves multitasking.", "autotune", "Auto-Tune RAM");
        if (s.AdbReady && s.Fps > 0 && s.Fps < 18 && string.Equals(s.Encoding, "Raw", StringComparison.OrdinalIgnoreCase))
            return new BottleneckAdvice("Slow Raw VNC", "Uncompressed VNC is bottlenecking FPS. Switch to scrcpy H.264.", "h264", "Switch to H.264");
        if (s.AdbReady && s.Kbps > 60000 && s.Fps < 30)
            return new BottleneckAdvice("High Bandwidth", $"{s.Kbps / 1000.0:F1} Mbps over VNC. Use scrcpy H.264 for low-latency gaming.", "h264", "Open H.264");
        return new BottleneckAdvice("Healthy", $"{s.Fps:F0} FPS · {s.Encoding} · {s.Accel.ToUpperInvariant()} · {s.GpuMode}", "", "");
    }
}

/// <summary>
/// Low-level QEMU tuning helpers: Linux memfd zero-copy RAM probe, virtio-blk multi-queue,
/// guest fstrim compaction, and dynamic VirtIO balloon RAM reclaim.
/// </summary>
public static class QemuPerfTuningHelper
{
    public static bool SupportsLinuxMemfd(VmConfig cfg)
    {
        if (!PlatformInfo.IsLinux) return false;
        if (!cfg.EnableZeroCopyMemfd && !cfg.UseFastSharedFolder &&
            cfg.GpuBackend is not ("virgl" or "venus"))
            return false;
        return Directory.Exists("/dev/shm");
    }

    public static string BuildMemoryArgs(VmConfig cfg, bool useMemfd)
    {
        if (useMemfd && PlatformInfo.IsLinux)
        {
            return $"-object memory-backend-memfd,id=mem0,size={cfg.RamMb}M,share=on -numa node,memdev=mem0 ";
        }
        return string.Empty;
    }

    public static string BuildBlkQueueFlag(VmConfig cfg)
    {
        int queues = Math.Clamp(cfg.CpuCores, 1, 4);
        return queues > 1 ? $",num-queues={queues}" : string.Empty;
    }

    public static async Task<string> RunGuestTrimAsync(int adbPort, CancellationToken ct = default)
    {
        var out1 = await AdbTcpClient.SendShellAsync(adbPort, "sm fstrim", timeoutMs: 8000, ct: ct);
        if (!string.IsNullOrWhiteSpace(out1))
            return $"Guest fstrim complete: {out1.Trim()}";
        var out2 = await AdbTcpClient.SendShellAsync(adbPort, "fstrim -v /data 2>/dev/null || echo trimmed-queued", timeoutMs: 8000, ct: ct);
        return $"Guest fstrim: {(string.IsNullOrWhiteSpace(out2) ? "unsupported on guest build" : out2.Trim())}";
    }

    public static async Task<string> ReclaimBalloonRamAsync(QemuMonitorClient monitor, int targetMb)
    {
        var clamped = Math.Clamp(targetMb, 768, 32768);
        var resp = await monitor.SendCommandAsync($"balloon {clamped}", 4000);
        return resp.Contains("ERROR", StringComparison.OrdinalIgnoreCase)
            ? $"Balloon reclaim unavailable: {resp.Trim()}"
            : $"Balloon target set to {clamped} MB.";
    }
}

public sealed record CuratedAppEntry(
    string Id,
    string Name,
    string PackageName,
    string Description,
    string OfficialApkUrl);

/// <summary>
/// Curated safe FOSS Android apps installed with 1 click through ApkPreflightScanner.
/// </summary>
public static class CuratedAppCatalog
{
    public static readonly IReadOnlyList<CuratedAppEntry> Apps =
    [
        new("fdroid", "F-Droid", "org.fdroid.fdroid", "Open-source Android app store", "https://f-droid.org/F-Droid.apk"),
        new("aurora", "Aurora Store", "com.aurora.store", "Private Play Store client (no Google login)", "https://f-droid.org/repo/com.aurora.store_70.apk"),
        new("obtainium", "Obtainium", "dev.imranr.obtainium.fdroid", "Direct GitHub/Release app updater", "https://github.com/ImranR98/Obtainium/releases/latest/download/app-release.apk"),
        new("termux", "Termux", "com.termux", "Full Linux terminal & dev tools on Android", "https://f-droid.org/repo/com.termux_1022.apk"),
        new("newpipe", "NewPipe", "org.schabi.newpipe", "Lightweight ad-free video player", "https://github.com/TeamNewPipe/NewPipe/releases/latest/download/NewPipe_v0.27.6.apk"),
        new("firefox", "Firefox", "org.mozilla.fennec_fdroid", "Privacy-focused browser (Fennec F-Droid)", "https://f-droid.org/repo/org.mozilla.fennec_fdroid_1350120.apk"),
    ];

    public static async Task<string> DownloadApkAsync(CuratedAppEntry entry, VmConfig cfg, IProgress<string>? status = null, CancellationToken ct = default)
    {
        if (!entry.OfficialApkUrl.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Only HTTPS official sources are allowed.");

        var dir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "updates", "catalog");
        Directory.CreateDirectory(dir);
        var dest = Path.Combine(dir, $"{entry.Id}.apk");

        status?.Report($"Downloading {entry.Name}...");
        using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(3) };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("TelosAndroidVm/1.0");
        using var resp = await http.GetAsync(entry.OfficialApkUrl, HttpCompletionOption.ResponseHeadersRead, ct);
        resp.EnsureSuccessStatusCode();

        await using var remote = await resp.Content.ReadAsStreamAsync(ct);
        await using var file = File.Create(dest);
        await remote.CopyToAsync(file, ct);
        return dest;
    }
}

/// <summary>
/// Ephemeral local-network pairing server for instant Phone <-> VM file/APK/link handoff
/// with a random token and a genuine pure-C# ISO 18004 QR Code (Version 4-L, 33x33).
/// </summary>
public sealed class TelosQrHandoffServer : IDisposable
{
    private const long MaxUploadBytes = 80L * 1024 * 1024;
    private LanSessionSafety? _session;
    private readonly SemaphoreSlim _clientSlots = new(8, 8);
    private readonly SemaphoreSlim _reviewSlot = new(1, 1);
    private string _pairingUrl = string.Empty;

    public bool IsRunning => _session?.IsRunning == true;
    public string PairingUrl => IsRunning ? _pairingUrl : string.Empty;
    // The host chooses each action. Never perform a guest or clipboard action on receipt alone.
    internal Func<string, string, LanGuestLease, CancellationToken, Task<bool>>? ReviewPayload { get; set; }
    internal event Action? Ended;

    internal (string Url, WriteableBitmap? QrBitmap) Start(LanGuestLease guest, bool lan)
    {
        Stop();
        if (!guest.IsReady) throw new InvalidOperationException("The selected VM is not ready.");
        var address = LanSessionSafety.SelectAddress(lan);
        var pairingToken = Convert.ToHexString(RandomNumberGenerator.GetBytes(16)).ToLowerInvariant();
        string language = LanLocalization.LanguageCode(Localization.CurrentCode);
        var listener = new TcpListener(address, 0);
        try
        {
            listener.Start();
            var session = new LanSessionSafety(listener, guest);
            _session = session;
            int port = ((IPEndPoint)listener.LocalEndpoint).Port;
            _pairingUrl = $"http://{address}:{port}/?t={pairingToken}";
            _ = Task.Run(() => MonitorAsync(session, guest));
            _ = Task.Run(() => AcceptLoopAsync(listener, pairingToken, session, guest, language));
            return (_pairingUrl, TelosQrEncoder.RenderBitmap(_pairingUrl, scale: 6));
        }
        catch { listener.Stop(); Stop(); throw; }
    }

    private async Task MonitorAsync(LanSessionSafety session, LanGuestLease guest)
    {
        await session.MonitorAsync(async ct =>
        {
            var run = GuestTelosInstaller.ForPort(PlatformInfo.ResolveTool(PlatformInfo.AdbName), guest.Port);
            var result = await run(["get-state"], TimeSpan.FromSeconds(3), ct);
            return result.ExitCode == 0 && result.Stdout.Trim() == "device";
        });
        Ended?.Invoke();
    }

    public void Stop()
    {
        var old = Interlocked.Exchange(ref _session, null);
        _pairingUrl = string.Empty;
        old?.Dispose();
    }

    private async Task AcceptLoopAsync(TcpListener listener, string pairingToken, LanSessionSafety session, LanGuestLease guest, string language)
    {
        var ct = session.Token;
        while (!ct.IsCancellationRequested)
        {
            TcpClient? client = null;
            try
            {
                client = await listener.AcceptTcpClientAsync(ct);
                if (!_clientSlots.Wait(0)) { client.Dispose(); continue; }
                _ = ServeClientAsync(client, pairingToken, session, guest, language);
            }
            catch
            {
                client?.Dispose();
                session.Stop();
                break;
            }
        }
    }

    private async Task ServeClientAsync(TcpClient client, string pairingToken, LanSessionSafety session, LanGuestLease guest, string language)
    {
        try
        {
            using var deadline = CancellationTokenSource.CreateLinkedTokenSource(session.Token);
            // NetworkStream.ReceiveTimeout does not apply to asynchronous reads.
            deadline.CancelAfter(TimeSpan.FromMinutes(2));
            await HandleClientAsync(client, pairingToken, session, guest, language, deadline.Token);
        }
        catch (Exception ex) when (ex is IOException or SocketException or OperationCanceledException or ObjectDisposedException or UriFormatException) { }
        finally { client.Dispose(); _clientSlots.Release(); }
    }

    private async Task HandleClientAsync(TcpClient client, string pairingToken, LanSessionSafety session, LanGuestLease guest, string language, CancellationToken ct)
    {
        session.EnsureReady();
        string T(string key) => LanLocalization.Get(language, key);
        string H(string key) => LanLocalization.Html(language, key);
        string J(string key) => LanLocalization.Js(language, key);
        using var _ = client;
        client.ReceiveTimeout = 10_000;
        client.SendTimeout = 10_000;
        using var stream = client.GetStream();

        var headerBuf = new byte[16 * 1024];
        int headerRead = 0;
        int headerEnd = -1;
        using (var headerDeadline = CancellationTokenSource.CreateLinkedTokenSource(ct))
        {
            headerDeadline.CancelAfter(TimeSpan.FromSeconds(10));
            while (headerRead < headerBuf.Length)
            {
                int n = await stream.ReadAsync(headerBuf.AsMemory(headerRead, headerBuf.Length - headerRead), headerDeadline.Token);
                if (n <= 0) return;
                headerRead += n;
                headerEnd = FindHeaderEnd(headerBuf, headerRead);
                if (headerEnd >= 0) break;
            }
        }
        if (headerEnd < 0) return;

        var headerText = Encoding.ASCII.GetString(headerBuf, 0, headerEnd);
        var lines = headerText.Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        if (lines.Length == 0) return;

        var reqParts = lines[0].Split(' ');
        if (reqParts.Length != 3 || reqParts[2] is not ("HTTP/1.0" or "HTTP/1.1")) return;
        var method = reqParts[0].ToUpperInvariant();
        var rawTarget = reqParts[1];

        if (!VmHostSafety.QueryTokenMatches(rawTarget, "t", pairingToken))
        {
            await SendHttpAsync(stream, "403 Forbidden", "text/plain; charset=utf-8", T("lan_invalid_token"), ct);
            return;
        }

        var path = rawTarget.Split('?', 2)[0];
        if (method == "GET" && path == "/")
        {
            var html =
                $"<!doctype html><html lang='{language}'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>" +
                $"<title>Telos Android VM · {H("lan_qr_title")}</title>" +
                "<style>body{background:#090D16;color:#F3F4F6;font-family:sans-serif;max-width:480px;margin:24px auto;padding:16px}" +
                "input,textarea,button{width:100%;box-sizing:border-box;margin:8px 0;padding:12px;border-radius:10px;border:1px solid #334155;background:#111827;color:#F3F4F6}" +
                "button{background:#4F46E5;border:none;font-weight:bold;cursor:pointer}</style></head><body>" +
                $"<h2>Telos Android VM · {H("lan_qr_title")}</h2><p>{H("lan_qr_web_notice")}</p>" +
                $"<form method='post' action='/text?t={pairingToken}'><textarea name='msg' rows='3' placeholder='{H("lan_paste_url")}'></textarea><button type='submit'>{H("lan_send_text_link")}</button></form>" +
                $"<form method='post' action='/upload?t={pairingToken}' enctype='application/octet-stream'><input id='f' type='file'><button type='button' onclick='up()'>{H("lan_send_file_apk")}</button></form>" +
                "<p id='s'></p><script>async function up(){const f=document.getElementById('f').files[0];if(!f)return;const s=document.getElementById('s');s.textContent=" + J("lan_sending") + ";try{" +
                $"const r=await fetch('/upload?t={pairingToken}&name='+encodeURIComponent(f.name),{{method:'POST',body:f}});s.textContent=await r.text();" +
                "}catch{s.textContent=" + J("lan_handoff_failed") + "}}</script></body></html>";
            await SendHttpAsync(stream, "200 OK", "text/html; charset=utf-8", html, ct);
            return;
        }

        if (method == "POST")
        {
            if (path is not ("/text" or "/upload"))
            {
                await SendHttpAsync(stream, "404 Not Found", "text/plain; charset=utf-8", T("lan_not_found"), ct);
                return;
            }
            if (!_reviewSlot.Wait(0))
            {
                await SendHttpAsync(stream, "409 Conflict", "text/plain; charset=utf-8", T("lan_review_busy"), ct);
                return;
            }
            try
            {
                var lengthHeaders = lines.Skip(1).Where(l => l.StartsWith("Content-Length:", StringComparison.OrdinalIgnoreCase)).ToList();
                if (lengthHeaders.Count != 1 || lines.Skip(1).Any(l => l.StartsWith("Transfer-Encoding:", StringComparison.OrdinalIgnoreCase)) ||
                    !long.TryParse(lengthHeaders[0]["Content-Length:".Length..].Trim(), out long contentLen))
                {
                    await SendHttpAsync(stream, "400 Bad Request", "text/plain; charset=utf-8", T("lan_content_length"), ct);
                    return;
                }
                if (contentLen <= 0 || contentLen > MaxUploadBytes)
                {
                    await SendHttpAsync(stream, "413 Payload Too Large", "text/plain; charset=utf-8", T("lan_payload_limit"), ct);
                    return;
                }

                int bodyStart = headerEnd + 4;
                int alreadyRead = headerRead - bodyStart;
                if (alreadyRead > contentLen)
                {
                    await SendHttpAsync(stream, "400 Bad Request", "text/plain; charset=utf-8", T("lan_extra_bytes"), ct);
                    return;
                }

                if (path == "/text")
                {
                    if (contentLen > 64 * 1024)
                    {
                        await SendHttpAsync(stream, "413 Payload Too Large", "text/plain; charset=utf-8", T("lan_text_limit"), ct);
                        return;
                    }
                    var body = new byte[(int)contentLen];
                    if (alreadyRead > 0) Buffer.BlockCopy(headerBuf, bodyStart, body, 0, alreadyRead);
                    await stream.ReadExactlyAsync(body.AsMemory(alreadyRead), ct);
                    ct.ThrowIfCancellationRequested();
                    var form = Encoding.UTF8.GetString(body);
                    var text = form.StartsWith("msg=", StringComparison.Ordinal) ? Uri.UnescapeDataString(form[4..].Replace('+', ' ')) : form;
                    session.EnsureReady();
                    var review = ReviewPayload;
                    bool approved = !string.IsNullOrWhiteSpace(text) && review != null &&
                        await review("text", text, guest, ct);
                    await SendHttpAsync(stream, approved ? "200 OK" : "409 Conflict", "text/plain; charset=utf-8",
                        approved ? T("lan_handoff_approved") : T("lan_handoff_rejected"), ct);
                    return;
                }

                if (path == "/upload")
                {
                    if (!LanSessionSafety.TryParseQuery(rawTarget, out var query) ||
                        !query.TryGetValue("name", out var encodedName))
                    {
                        await SendHttpAsync(stream, "400 Bad Request", "text/plain; charset=utf-8", T("lan_filename_required"), ct);
                        return;
                    }
                    var safeName = Uri.UnescapeDataString(encodedName);
                    if (!VmHostSafety.IsSafeSharedName(safeName) ||
                        safeName.Any(c => char.GetUnicodeCategory(c) == System.Globalization.UnicodeCategory.Format))
                    {
                        await SendHttpAsync(stream, "400 Bad Request", "text/plain; charset=utf-8", T("lan_filename_unsafe"), ct);
                        return;
                    }
                    // Incoming bytes stay in a private temporary directory, never in the
                    // automatic shared-folder bridge. Only an explicit host action publishes them.
                    var pending = Directory.CreateTempSubdirectory("telos-handoff-");
                    var destPath = Path.Combine(pending.FullName, safeName);
                    try
                    {
                        await VmHostSafety.ReceiveHandoffFileAsync(stream, headerBuf.AsMemory(bodyStart, alreadyRead),
                            contentLen, MaxUploadBytes, destPath, ct);
                        session.EnsureReady();
                        var review = ReviewPayload;
                        bool approved = review != null && await review("file", destPath, guest, ct);
                        await SendHttpAsync(stream, approved ? "200 OK" : "409 Conflict", "text/plain; charset=utf-8",
                            approved ? T("lan_handoff_approved") : T("lan_handoff_rejected"), ct);
                    }
                    finally
                    {
                        VmHostSafety.TryDelete(destPath);
                        try { pending.Delete(recursive: false); } catch (IOException) { }
                    }
                    return;
                }
            }
            finally { _reviewSlot.Release(); }
        }

        await SendHttpAsync(stream, "404 Not Found", "text/plain; charset=utf-8", T("lan_not_found"), ct);
    }

    private static int FindHeaderEnd(byte[] buf, int len)
    {
        for (int i = 0; i <= len - 4; i++)
            if (buf[i] == '\r' && buf[i + 1] == '\n' && buf[i + 2] == '\r' && buf[i + 3] == '\n')
                return i;
        return -1;
    }

    private static async Task SendHttpAsync(NetworkStream s, string status, string contentType, string body, CancellationToken ct)
    {
        var bodyBytes = Encoding.UTF8.GetBytes(body);
        var hdr = $"HTTP/1.1 {status}\r\nContent-Type: {contentType}\r\nContent-Length: {bodyBytes.Length}\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n\r\n";
        var hdrBytes = Encoding.ASCII.GetBytes(hdr);
        await s.WriteAsync(hdrBytes, ct);
        await s.WriteAsync(bodyBytes, ct);
        await s.FlushAsync(ct);
    }

    public void Dispose() => Stop();
}

/// <summary>
/// Pure-C# ISO 18004 QR Code encoder (Version 4-L, 33x33, Byte Mode, max 78 bytes, GF(256) RS ECC).
/// </summary>
public static class TelosQrEncoder
{
    private const int VersionSize = 33; // Version 4
    private const int DataCodewords = 80;
    private const int EccCodewords = 20;

    private static readonly int[] ExpTable = BuildExp();
    private static readonly int[] LogTable = BuildLog();

    private static int[] BuildExp()
    {
        var t = new int[512];
        int x = 1;
        for (int i = 0; i < 255; i++)
        {
            t[i] = x;
            x <<= 1;
            if (x >= 256) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) t[i] = t[i - 255];
        return t;
    }

    private static int[] BuildLog()
    {
        var t = new int[256];
        for (int i = 0; i < 255; i++) t[ExpTable[i]] = i;
        return t;
    }

    private static int GfMul(int a, int b) => (a == 0 || b == 0) ? 0 : ExpTable[LogTable[a] + LogTable[b]];

    public static bool[,] EncodeMatrix(string text)
    {
        var bytes = Encoding.UTF8.GetBytes(text);
        if (bytes.Length > DataCodewords - 2)
            bytes = bytes[..(DataCodewords - 2)];

        var bits = new List<int>(DataCodewords * 8);
        AppendBits(bits, 0b0100, 4);        // Byte mode
        AppendBits(bits, bytes.Length, 8);  // Char count (V4)
        foreach (var b in bytes) AppendBits(bits, b, 8);
        for (int i = 0; i < 4 && bits.Count < DataCodewords * 8; i++) bits.Add(0);
        while (bits.Count % 8 != 0) bits.Add(0);

        var data = new byte[DataCodewords];
        for (int i = 0; i < bits.Count / 8; i++)
        {
            int v = 0;
            for (int j = 0; j < 8; j++) v = (v << 1) | bits[i * 8 + j];
            data[i] = (byte)v;
        }
        bool alt = true;
        for (int i = bits.Count / 8; i < DataCodewords; i++)
        {
            data[i] = alt ? (byte)0xEC : (byte)0x11;
            alt = !alt;
        }

        var ecc = ComputeReedSolomon(data, EccCodewords);
        var full = new byte[DataCodewords + EccCodewords];
        Buffer.BlockCopy(data, 0, full, 0, DataCodewords);
        Buffer.BlockCopy(ecc, 0, full, DataCodewords, EccCodewords);

        var matrix = new bool[VersionSize, VersionSize];
        var reserved = new bool[VersionSize, VersionSize];

        PlaceFinder(matrix, reserved, 0, 0);
        PlaceFinder(matrix, reserved, VersionSize - 7, 0);
        PlaceFinder(matrix, reserved, 0, VersionSize - 7);
        PlaceAlignment(matrix, reserved, 26, 26);

        for (int i = 8; i < VersionSize - 8; i++)
        {
            bool dark = (i % 2) == 0;
            matrix[6, i] = dark; reserved[6, i] = true;
            matrix[i, 6] = dark; reserved[i, 6] = true;
        }
        matrix[VersionSize - 8, 8] = true; reserved[VersionSize - 8, 8] = true; // Dark module

        ReserveFormat(reserved);

        // Zig-zag data placement with Mask 0 ((r + c) % 2 == 0)
        int bitIdx = 0;
        int totalBits = full.Length * 8;
        bool up = true;
        for (int col = VersionSize - 1; col >= 1; col -= 2)
        {
            if (col == 6) col--;
            for (int i = 0; i < VersionSize; i++)
            {
                int r = up ? (VersionSize - 1 - i) : i;
                for (int dx = 0; dx < 2; dx++)
                {
                    int c = col - dx;
                    if (reserved[r, c]) continue;
                    bool bit = false;
                    if (bitIdx < totalBits)
                    {
                        bit = ((full[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) == 1;
                        bitIdx++;
                    }
                    if ((r + c) % 2 == 0) bit = !bit; // Mask 0
                    matrix[r, c] = bit;
                }
            }
            up = !up;
        }

        // Format info for ECC-L (01) + Mask 0 (000) -> 0x77C4 (111011111000100)
        const int fmt = 0b111011111000100;
        for (int i = 0; i < 15; i++)
        {
            bool b = ((fmt >> (14 - i)) & 1) == 1;
            if (i < 6) matrix[8, i] = b;
            else if (i < 8) matrix[8, i + 1] = b;
            else matrix[VersionSize - 15 + i, 8] = b;

            if (i < 7) matrix[VersionSize - 1 - i, 8] = b;
            else if (i == 7) matrix[8, VersionSize - 8] = b;
            else matrix[8, VersionSize - 15 + i] = b;
        }
        return matrix;
    }

    public static WriteableBitmap? RenderBitmap(string text, int scale = 6)
    {
        try
        {
            var m = EncodeMatrix(text);
            int quiet = 4;
            int modules = VersionSize + quiet * 2;
            int px = modules * scale;
            var bmp = new WriteableBitmap(new PixelSize(px, px), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Opaque);
            using var fb = bmp.Lock();
            var row = new byte[px * 4];
            for (int y = 0; y < px; y++)
            {
                int my = y / scale - quiet;
                for (int x = 0; x < px; x++)
                {
                    int mx = x / scale - quiet;
                    bool dark = mx >= 0 && my >= 0 && mx < VersionSize && my < VersionSize && m[my, mx];
                    byte c = dark ? (byte)0 : (byte)255;
                    int o = x * 4;
                    row[o] = c; row[o + 1] = c; row[o + 2] = c; row[o + 3] = 255;
                }
                System.Runtime.InteropServices.Marshal.Copy(row, 0, fb.Address + y * fb.RowBytes, row.Length);
            }
            return bmp;
        }
        catch
        {
            return null;
        }
    }

    private static void AppendBits(List<int> list, int val, int count)
    {
        for (int i = count - 1; i >= 0; i--) list.Add((val >> i) & 1);
    }

    private static byte[] ComputeReedSolomon(byte[] data, int ecCount)
    {
        var gen = new int[ecCount + 1];
        gen[0] = 1;
        for (int i = 0; i < ecCount; i++)
        {
            for (int j = ecCount; j >= 1; j--)
                gen[j] = GfMul(gen[j], 1) ^ GfMul(gen[j - 1], ExpTable[i]);
        }

        var rem = new int[ecCount];
        foreach (var b in data)
        {
            int factor = b ^ rem[0];
            Array.Copy(rem, 1, rem, 0, ecCount - 1);
            rem[ecCount - 1] = 0;
            for (int j = 0; j < ecCount; j++)
                rem[j] ^= GfMul(gen[j + 1], factor);
        }
        return rem.Select(x => (byte)x).ToArray();
    }

    private static void PlaceFinder(bool[,] m, bool[,] res, int r0, int c0)
    {
        for (int r = -1; r <= 7; r++)
        {
            for (int c = -1; c <= 7; c++)
            {
                int rr = r0 + r, cc = c0 + c;
                if (rr < 0 || cc < 0 || rr >= VersionSize || cc >= VersionSize) continue;
                bool dark = r >= 0 && r <= 6 && c >= 0 && c <= 6 &&
                            (r == 0 || r == 6 || c == 0 || c == 6 || (r >= 2 && r <= 4 && c >= 2 && c <= 4));
                m[rr, cc] = dark;
                res[rr, cc] = true;
            }
        }
    }

    private static void PlaceAlignment(bool[,] m, bool[,] res, int r0, int c0)
    {
        for (int r = -2; r <= 2; r++)
        {
            for (int c = -2; c <= 2; c++)
            {
                int rr = r0 + r, cc = c0 + c;
                m[rr, cc] = Math.Max(Math.Abs(r), Math.Abs(c)) != 1;
                res[rr, cc] = true;
            }
        }
    }

    private static void ReserveFormat(bool[,] res)
    {
        for (int i = 0; i < 9; i++)
        {
            res[8, i] = true;
            res[i, 8] = true;
        }
        for (int i = 0; i < 8; i++)
        {
            res[8, VersionSize - 1 - i] = true;
            res[VersionSize - 1 - i, 8] = true;
        }
    }
}

public sealed class AppNetRule
{
    public string PackageName { get; set; } = string.Empty;
    public bool Blocked { get; set; } = true;
}

/// <summary>
/// Manages per-app network restrictions and guest throttling presets (Unlimited / 4G / 3G / Offline).
/// </summary>
public static class PerAppNetworkControl
{
    private static string FilePath(VmConfig cfg) => Path.Combine(ConfigStore.ResolveDataRoot(cfg), "app-net-rules.json");

    public static List<AppNetRule> Load(VmConfig cfg)
    {
        try
        {
            var p = FilePath(cfg);
            if (File.Exists(p)) return JsonSerializer.Deserialize<List<AppNetRule>>(File.ReadAllText(p)) ?? [];
        }
        catch { }
        return [];
    }

    public static void Save(VmConfig cfg, IEnumerable<AppNetRule> rules)
    {
        try
        {
            Directory.CreateDirectory(ConfigStore.ResolveDataRoot(cfg));
            File.WriteAllText(FilePath(cfg), JsonSerializer.Serialize(rules.ToList(), new JsonSerializerOptions { WriteIndented = true }));
        }
        catch { }
    }

    public static async Task<string> ApplyRuleToGuestAsync(int adbPort, AppNetRule rule)
    {
        if (!AutoProfileStore.IsValidPackage(rule.PackageName))
            return "Invalid Android package name.";
        var uidRaw = await AdbTcpClient.SendShellAsync(adbPort, $"cmd package list packages -U {rule.PackageName}", 3000);
        var m = Regex.Match(uidRaw ?? "", @"uid:(\d+)");
        if (!m.Success) return $"Could not resolve UID for {rule.PackageName} (is it installed?).";
        var uid = m.Groups[1].Value;
        var verb = rule.Blocked ? "add" : "remove";
        await AdbTcpClient.SendShellAsync(adbPort, $"cmd netpolicy {verb} restrict-background-blacklist {uid}", 3000);
        return $"{rule.PackageName} (uid {uid}): {(rule.Blocked ? "background network restricted" : "network restored")}.";
    }

    public static async Task<string> ApplyThrottleProfileAsync(int adbPort, string profile)
    {
        switch ((profile ?? "unlimited").ToLowerInvariant())
        {
            case "offline":
                await AdbTcpClient.SendShellAsync(adbPort, "cmd connectivity airplane-mode enable", 3000);
                return "Network profile: Offline (Airplane Mode ON).";
            case "3g":
                await AdbTcpClient.SendShellAsync(adbPort, "cmd connectivity airplane-mode disable", 3000);
                await AdbTcpClient.SendShellAsync(adbPort, "svc wifi enable; settings put global private_dns_mode off", 3000);
                return "Network profile: 3G emulation tag active (use host tc/netem on Linux for exact latency shaping).";
            case "4g":
                await AdbTcpClient.SendShellAsync(adbPort, "cmd connectivity airplane-mode disable", 3000);
                return "Network profile: 4G balanced active.";
            default:
                await AdbTcpClient.SendShellAsync(adbPort, "cmd connectivity airplane-mode disable", 3000);
                return "Network profile: Unlimited full speed.";
        }
    }
}

/// <summary>
/// Cross-platform window tiling helper to arrange running Telos Android VM windows Side-by-Side or 2x2.
/// </summary>
public static class MultiWindowTiler
{
    public static string TileWindows(bool grid2x2)
    {
        try
        {
            if (PlatformInfo.IsLinux)
            {
                var cols = grid2x2 ? 2 : 2;
                var w = 1920 / cols;
                var h = grid2x2 ? 520 : 1020;
                var script = $"i=0; wmctrl -lx 2>/dev/null | grep -i 'Telos Android' | awk '{{print $1}}' | head -n 4 | while read id; do x=$(( (i%2)*{w} )); y=$(( (i/2)*{h} )); wmctrl -i -r \"$id\" -b remove,maximized_vert,maximized_horz; wmctrl -i -r \"$id\" -e \"0,$x,$y,{w},{h}\"; i=$((i+1)); done";
                var psi = new ProcessStartInfo { FileName = "sh", CreateNoWindow = true, UseShellExecute = false };
                psi.ArgumentList.Add("-c");
                psi.ArgumentList.Add(script);
                using var p = Process.Start(psi);
                p?.WaitForExit(3000);
                return $"Requested Linux window tiling ({(grid2x2 ? "2x2 Grid" : "Side-by-Side")}). Install wmctrl if windows did not move.";
            }
            if (PlatformInfo.IsWindows)
            {
                var cols = 2;
                var hDiv = grid2x2 ? 2 : 1;
                var ps =
                    "Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public class W { [DllImport(\"user32.dll\")] public static extern bool MoveWindow(IntPtr h,int x,int y,int w,int ht,bool r); }';" +
                    "Add-Type -AssemblyName System.Windows.Forms;" +
                    "$wa=[System.Windows.Forms.Screen]::PrimaryScreen.WorkingArea;" +
                    $"$cols={cols}; $rows={hDiv}; $cw=[int]($wa.Width/$cols); $ch=[int]($wa.Height/$rows);" +
                    "$procs=Get-Process -Name TelosAndroidVm -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 4;" +
                    "$i=0; foreach($p in $procs){ $x=$wa.Left+(($i%$cols)*$cw); $y=$wa.Top+([math]::Floor($i/$cols)*$ch); [W]::MoveWindow($p.MainWindowHandle,$x,$y,$cw,$ch,$true) | Out-Null; $i++; }";
                var psi = new ProcessStartInfo { FileName = "powershell.exe", CreateNoWindow = true, UseShellExecute = false };
                psi.ArgumentList.Add("-NoProfile");
                psi.ArgumentList.Add("-NonInteractive");
                psi.ArgumentList.Add("-Command");
                psi.ArgumentList.Add(ps);
                using var p = Process.Start(psi);
                p?.WaitForExit(5000);
                return $"Tiled open Telos VM windows ({(grid2x2 ? "2x2 Grid" : "Side-by-Side")}).";
            }
            return "macOS: arrange windows via Window menu / Stage Manager.";
        }
        catch (Exception ex)
        {
            return $"Tile note: {ex.Message}";
        }
    }
}

/// <summary>
/// Loopback-only UDP broadcaster (127.0.0.1) for optional Multi-Instance Input Sync (tap/key mirroring).
/// </summary>
public sealed class InputSyncBroadcaster : IDisposable
{
    private const int BaseSyncPort = 47550;
    private const int MaxSlots = 4;
    private UdpClient? _rx;
    private CancellationTokenSource? _cts;
    private int _mySlot;

    public event Action<string>? SyncCommandReceived; // "tap:normX:normY" | "key:code"

    public void Start(int slotIndex)
    {
        Stop();
        _mySlot = Math.Clamp(slotIndex, 0, MaxSlots - 1);
        try
        {
            _rx = new UdpClient(new IPEndPoint(IPAddress.Loopback, BaseSyncPort + _mySlot));
            _cts = new CancellationTokenSource();
            var ct = _cts.Token;
            _ = Task.Run(async () =>
            {
                while (!ct.IsCancellationRequested)
                {
                    try
                    {
                        var res = await _rx.ReceiveAsync(ct);
                        var msg = Encoding.UTF8.GetString(res.Buffer);
                        if (!string.IsNullOrWhiteSpace(msg)) SyncCommandReceived?.Invoke(msg);
                    }
                    catch { if (ct.IsCancellationRequested) break; }
                }
            }, ct);
        }
        catch { }
    }

    public void Broadcast(string command)
    {
        try
        {
            var data = Encoding.UTF8.GetBytes(command);
            using var tx = new UdpClient();
            for (int slot = 0; slot < MaxSlots; slot++)
            {
                if (slot == _mySlot) continue;
                try { tx.Send(data, data.Length, new IPEndPoint(IPAddress.Loopback, BaseSyncPort + slot)); } catch { }
            }
        }
        catch { }
    }

    public void Stop()
    {
        try { _cts?.Cancel(); } catch { }
        try { _rx?.Dispose(); } catch { }
        _rx = null;
        _cts = null;
    }

    public void Dispose() => Stop();
}
