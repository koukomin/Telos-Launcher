using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

/// <summary>Bounded, session-owned client for QEMU's loopback human monitor.</summary>
public sealed class QemuMonitorClient
{
    private readonly SemaphoreSlim _lock = new(1, 1);
    private readonly object _sessionLock = new();
    private CancellationTokenSource? _session;
    private int _port = 4444;
    private const int MaxReplyBytes = 512 * 1024;
    public int Port
    {
        get { lock (_sessionLock) return _port; }
        set
        {
            if (value is < 1024 or > 65535) throw new ArgumentOutOfRangeException(nameof(value));
            lock (_sessionLock)
            {
                _session?.Cancel();
                _session?.Dispose();
                _port = value;
                _session = new CancellationTokenSource();
            }
        }
    }

    public void EndSession()
    {
        lock (_sessionLock)
        {
            _session?.Cancel();
            _session?.Dispose();
            _session = null;
        }
    }

    public async Task<string> SendCommandAsync(string command, int timeoutMs = 4000)
    {
        if (string.IsNullOrWhiteSpace(command) || command.Length > 4096 ||
            command.Any(c => c < 32 || c > 126))
            return "ERROR: Invalid monitor command.";
        CancellationTokenSource deadline;
        int port;
        lock (_sessionLock)
        {
            if (_session == null) return "ERROR: No active monitor session.";
            port = _port;
            deadline = CancellationTokenSource.CreateLinkedTokenSource(_session.Token);
        }
        using (deadline)
        {
            deadline.CancelAfter(Math.Clamp(timeoutMs, 100, 120_000));
            var token = deadline.Token;
            bool entered = false;
            try
            {
                await _lock.WaitAsync(token);
                entered = true;
                using var client = new TcpClient();
                await client.ConnectAsync(IPAddress.Loopback, port, token);
                using var stream = client.GetStream();
                await ReadPromptAsync(stream, token);
                await stream.WriteAsync(Encoding.ASCII.GetBytes(command + "\r\n"), token);
                await stream.FlushAsync(token);
                string received = await ReadPromptAsync(stream, token);
                token.ThrowIfCancellationRequested();
                return NormalizeReply(command, received);
            }
            catch (OperationCanceledException) { return "ERROR: Monitor request timed out or its VM session ended."; }
            catch (Exception ex) when (ex is IOException or SocketException or InvalidOperationException)
            { return $"ERROR: Monitor unavailable ({ex.GetType().Name})."; }
            finally { if (entered) _lock.Release(); }
        }
    }

    public Task<string> PauseAsync() => SendCommandAsync("stop");
    public Task<string> ResumeAsync() => SendCommandAsync("cont");
    public Task<string> ResetAsync() => SendCommandAsync("system_reset");
    public Task<string> PowerDownAsync() => SendCommandAsync("system_powerdown");
    public Task<string> SendCtrlAltDelAsync() => SendCommandAsync("sendkey ctrl-alt-delete");
    public Task<string> SaveSnapshotAsync(string name = "telos-quick") => SendCommandAsync($"savevm {SanitizeTag(name)}", 120_000);
    public Task<string> LoadSnapshotAsync(string name = "telos-quick") => SendCommandAsync($"loadvm {SanitizeTag(name)}", 120_000);

    public async Task<bool?> GetPausedStateAsync()
    {
        var resp = await SendCommandAsync("info status", 2000);
        return ParsePausedState(resp);
    }

    internal static bool? ParsePausedState(string response)
    {
        if (IsError(response)) return null;
        foreach (var line in response.Split('\n'))
        {
            var clean = line.Trim();
            if (clean.Equals("VM status: running", StringComparison.OrdinalIgnoreCase)) return false;
            if (clean.Equals("VM status: paused", StringComparison.OrdinalIgnoreCase) ||
                clean.StartsWith("VM status: paused (", StringComparison.OrdinalIgnoreCase)) return true;
        }
        return null;
    }

    public static bool IsError(string response) =>
        string.IsNullOrWhiteSpace(response) || response.StartsWith("ERROR:", StringComparison.OrdinalIgnoreCase) ||
        response.Equals("VM not running.", StringComparison.OrdinalIgnoreCase);

    internal static string NormalizeReply(string command, string response)
    {
        // HMP uses backspace and ANSI terminal sequences while echoing commands.
        response = Regex.Replace(response, "\\x1b\\[[0-?]*[ -/]*[@-~]", "");
        response = response.Replace("\r", "").Trim();
        if (response.EndsWith("(qemu)", StringComparison.Ordinal)) response = response[..^6].Trim();
        if (response.StartsWith(command, StringComparison.Ordinal))
            response = response[command.Length..].Trim();
        if (string.IsNullOrWhiteSpace(response)) return "OK";
        if (response.Split('\n').Any(line =>
        {
            var text = line.Trim();
            return text.StartsWith("Error", StringComparison.OrdinalIgnoreCase) ||
                text.StartsWith("Could not", StringComparison.OrdinalIgnoreCase) ||
                text.StartsWith("Cannot", StringComparison.OrdinalIgnoreCase) ||
                text.StartsWith("Failed", StringComparison.OrdinalIgnoreCase) ||
                text.StartsWith("unknown command", StringComparison.OrdinalIgnoreCase) ||
                text.Contains("not found", StringComparison.OrdinalIgnoreCase);
        }))
            return "ERROR: " + response;
        // The supported mutating HMP commands complete by returning an empty
        // reply and prompt. Do not treat arbitrary explanatory text as success.
        string verb = command.Split(' ', 2)[0];
        if (verb is "stop" or "cont" or "system_reset" or "system_powerdown" or "sendkey" or
            "savevm" or "loadvm" or "delvm" or "device_add" or "device_del" or "balloon")
            return response.Equals("OK", StringComparison.OrdinalIgnoreCase) ? "OK" : "ERROR: " + response;
        return response;
    }

    private static string SanitizeTag(string tag)
    {
        var sb = new StringBuilder();
        foreach (var ch in tag)
            if (char.IsAsciiLetterOrDigit(ch) || ch is '-' or '_' or '.') sb.Append(ch);
        return sb.Length == 0 ? "telos-quick" : sb.ToString();
    }

    private static async Task<string> ReadPromptAsync(NetworkStream stream, CancellationToken ct)
    {
        var buffer = new byte[4096];
        var output = new StringBuilder();
        int received = 0;
        while (true)
        {
            int read = await stream.ReadAsync(buffer, ct);
            if (read == 0) throw new IOException("Monitor disconnected before its prompt.");
            received += read;
            if (received > MaxReplyBytes) throw new IOException("Monitor reply exceeds limit.");
            output.Append(Encoding.ASCII.GetString(buffer, 0, read));
            if (output.ToString().TrimEnd().EndsWith("(qemu)", StringComparison.Ordinal)) return output.ToString();
        }
    }
}
