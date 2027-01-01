using System.Buffers;
using System.Buffers.Binary;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using Avalonia;
using Avalonia.Input;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Threading;

namespace Telos.AndroidVm;

/// <summary>
/// Pure managed RFB 3.8 (VNC) client that renders QEMU's live screen directly into an Avalonia WriteableBitmap
/// without native window reparenting hacks (works on Windows, macOS, and Linux, x64 and ARM64).
/// Supports Raw (0), CopyRect (1), and DesktopSize (-223) encodings over localhost loopback.
/// </summary>
public sealed class EmbeddedVncClient : IDisposable
{
    private TcpClient? _tcp;
    private NetworkStream? _stream;
    // Published only after this exact RFB stream has authenticated and passed peer checks.
    private NetworkStream? _authenticatedKeyStream;
    private CancellationTokenSource? _cts;
    private Task? _loopTask;
    private readonly SemaphoreSlim _writeLock = new(1, 1);
    private readonly SemaphoreSlim _connectGate = new(1, 1);

    private int _width;
    private int _height;
    private byte[] _fbBytes = Array.Empty<byte>();
    private readonly object _fbLock = new();
    private int _dirtyMinY = int.MaxValue;
    private int _dirtyMaxY = -1;
    private int _framePending;
    private volatile bool _pausedIdle;
    private readonly VncZlibChunkStream _zlibInput = new();
    private ZLibStream? _zlibStream;

    private readonly Stopwatch _statsWatch = Stopwatch.StartNew();
    private int _framesInWindow;
    private long _bytesInWindow;

    public bool EnableZlibCompression { get; set; } = true;
    public double CurrentFps { get; private set; }
    public double CurrentKbps { get; private set; }
    public string ActiveEncoding { get; private set; } = "Raw";
    public DateTime LastFrameUtc { get; private set; } = DateTime.UtcNow;

    public void SetPausedIdle(bool idle) => _pausedIdle = idle;

    public WriteableBitmap? Framebuffer { get; private set; }
    public int FrameWidth => _width;
    public int FrameHeight => _height;
    public bool IsConnected { get; private set; }

    public event Action<WriteableBitmap?>? FramebufferUpdated;
    public event Action<bool, string>? ConnectionChanged;
    public event Action<string>? ServerClipboardReceived;
    // The RFB message must still be drained to preserve framing, but decoding
    // and publication require an affirmative, current host consent predicate.
    public Func<bool>? AcceptServerClipboard { get; set; }
    private bool ClipboardAllowed()
    {
        try { return AcceptServerClipboard?.Invoke() == true; }
        catch { return false; }
    }

    public async Task ConnectAsync(string host, int port, string password, Func<int, CancellationToken, Task> verifyPeer, TimeSpan timeout, CancellationToken ct = default)
    {
        await _connectGate.WaitAsync(ct);
        try
        {
            var previousLoop = _loopTask;
            var previousCts = _cts;
            Disconnect();
            if (previousLoop != null)
            {
                try { await previousLoop.WaitAsync(TimeSpan.FromSeconds(3), ct); }
                catch (OperationCanceledException) when (!ct.IsCancellationRequested) { }
                catch (TimeoutException) { throw new IOException("Previous VNC connection is still stopping."); }
            }
            previousCts?.Dispose();
            _loopTask = null;

            var session = CancellationTokenSource.CreateLinkedTokenSource(ct);
            _cts = session;
            using var deadline = CancellationTokenSource.CreateLinkedTokenSource(session.Token);
            deadline.CancelAfter(timeout);
            Exception? lastEx = null;
            while (!deadline.IsCancellationRequested)
            {
                var client = new TcpClient { NoDelay = true };
                try
                {
                    await client.ConnectAsync(host, port, deadline.Token);
                    if (!ReferenceEquals(_cts, session)) throw new OperationCanceledException(session.Token);
                    _tcp = client;
                    var stream = client.GetStream();
                    _stream = stream;
                    // The deadline applies to connection AND the entire handshake, including
                    // a peer that accepts TCP and never sends an RFB greeting.
                    if (client.Client.LocalEndPoint is not System.Net.IPEndPoint local)
                        throw new IOException("VNC client has no local endpoint.");
                    await PerformHandshakeAsync(stream, password, () => verifyPeer(local.Port, deadline.Token), deadline.Token);
                    await verifyPeer(local.Port, deadline.Token);
                    deadline.Token.ThrowIfCancellationRequested();
                    if (!ReferenceEquals(_cts, session)) throw new OperationCanceledException(session.Token);
                    Volatile.Write(ref _authenticatedKeyStream, stream);
                    IsConnected = true;
                    ConnectionChanged?.Invoke(true, "Connected");
                    _loopTask = Task.Run(() => ReceiveLoopAsync(stream, session.Token), session.Token);
                    return;
                }
                catch (Exception ex)
                {
                    lastEx = ex;
                    try { client.Dispose(); } catch { }
                    if (ReferenceEquals(_tcp, client)) { _tcp = null; _stream = null; }
                    if (deadline.IsCancellationRequested) break;
                    try { await Task.Delay(350, deadline.Token); }
                    catch (OperationCanceledException) { break; }
                }
            }

            if (!session.IsCancellationRequested)
                ConnectionChanged?.Invoke(false, deadline.IsCancellationRequested ? "VNC connection timed out." : lastEx?.Message ?? "VNC unavailable");
            if (ReferenceEquals(_cts, session)) _cts = null;
            session.Dispose();
            ct.ThrowIfCancellationRequested();
        }
        finally { _connectGate.Release(); }
    }

    public void Disconnect()
    {
        Interlocked.Exchange(ref _authenticatedKeyStream, null);
        IsConnected = false;
        try { _cts?.Cancel(); } catch { }
        try { _zlibStream?.Dispose(); } catch { }
        _zlibStream = null;
        try { _stream?.Dispose(); } catch { }
        try { _tcp?.Dispose(); } catch { }
        _stream = null;
        _tcp = null;
        _cts = null;
        CurrentFps = 0;
        CurrentKbps = 0;
    }

    public byte[]? CapturePngFrame()
    {
        lock (_fbLock)
        {
            if (Framebuffer == null || _width <= 0 || _height <= 0) return null;
            using var ms = new MemoryStream();
            Framebuffer.Save(ms);
            return ms.ToArray();
        }
    }

    public async Task SendPointerEventAsync(int x, int y, byte buttonMask)
    {
        var s = _stream;
        if (s == null || !IsConnected || _width <= 0 || _height <= 0) return;
        var cx = (ushort)Math.Clamp(x, 0, Math.Max(0, _width - 1));
        var cy = (ushort)Math.Clamp(y, 0, Math.Max(0, _height - 1));
        var msg = new byte[6];
        msg[0] = 5; // PointerEvent
        msg[1] = buttonMask;
        BinaryPrimitives.WriteUInt16BigEndian(msg.AsSpan(2, 2), cx);
        BinaryPrimitives.WriteUInt16BigEndian(msg.AsSpan(4, 2), cy);
        await SendBytesAsync(s, msg);
    }

    // Opaque identity for the exact authenticated stream. A stale input event
    // must not select whatever connection happens to be current after an await.
    public object? CaptureKeySession()
    {
        var stream = Volatile.Read(ref _authenticatedKeyStream);
        return IsConnected && ReferenceEquals(_stream, stream) ? stream : null;
    }

    public async Task SendKeyEventAsync(object session, uint keysym, bool down)
    {
        if (session is not NetworkStream s || !ReferenceEquals(CaptureKeySession(), s) || keysym == 0) return;
        var msg = new byte[8];
        msg[0] = 4; // KeyEvent
        msg[1] = down ? (byte)1 : (byte)0;
        BinaryPrimitives.WriteUInt32BigEndian(msg.AsSpan(4, 4), keysym);
        // SendBytesAsync writes only this captured stream, never the replacement.
        await SendBytesAsync(s, msg);
    }

    public Task SendKeyTapAsync(uint keysym)
    {
        var session = CaptureKeySession();
        return session == null ? Task.CompletedTask : SendKeyTapAsync(session, keysym);
    }

    private async Task SendKeyTapAsync(object session, uint keysym)
    {
        await SendKeyEventAsync(session, keysym, true);
        await Task.Delay(18);
        await SendKeyEventAsync(session, keysym, false);
    }

    public async Task SendTextAsync(string text)
    {
        var keysyms = VncTextKeysyms.Encode(text);
        var session = CaptureKeySession();
        if (session == null) return;
        foreach (var sym in keysyms)
        {
            if (!ReferenceEquals(CaptureKeySession(), session)) break;
            await SendKeyTapAsync(session, sym);
        }
    }

    private async Task SendBytesAsync(NetworkStream s, byte[] data)
    {
        try
        {
            // A partial write or a missed key-up is not recoverable on this RFB session.
            // Close only the captured stream on failure; never disconnect a new session.
            await VmHostSafety.WriteVncMessageAsync(s, _writeLock, data, TimeSpan.FromSeconds(2));
        }
        catch (Exception ex) when (ex is IOException or ObjectDisposedException or SocketException)
        {
            FailStream(s, ex.Message);
        }
    }

    private void FailStream(NetworkStream s, string reason)
    {
        Interlocked.CompareExchange(ref _authenticatedKeyStream, null, s);
        bool current = ReferenceEquals(_stream, s);
        if (current) IsConnected = false;
        try { s.Dispose(); } catch { }
        if (current && ReferenceEquals(_stream, s)) ConnectionChanged?.Invoke(false, reason);
    }

    private async Task PerformHandshakeAsync(NetworkStream s, string password, Func<Task> verifyPeer, CancellationToken ct)
    {
        // 1. ProtocolVersion
        var ver = new byte[12];
        await s.ReadExactlyAsync(ver, ct);
        if (!ver.SequenceEqual(Encoding.ASCII.GetBytes("RFB 003.008\n")))
            throw new IOException("Unsupported VNC protocol greeting.");
        // The exact QEMU process must report our accepted TCP connection
        // before any password response or application data is sent.
        await verifyPeer();
        await s.WriteAsync(Encoding.ASCII.GetBytes("RFB 003.008\n"), ct);

        // 2. Security types: require the per-process password
        var nTypesBuf = new byte[1];
        await s.ReadExactlyAsync(nTypesBuf, ct);
        int nTypes = nTypesBuf[0];
        if (nTypes == 0)
        {
            var reasonLenBuf = new byte[4];
            await s.ReadExactlyAsync(reasonLenBuf, ct);
            uint reasonLen = BinaryPrimitives.ReadUInt32BigEndian(reasonLenBuf);
            if (reasonLen > 1024) throw new IOException("VNC refusal message exceeds its safe size limit.");
            var reasonBuf = new byte[(int)reasonLen];
            if (reasonBuf.Length > 0) await s.ReadExactlyAsync(reasonBuf, ct);
            throw new IOException($"VNC refused: {Encoding.ASCII.GetString(reasonBuf)}");
        }
        var types = new byte[nTypes];
        await s.ReadExactlyAsync(types, ct);
        await VmHostSafety.AuthenticateVncAsync(s, types, password, ct);

        // 3. SecurityResult
        var secRes = new byte[4];
        await s.ReadExactlyAsync(secRes, ct);
        if (BinaryPrimitives.ReadUInt32BigEndian(secRes) != 0)
            throw new IOException("VNC authentication failed.");

        // 4. ClientInit (shared = 1)
        await s.WriteAsync(new byte[] { 1 }, ct);

        // 5. ServerInit
        var init = new byte[24];
        await s.ReadExactlyAsync(init, ct);
        int w = BinaryPrimitives.ReadUInt16BigEndian(init.AsSpan(0, 2));
        int h = BinaryPrimitives.ReadUInt16BigEndian(init.AsSpan(2, 2));
        uint nameLen = BinaryPrimitives.ReadUInt32BigEndian(init.AsSpan(20, 4));
        if (nameLen > 4096) throw new IOException("VNC display name exceeds its safe size limit.");
        _ = VmHostSafety.FramebufferByteCount(w, h);
        if (nameLen > 0)
        {
            var nameBuf = new byte[(int)nameLen];
            await s.ReadExactlyAsync(nameBuf, ct);
        }
        ResizeFramebuffer(w, h);

        // 6. SetPixelFormat -> 32bpp little-endian BGRA (matches Avalonia Bgra8888 natively)
        var pf = new byte[20];
        pf[0] = 0; // SetPixelFormat
        pf[4] = 32; // bits-per-pixel
        pf[5] = 24; // depth
        pf[6] = 0;  // big-endian-flag = false
        pf[7] = 1;  // true-color-flag = true
        BinaryPrimitives.WriteUInt16BigEndian(pf.AsSpan(8, 2), 255);  // red-max
        BinaryPrimitives.WriteUInt16BigEndian(pf.AsSpan(10, 2), 255); // green-max
        BinaryPrimitives.WriteUInt16BigEndian(pf.AsSpan(12, 2), 255); // blue-max
        pf[14] = 16; // red-shift
        pf[15] = 8;  // green-shift
        pf[16] = 0;  // blue-shift
        await s.WriteAsync(pf, ct);

        // 7. SetEncodings -> Zlib (6) [optional], CopyRect (1), Raw (0), DesktopSize (-223), LastRect (-224), CompressionLevel (-250)
        if (EnableZlibCompression)
        {
            var enc = new byte[4 + 6 * 4];
            enc[0] = 2; // SetEncodings
            BinaryPrimitives.WriteUInt16BigEndian(enc.AsSpan(2, 2), 6);
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(4, 4), 6);     // Zlib (RFC 6143)
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(8, 4), 1);     // CopyRect
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(12, 4), 0);    // Raw
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(16, 4), -223); // DesktopSize
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(20, 4), -224); // LastRect
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(24, 4), -250); // CompressionLevel 6
            await s.WriteAsync(enc, ct);
        }
        else
        {
            var enc = new byte[4 + 3 * 4];
            enc[0] = 2; // SetEncodings
            BinaryPrimitives.WriteUInt16BigEndian(enc.AsSpan(2, 2), 3);
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(4, 4), 1);     // CopyRect
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(8, 4), 0);     // Raw
            BinaryPrimitives.WriteInt32BigEndian(enc.AsSpan(12, 4), -223); // DesktopSize
            await s.WriteAsync(enc, ct);
        }

        // Reset Zlib persistent decoder for the new session
        try { _zlibStream?.Dispose(); } catch { }
        _zlibStream = null;
        _statsWatch.Restart();
        _framesInWindow = 0;
        _bytesInWindow = 0;

        // 8. Initial full framebuffer request
        await SendFramebufferUpdateRequestAsync(s, false, ct);
    }

    private void ResizeFramebuffer(int w, int h)
    {
        int bytes = VmHostSafety.FramebufferByteCount(w, h);
        WriteableBitmap? previous;
        lock (_fbLock)
        {
            previous = Framebuffer;
            _width = w;
            _height = h;
            _fbBytes = new byte[bytes];
            for (int i = 3; i < _fbBytes.Length; i += 4) _fbBytes[i] = 255;
            _dirtyMinY = 0;
            _dirtyMaxY = h - 1;
            Framebuffer = new WriteableBitmap(
                new PixelSize(w, h),
                new Vector(96, 96),
                PixelFormat.Bgra8888,
                AlphaFormat.Opaque);
        }
        PostFramebufferUpdated();
        if (previous != null) Dispatcher.UIThread.Post(() => previous.Dispose(), DispatcherPriority.Render);
    }

    private void PostFramebufferUpdated()
    {
        if (Interlocked.Exchange(ref _framePending, 1) == 1) return;
        Dispatcher.UIThread.Post(() =>
        {
            Interlocked.Exchange(ref _framePending, 0);
            FramebufferUpdated?.Invoke(Framebuffer);
        }, DispatcherPriority.Render);
    }

    private async Task SendFramebufferUpdateRequestAsync(NetworkStream s, bool incremental, CancellationToken ct)
    {
        var req = new byte[10];
        req[0] = 3; // FramebufferUpdateRequest
        req[1] = incremental ? (byte)1 : (byte)0;
        BinaryPrimitives.WriteUInt16BigEndian(req.AsSpan(6, 2), (ushort)Math.Max(1, _width));
        BinaryPrimitives.WriteUInt16BigEndian(req.AsSpan(8, 2), (ushort)Math.Max(1, _height));
        // RFB is request-driven: dropping this request freezes the display
        // until reconnect, because the server waits for the next request
        // while the client waits for an update. Wait for the writer instead.
        await VmHostSafety.WriteVncMessageAsync(s, _writeLock, req, TimeSpan.FromSeconds(5), ct);
    }

    private async Task ReceiveLoopAsync(NetworkStream s, CancellationToken ct)
    {
        var hdr = new byte[12];
        var msgType = new byte[1];
        try
        {
            while (!ct.IsCancellationRequested)
            {
                await s.ReadExactlyAsync(msgType, ct);
                switch (msgType[0])
                {
                    case 0: // FramebufferUpdate
                    {
                        var padAndCount = new byte[3];
                        await s.ReadExactlyAsync(padAndCount, ct);
                        int rectCount = BinaryPrimitives.ReadUInt16BigEndian(padAndCount.AsSpan(1, 2));
                        bool dirty = false;

                        for (int r = 0; r < rectCount; r++)
                        {
                            await s.ReadExactlyAsync(hdr, ct);
                            int rx = BinaryPrimitives.ReadUInt16BigEndian(hdr.AsSpan(0, 2));
                            int ry = BinaryPrimitives.ReadUInt16BigEndian(hdr.AsSpan(2, 2));
                            int rw = BinaryPrimitives.ReadUInt16BigEndian(hdr.AsSpan(4, 2));
                            int rh = BinaryPrimitives.ReadUInt16BigEndian(hdr.AsSpan(6, 2));
                            int enc = BinaryPrimitives.ReadInt32BigEndian(hdr.AsSpan(8, 4));

                            if (enc == -223) // DesktopSize
                            {
                                ResizeFramebuffer(rw, rh);
                                continue;
                            }
                            if (enc == 0) // Raw
                            {
                                if (!VmHostSafety.RectangleFits(rx, ry, rw, rh, _width, _height))
                                    throw new IOException("VNC raw rectangle lies outside the framebuffer.");
                                int rawLen = VmHostSafety.FramebufferByteCount(rw, rh);
                                var rawBuf = ArrayPool<byte>.Shared.Rent(rawLen);
                                try
                                {
                                    await s.ReadExactlyAsync(rawBuf.AsMemory(0, rawLen), ct);
                                    _bytesInWindow += rawLen;
                                    ActiveEncoding = "Raw";
                                    BlitRaw(rx, ry, rw, rh, rawBuf);
                                    dirty = true;
                                }
                                finally
                                {
                                    ArrayPool<byte>.Shared.Return(rawBuf);
                                }
                            }
                            else if (enc == 6) // Zlib (RFC 6143)
                            {
                                if (!VmHostSafety.RectangleFits(rx, ry, rw, rh, _width, _height))
                                    throw new IOException("VNC compressed rectangle lies outside the framebuffer.");
                                var lenHdr = new byte[4];
                                await s.ReadExactlyAsync(lenHdr, ct);
                                int zLen = (int)BinaryPrimitives.ReadUInt32BigEndian(lenHdr);
                                if (zLen <= 0 || zLen > 64 * 1024 * 1024)
                                    throw new IOException($"Invalid Zlib payload length: {zLen}");

                                int rawLen = VmHostSafety.FramebufferByteCount(rw, rh);
                                var zBuf = ArrayPool<byte>.Shared.Rent(zLen);
                                var rawBuf = ArrayPool<byte>.Shared.Rent(rawLen);
                                try
                                {
                                    await s.ReadExactlyAsync(zBuf.AsMemory(0, zLen), ct);
                                    _bytesInWindow += zLen + 4;
                                    _zlibInput.SetChunk(zBuf, zLen);
                                    _zlibStream ??= new ZLibStream(_zlibInput, CompressionMode.Decompress, leaveOpen: true);
                                    int filled = 0;
                                    while (filled < rawLen)
                                    {
                                        int got = _zlibStream.Read(rawBuf, filled, rawLen - filled);
                                        if (got <= 0) break;
                                        filled += got;
                                    }
                                    if (filled != rawLen)
                                        throw new IOException("Incomplete VNC compressed rectangle.");
                                    ActiveEncoding = "Zlib";
                                    BlitRaw(rx, ry, rw, rh, rawBuf);
                                    dirty = true;
                                }
                                finally
                                {
                                    ArrayPool<byte>.Shared.Return(rawBuf);
                                    ArrayPool<byte>.Shared.Return(zBuf);
                                }
                            }
                            else if (enc == 1) // CopyRect
                            {
                                var srcBuf = new byte[4];
                                await s.ReadExactlyAsync(srcBuf, ct);
                                _bytesInWindow += 4;
                                int sx = BinaryPrimitives.ReadUInt16BigEndian(srcBuf.AsSpan(0, 2));
                                int sy = BinaryPrimitives.ReadUInt16BigEndian(srcBuf.AsSpan(2, 2));
                                CopyRect(sx, sy, rx, ry, rw, rh);
                                dirty = true;
                            }
                            else if (enc == -224) // LastRect pseudo-encoding
                            {
                                break;
                            }
                            else
                            {
                                throw new IOException($"Unsupported VNC encoding: {enc}");
                            }
                        }

                        if (dirty)
                        {
                            LastFrameUtc = DateTime.UtcNow;
                            FlushToBitmap();
                            PostFramebufferUpdated();
                            _framesInWindow++;
                            var elapsedSec = _statsWatch.Elapsed.TotalSeconds;
                            if (elapsedSec >= 1.0)
                            {
                                CurrentFps = _framesInWindow / elapsedSec;
                                CurrentKbps = (_bytesInWindow * 8.0) / 1000.0 / elapsedSec;
                                _framesInWindow = 0;
                                _bytesInWindow = 0;
                                _statsWatch.Restart();
                            }
                        }
                        await Task.Delay(_pausedIdle ? 250 : 16, ct); // Adaptive backoff when hidden/paused
                        await SendFramebufferUpdateRequestAsync(s, true, ct);
                        break;
                    }
                    case 1: // SetColourMapEntries (skip)
                    {
                        var h5 = new byte[5];
                        await s.ReadExactlyAsync(h5, ct);
                        int count = BinaryPrimitives.ReadUInt16BigEndian(h5.AsSpan(3, 2));
                        var skip = new byte[count * 6];
                        if (skip.Length > 0) await s.ReadExactlyAsync(skip, ct);
                        break;
                    }
                    case 2: // Bell
                        break;
                    case 3: // ServerCutText (forward to host clipboard hook)
                    {
                        var h7 = new byte[7];
                        await s.ReadExactlyAsync(h7, ct);
                        uint payloadLength = BinaryPrimitives.ReadUInt32BigEndian(h7.AsSpan(3, 4));
                        if (payloadLength > 256 * 1024)
                            throw new IOException("VNC clipboard payload exceeds the safe size limit.");
                        int len = (int)payloadLength;
                        if (len > 0)
                        {
                            if (VmDataSharingPolicy.ShouldDecodeClipboard(len, ClipboardAllowed()))
                            {
                                var textBuf = ArrayPool<byte>.Shared.Rent(len);
                                try
                                {
                                    await s.ReadExactlyAsync(textBuf.AsMemory(0, len), ct);
                                    if (ClipboardAllowed())
                                    {
                                        var text = Encoding.Latin1.GetString(textBuf, 0, len);
                                        if (VmDataSharingPolicy.AcceptClipboard(text))
                                            ServerClipboardReceived?.Invoke(text);
                                    }
                                }
                                finally { ArrayPool<byte>.Shared.Return(textBuf, clearArray: true); }
                            }
                            else
                            {
                                // No clipboard allocation proportional to the
                                // incoming frame and no decoding while denied.
                                var discard = ArrayPool<byte>.Shared.Rent(Math.Min(len, 4096));
                                try
                                {
                                    int remaining = len;
                                    while (remaining > 0)
                                    {
                                        int count = Math.Min(remaining, 4096);
                                        await s.ReadExactlyAsync(discard.AsMemory(0, count), ct);
                                        remaining -= count;
                                    }
                                }
                                finally { ArrayPool<byte>.Shared.Return(discard, clearArray: true); }
                            }
                        }
                        break;
                    }
                    default:
                        throw new IOException("Unsupported VNC server message.");
                }
            }
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { }
        catch (Exception ex)
        {
            // Normal Stop cancels the session; a failed write/read instead closes this
            // stream so neither an incomplete message nor a dropped request can continue.
            if (!ct.IsCancellationRequested && ReferenceEquals(_stream, s) && IsConnected)
                FailStream(s, ex.Message);
        }
        finally
        {
            Interlocked.CompareExchange(ref _authenticatedKeyStream, null, s);
            if (ReferenceEquals(_stream, s)) IsConnected = false;
            try { s.Dispose(); } catch { }
        }
    }

    private void BlitRaw(int rx, int ry, int rw, int rh, byte[] raw)
    {
        lock (_fbLock)
        {
            if (_width <= 0 || _height <= 0) return;
            int srcStride = rw * 4;
            int dstStride = _width * 4;
            int copyW = Math.Min(rw, _width - rx);
            if (rx < 0 || copyW <= 0) return;
            int copyBytes = copyW * 4;
            for (int row = 0; row < rh; row++)
            {
                int dy = ry + row;
                if (dy < 0 || dy >= _height) continue;
                int srcOff = row * srcStride;
                int dstOff = dy * dstStride + rx * 4;
                Buffer.BlockCopy(raw, srcOff, _fbBytes, dstOff, copyBytes);
                // Ensure opaque alpha byte
                for (int a = dstOff + 3; a < dstOff + copyBytes; a += 4)
                    _fbBytes[a] = 255;
                if (dy < _dirtyMinY) _dirtyMinY = dy;
                if (dy > _dirtyMaxY) _dirtyMaxY = dy;
            }
        }
    }

    private void CopyRect(int sx, int sy, int dx, int dy, int w, int h)
    {
        lock (_fbLock)
        {
            if (!VmHostSafety.RectangleFits(sx, sy, w, h, _width, _height) ||
                !VmHostSafety.RectangleFits(dx, dy, w, h, _width, _height))
                throw new IOException("VNC CopyRect lies outside the framebuffer.");
            int tmpLen = VmHostSafety.FramebufferByteCount(w, h);
            var tmp = ArrayPool<byte>.Shared.Rent(tmpLen);
            try
            {
                int stride = _width * 4;
                int rowBytes = w * 4;
                for (int row = 0; row < h; row++)
                    Buffer.BlockCopy(_fbBytes, (sy + row) * stride + sx * 4, tmp, row * rowBytes, rowBytes);
                BlitRaw(dx, dy, w, h, tmp);
            }
            finally
            {
                ArrayPool<byte>.Shared.Return(tmp);
            }
        }
    }

    private void FlushToBitmap()
    {
        lock (_fbLock)
        {
            var bmp = Framebuffer;
            if (bmp == null || _width <= 0 || _height <= 0) return;
            if (_dirtyMaxY < _dirtyMinY) return;
            int minY = Math.Clamp(_dirtyMinY, 0, _height - 1);
            int maxY = Math.Clamp(_dirtyMaxY, minY, _height - 1);
            _dirtyMinY = int.MaxValue;
            _dirtyMaxY = -1;

            using var fb = bmp.Lock();
            int rowBytes = _width * 4;
            int dirtyRows = maxY - minY + 1;
            if (fb.RowBytes == rowBytes)
            {
                int offset = minY * rowBytes;
                Marshal.Copy(_fbBytes, offset, fb.Address + offset, dirtyRows * rowBytes);
            }
            else
            {
                for (int y = minY; y <= maxY; y++)
                    Marshal.Copy(_fbBytes, y * rowBytes, fb.Address + y * fb.RowBytes, rowBytes);
            }
        }
    }

    public static uint MapAvaloniaKeyToKeysym(Key key, KeyModifiers mods)
    {
        bool shift = mods.HasFlag(KeyModifiers.Shift);
        if (key is >= Key.A and <= Key.Z)
        {
            int offset = key - Key.A;
            return (uint)((shift ? 'A' : 'a') + offset);
        }
        if (key is >= Key.D0 and <= Key.D9)
        {
            int d = key - Key.D0;
            if (!shift) return (uint)('0' + d);
            return d switch
            {
                0 => ')', 1 => '!', 2 => '@', 3 => '#', 4 => '$',
                5 => '%', 6 => '^', 7 => '&', 8 => '*', 9 => '(', _ => (uint)('0' + d)
            };
        }
        return key switch
        {
            Key.Space => ' ',
            Key.Enter or Key.Return => 0xFF0D,
            Key.Back => 0xFF08,
            Key.Tab => 0xFF09,
            Key.Escape => 0xFF1B,
            Key.Delete => 0xFFFF,
            Key.Insert => 0xFF63,
            Key.Home => 0xFF50,
            Key.End => 0xFF57,
            Key.PageUp => 0xFF55,
            Key.PageDown => 0xFF56,
            Key.Left => 0xFF51,
            Key.Up => 0xFF52,
            Key.Right => 0xFF53,
            Key.Down => 0xFF54,
            Key.LeftShift => 0xFFE1,
            Key.RightShift => 0xFFE2,
            Key.LeftCtrl => 0xFFE3,
            Key.RightCtrl => 0xFFE4,
            Key.LeftAlt => 0xFFE9,
            Key.RightAlt => 0xFFEA,
            Key.LWin => 0xFFEB,
            Key.RWin => 0xFFEC,
            Key.F1 => 0xFFBE, Key.F2 => 0xFFBF, Key.F3 => 0xFFC0, Key.F4 => 0xFFC1,
            Key.F5 => 0xFFC2, Key.F6 => 0xFFC3, Key.F7 => 0xFFC4, Key.F8 => 0xFFC5,
            Key.F9 => 0xFFC6, Key.F10 => 0xFFC7, Key.F11 => 0xFFC8, Key.F12 => 0xFFC9,
            Key.OemMinus => shift ? (uint)'_' : '-',
            Key.OemPlus => shift ? (uint)'+' : '=',
            Key.OemComma => shift ? (uint)'<' : ',',
            Key.OemPeriod => shift ? (uint)'>' : '.',
            Key.OemQuestion => shift ? (uint)'?' : '/',
            Key.OemSemicolon => shift ? (uint)':' : ';',
            Key.OemQuotes => shift ? (uint)'"' : '\'',
            Key.OemOpenBrackets => shift ? (uint)'{' : '[',
            Key.OemCloseBrackets => shift ? (uint)'}' : ']',
            Key.OemPipe => shift ? (uint)'|' : '\\',
            Key.OemTilde => shift ? (uint)'~' : '`',
            _ => 0,
        };
    }

    public void Dispose() => Disconnect();

    /// <summary>
    /// Feeds discrete RFC 6143 Zlib rectangle payloads into a single persistent ZLibStream.
    /// </summary>
    private sealed class VncZlibChunkStream : Stream
    {
        private byte[] _buffer = Array.Empty<byte>();
        private int _offset;
        private int _length;

        public void SetChunk(byte[] buf, int length)
        {
            _buffer = buf;
            _offset = 0;
            _length = length;
        }

        public override int Read(byte[] buffer, int offset, int count)
        {
            int avail = _length - _offset;
            if (avail <= 0) return 0;
            int toCopy = Math.Min(avail, count);
            Buffer.BlockCopy(_buffer, _offset, buffer, offset, toCopy);
            _offset += toCopy;
            return toCopy;
        }

        public override bool CanRead => true;
        public override bool CanSeek => false;
        public override bool CanWrite => false;
        public override long Length => _length;
        public override long Position { get => _offset; set => throw new NotSupportedException(); }
        public override void Flush() { }
        public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();
        public override void SetLength(long value) => throw new NotSupportedException();
        public override void Write(byte[] buffer, int offset, int count) => throw new NotSupportedException();
    }
}
