using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;

namespace Telos.AndroidVm;

/// A snapshot of one running guest, never a configurable future port.
internal sealed record LanGuestLease(int Port, CancellationToken Ending, Func<bool> IsCurrent)
{
    internal bool IsReady => !Ending.IsCancellationRequested && IsCurrent();
}

/// Session owns its listener and cancellation. Expiry closes the listener even
/// when no browser requests are in flight; every request is separately bounded.
internal sealed class LanSessionSafety : IDisposable
{
    internal static readonly TimeSpan DefaultLifetime = TimeSpan.FromMinutes(10);
    private readonly CancellationTokenSource _end;
    private readonly CancellationTokenRegistration _stopListener;
    private readonly LanGuestLease _guest;
    internal CancellationToken Token { get; }
    internal bool IsRunning => !Token.IsCancellationRequested && _guest.IsReady;
    internal int Port => _guest.Port;

    internal LanSessionSafety(TcpListener listener, LanGuestLease guest, TimeSpan? lifetime = null)
    {
        if (!guest.IsReady) throw new InvalidOperationException("The selected VM is not ready.");
        _guest = guest;
        _end = CancellationTokenSource.CreateLinkedTokenSource(guest.Ending);
        Token = _end.Token;
        _stopListener = Token.Register(() => { try { listener.Stop(); } catch { } });
        _end.CancelAfter(lifetime ?? DefaultLifetime);
    }

    internal void EnsureReady()
    {
        Token.ThrowIfCancellationRequested();
        if (!_guest.IsReady)
        {
            Stop();
            throw new OperationCanceledException("VM session ended.");
        }
    }

    // One monitor per explicitly started service; no background ADB probes when
    // stopped. A genuine offline response or timeout revokes the HTTP lease.
    internal async Task MonitorAsync(Func<CancellationToken, Task<bool>> probe, TimeSpan? interval = null)
    {
        try
        {
            using var timer = new PeriodicTimer(interval ?? TimeSpan.FromSeconds(4));
            while (await timer.WaitForNextTickAsync(Token))
            {
                EnsureReady();
                using var deadline = CancellationTokenSource.CreateLinkedTokenSource(Token);
                deadline.CancelAfter(TimeSpan.FromSeconds(4));
                if (!await probe(deadline.Token)) { Stop(); break; }
            }
        }
        catch (OperationCanceledException) { Stop(); }
        catch { Stop(); }
    }

    internal void Stop() { try { _end.Cancel(); } catch (ObjectDisposedException) { } }

    public void Dispose()
    {
        Stop();
        _stopListener.Dispose();
        _end.Dispose();
    }

    internal static IPAddress SelectAddress(bool lan)
    {
        if (!lan) return IPAddress.Loopback;
        foreach (var nic in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (nic.OperationalStatus != OperationalStatus.Up ||
                nic.NetworkInterfaceType is not (NetworkInterfaceType.Ethernet or NetworkInterfaceType.Wireless80211
                or NetworkInterfaceType.GigabitEthernet or NetworkInterfaceType.FastEthernetFx or NetworkInterfaceType.FastEthernetT))
                continue;
            foreach (var addr in nic.GetIPProperties().UnicastAddresses)
                if (IsPrivateLanAddress(addr.Address)) return addr.Address;
        }
        throw new InvalidOperationException("No private IPv4 LAN address found. Use local-only mode.");
    }

    internal static bool IsPrivateLanAddress(IPAddress ip)
    {
        if (ip.AddressFamily != AddressFamily.InterNetwork) return false;
        byte[] b = ip.GetAddressBytes();
        return b[0] == 10 || (b[0] == 172 && b[1] >= 16 && b[1] <= 31) || (b[0] == 192 && b[1] == 168);
    }

    internal static bool TryWebUri(string value, out Uri? uri)
    {
        uri = null;
        if (value.Length > 2048 || value.Any(c => char.IsControl(c) || char.IsWhiteSpace(c)) ||
            !Uri.TryCreate(value, UriKind.Absolute, out var parsed) ||
            parsed.Scheme is not ("http" or "https") || string.IsNullOrEmpty(parsed.Host) ||
            !string.IsNullOrEmpty(parsed.UserInfo) || !parsed.IsWellFormedOriginalString()) return false;
        uri = parsed;
        return true;
    }

    internal static bool TryGuestText(string value, out string encoded)
    {
        encoded = string.Empty;
        if (string.IsNullOrWhiteSpace(value) || value.Length > 4096 ||
            value.Any(c => c < 32 || c >= 127 || c is '\'' or '"' or ';' or '&' or '|' or '`' or '$' or '(' or ')' or '<' or '>' or '\\') || value.Contains("%s", StringComparison.Ordinal)) return false;
        encoded = value.Replace(" ", "%s");
        return true;
    }

    internal static bool TryParseQuery(string target, out Dictionary<string, string> values)
    {
        values = new Dictionary<string, string>(StringComparer.Ordinal);
        int q = target.IndexOf('?');
        if (q < 0) return true;
        foreach (var pair in target[(q + 1)..].Split('&', StringSplitOptions.RemoveEmptyEntries))
        {
            int i = pair.IndexOf('=');
            if (i <= 0 || !values.TryAdd(pair[..i], pair[(i + 1)..])) return false;
        }
        return true;
    }

    // Remote-view routes have no body. Read a complete bounded header rather
    // than treating a TCP packet as a request; reject smuggled/ambiguous bodies.
    internal static async Task<(string Method, string Target)?> ReadEmptyBodyRequestAsync(Stream stream, CancellationToken ct)
    {
        byte[] buffer = new byte[8192];
        int used = 0;
        int end = -1;
        while (used < buffer.Length && end < 0)
        {
            int read = await stream.ReadAsync(buffer.AsMemory(used), ct);
            if (read == 0) return null;
            int start = Math.Max(0, used - 3);
            used += read;
            for (int i = start; i <= used - 4; i++)
                if (buffer[i] == 13 && buffer[i + 1] == 10 && buffer[i + 2] == 13 && buffer[i + 3] == 10)
                { end = i; break; }
        }
        if (end < 0 || used != end + 4) return null;
        var lines = System.Text.Encoding.ASCII.GetString(buffer, 0, end).Split("\r\n");
        var parts = lines[0].Split(' ');
        if (parts.Length != 3 || parts[0] is not ("GET" or "POST") ||
            parts[2] is not ("HTTP/1.0" or "HTTP/1.1") || !parts[1].StartsWith('/')) return null;
        bool lengthSeen = false;
        foreach (var line in lines.Skip(1))
        {
            int sep = line.IndexOf(':');
            if (sep <= 0 || char.IsWhiteSpace(line[0])) return null;
            var key = line[..sep].Trim();
            if (key.Equals("Transfer-Encoding", StringComparison.OrdinalIgnoreCase)) return null;
            if (key.Equals("Content-Length", StringComparison.OrdinalIgnoreCase))
            {
                if (lengthSeen || line[(sep + 1)..].Trim() != "0") return null;
                lengthSeen = true;
            }
        }
        return (parts[0], parts[1]);
    }
}
