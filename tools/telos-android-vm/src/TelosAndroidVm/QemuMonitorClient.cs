using System.Net.Sockets;
using System.Text;

namespace Telos.AndroidVm;

/// <summary>
/// Lightweight client for QEMU's loopback-only human monitor (-monitor tcp:127.0.0.1:PORT,server,nowait).
/// </summary>
public sealed class QemuMonitorClient
{
    private readonly string _host = "127.0.0.1";
    private readonly SemaphoreSlim _lock = new(1, 1);

    public int Port { get; set; } = 4444;

    public async Task<string> SendCommandAsync(string command, int timeoutMs = 4000)
    {
        await _lock.WaitAsync();
        try
        {
            using var cts = new CancellationTokenSource(timeoutMs);
            using var client = new TcpClient();
            await client.ConnectAsync(_host, Port, cts.Token);
            using var stream = client.GetStream();

            // Drain greeting prompt briefly
            var buf = new byte[4096];
            await ReadAvailableAsync(stream, buf, 220, cts.Token);

            var payload = Encoding.ASCII.GetBytes(command + "\r\n");
            await stream.WriteAsync(payload, cts.Token);
            await stream.FlushAsync(cts.Token);

            return await ReadAvailableAsync(stream, buf, 450, cts.Token);
        }
        catch (Exception ex)
        {
            return $"ERROR: {ex.Message}";
        }
        finally
        {
            _lock.Release();
        }
    }

    public Task<string> PauseAsync() => SendCommandAsync("stop");
    public Task<string> ResumeAsync() => SendCommandAsync("cont");
    public Task<string> ResetAsync() => SendCommandAsync("system_reset");
    public Task<string> PowerDownAsync() => SendCommandAsync("system_powerdown");
    public Task<string> SendCtrlAltDelAsync() => SendCommandAsync("sendkey ctrl-alt-delete");
    public Task<string> SaveSnapshotAsync(string name = "telos-quick") => SendCommandAsync($"savevm {SanitizeTag(name)}", 15_000);
    public Task<string> LoadSnapshotAsync(string name = "telos-quick") => SendCommandAsync($"loadvm {SanitizeTag(name)}", 15_000);

    public async Task<bool> IsPausedAsync()
    {
        var resp = await SendCommandAsync("info status", 2000);
        return resp.Contains("paused", StringComparison.OrdinalIgnoreCase);
    }

    private static string SanitizeTag(string tag)
    {
        var sb = new StringBuilder();
        foreach (var ch in tag)
            if (char.IsLetterOrDigit(ch) || ch is '-' or '_') sb.Append(ch);
        return sb.Length == 0 ? "telos-quick" : sb.ToString();
    }

    private static async Task<string> ReadAvailableAsync(NetworkStream stream, byte[] buf, int waitMs, CancellationToken ct)
    {
        var sb = new StringBuilder();
        var deadline = DateTime.UtcNow.AddMilliseconds(waitMs);
        while (DateTime.UtcNow < deadline && !ct.IsCancellationRequested)
        {
            if (stream.DataAvailable)
            {
                var read = await stream.ReadAsync(buf, ct);
                if (read <= 0) break;
                sb.Append(Encoding.ASCII.GetString(buf, 0, read));
                if (sb.ToString().Contains("(qemu)")) break;
            }
            else
            {
                await Task.Delay(25, ct);
            }
        }
        return sb.ToString();
    }
}
