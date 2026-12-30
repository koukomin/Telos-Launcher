using System;
using System.Globalization;
using System.IO;
using System.Net.Sockets;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace Telos.AndroidVm;

/// <summary>
/// Pure managed loopback client for the local ADB server (127.0.0.1:5037).
/// Eliminates Process.Start(adb) fork overhead during frequent polling and shell probes.
/// </summary>
public static class AdbTcpClient
{
    private const string LoopbackHost = "127.0.0.1";
    private const int AdbServerPort = 5037;
    private static readonly Regex ResumedPkgRegex = new(
        @"(?:mResumedActivity|topResumedActivity|mFocusedApp|mCurrentFocus)[^\n]*?\s([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)/",
        RegexOptions.Compiled | RegexOptions.CultureInvariant);

    public static async Task<bool> IsServerListeningAsync(int timeoutMs = 350, CancellationToken ct = default)
    {
        try
        {
            using var client = new TcpClient();
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(timeoutMs);
            await client.ConnectAsync(LoopbackHost, AdbServerPort, cts.Token);
            return client.Connected;
        }
        catch
        {
            return false;
        }
    }

    /// <summary>
    /// Executes a shell command on the emulator at 127.0.0.1:<paramref name="devicePort"/> via the ADB daemon.
    /// Returns null if the ADB server is unreachable, transport fails, or timeout expires.
    /// </summary>
    public static async Task<string?> SendShellAsync(
        int devicePort,
        string command,
        int timeoutMs = 6000,
        int maxBytes = 256 * 1024,
        CancellationToken ct = default)
    {
        if (devicePort is < 1 or > 65535 || string.IsNullOrWhiteSpace(command))
        {
            return null;
        }

        try
        {
            using var client = new TcpClient { NoDelay = true };
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(timeoutMs);

            await client.ConnectAsync(LoopbackHost, AdbServerPort, cts.Token);
            using var stream = client.GetStream();

            var serial = $"127.0.0.1:{devicePort}";
            if (!await SendRequestAndExpectOkayAsync(stream, $"host:transport:{serial}", cts.Token))
            {
                return null;
            }

            if (!await SendRequestAndExpectOkayAsync(stream, $"shell:{command}", cts.Token))
            {
                return null;
            }

            using var ms = new MemoryStream(4096);
            var buf = new byte[4096];
            while (ms.Length < maxBytes)
            {
                var read = await stream.ReadAsync(buf.AsMemory(0, buf.Length), cts.Token);
                if (read <= 0)
                {
                    break;
                }
                var allowed = Math.Min(read, maxBytes - (int)ms.Length);
                ms.Write(buf, 0, allowed);
                if (allowed < read)
                {
                    break;
                }
            }

            return Encoding.UTF8.GetString(ms.GetBuffer(), 0, (int)ms.Length);
        }
        catch
        {
            return null;
        }
    }

    /// <summary>
    /// Reads a raw binary stream (e.g., unzip -p single icon PNG) from the guest via ADB TCP.
    /// Returns null when the daemon is unavailable or output exceeds maxBytes.
    /// </summary>
    public static async Task<byte[]?> SendShellBinaryAsync(
        int devicePort,
        string command,
        int timeoutMs = 6000,
        int maxBytes = 1024 * 1024,
        CancellationToken ct = default)
    {
        if (devicePort is < 1 or > 65535 || string.IsNullOrWhiteSpace(command))
        {
            return null;
        }

        try
        {
            using var client = new TcpClient { NoDelay = true };
            using var cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            cts.CancelAfter(timeoutMs);

            await client.ConnectAsync(LoopbackHost, AdbServerPort, cts.Token);
            using var stream = client.GetStream();

            var serial = $"127.0.0.1:{devicePort}";
            if (!await SendRequestAndExpectOkayAsync(stream, $"host:transport:{serial}", cts.Token))
            {
                return null;
            }

            if (!await SendRequestAndExpectOkayAsync(stream, $"exec:{command}", cts.Token))
            {
                return null;
            }

            using var ms = new MemoryStream(16384);
            var buf = new byte[8192];
            while (true)
            {
                var read = await stream.ReadAsync(buf.AsMemory(0, buf.Length), cts.Token);
                if (read <= 0)
                {
                    break;
                }
                if (ms.Length + read > maxBytes)
                {
                    return null;
                }
                ms.Write(buf, 0, read);
            }

            return ms.Length > 0 ? ms.ToArray() : null;
        }
        catch
        {
            return null;
        }
    }

    /// <summary>
    /// Returns the currently resumed Android package name, or null if unavailable.
    /// </summary>
    public static async Task<string?> GetForegroundPackageAsync(int devicePort, CancellationToken ct = default)
    {
        var output = await SendShellAsync(
            devicePort,
            "dumpsys activity activities | grep -m 3 -E 'topResumedActivity|mResumedActivity|mFocusedApp'",
            timeoutMs: 3000,
            maxBytes: 8192,
            ct: ct);

        if (string.IsNullOrWhiteSpace(output))
        {
            return null;
        }

        var match = ResumedPkgRegex.Match(output);
        if (!match.Success)
        {
            return null;
        }

        var pkg = match.Groups[1].Value.Trim();
        return pkg.Length is >= 3 and <= 160 ? pkg : null;
    }

    private static async Task<bool> SendRequestAndExpectOkayAsync(NetworkStream stream, string payload, CancellationToken ct)
    {
        var bodyBytes = Encoding.UTF8.GetBytes(payload);
        var header = bodyBytes.Length.ToString("x4", CultureInfo.InvariantCulture);
        var headerBytes = Encoding.ASCII.GetBytes(header);

        await stream.WriteAsync(headerBytes, ct);
        await stream.WriteAsync(bodyBytes, ct);
        await stream.FlushAsync(ct);

        var status = new byte[4];
        if (!await ReadExactAsync(stream, status, 4, ct))
        {
            return false;
        }

        var statusText = Encoding.ASCII.GetString(status);
        if (string.Equals(statusText, "OKAY", StringComparison.Ordinal))
        {
            return true;
        }

        if (string.Equals(statusText, "FAIL", StringComparison.Ordinal))
        {
            var lenBuf = new byte[4];
            if (await ReadExactAsync(stream, lenBuf, 4, ct) &&
                int.TryParse(Encoding.ASCII.GetString(lenBuf), NumberStyles.HexNumber, CultureInfo.InvariantCulture, out var failLen) &&
                failLen > 0 && failLen <= 4096)
            {
                var skip = new byte[failLen];
                await ReadExactAsync(stream, skip, failLen, ct);
            }
        }

        return false;
    }

    private static async Task<bool> ReadExactAsync(NetworkStream stream, byte[] buffer, int count, CancellationToken ct)
    {
        var offset = 0;
        while (offset < count)
        {
            var read = await stream.ReadAsync(buffer.AsMemory(offset, count - offset), ct);
            if (read <= 0)
            {
                return false;
            }
            offset += read;
        }
        return true;
    }
}
