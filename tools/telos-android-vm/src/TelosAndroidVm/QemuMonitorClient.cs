using System.Text;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

/// <summary>QMP over the exact child process's inherited pipes. No network monitor.</summary>
public sealed class QemuMonitorClient
{
    private readonly SemaphoreSlim _lock = new(1, 1);
    private readonly object _sessionLock = new();
    private PipeSession? _session;
    private const int MaxReplyBytes = 512 * 1024;

    private sealed class PipeSession(Stream input, Stream output)
    {
        internal readonly CancellationTokenSource Ended = new();
        internal readonly TaskCompletionSource Greeting = new(TaskCreationOptions.RunContinuationsAsynchronously);
        internal readonly Stream Input = input;
        internal readonly Stream Output = output;
        internal TaskCompletionSource<System.Text.Json.JsonElement>? Reply;
        internal long ReplyId;
        internal long Sequence;
        internal bool Ready;
        internal Task Reader = Task.CompletedTask;
    }

    // Only the controller passes the newly started child's actual stdin/stdout.
    internal Task AttachPipes(Stream input, Stream output)
    {
        lock (_sessionLock)
        {
            _session?.Ended.Cancel();
            var session = new PipeSession(input, output);
            _session = session;
            session.Reader = ReadRepliesAsync(session);
            return session.Reader;
        }
    }

    internal async Task InitializeAsync(CancellationToken ct)
    {
        PipeSession session;
        lock (_sessionLock) session = _session ?? throw new IOException("No QMP child session.");
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct, session.Ended.Token);
        deadline.CancelAfter(TimeSpan.FromSeconds(15));
        try
        {
            await session.Greeting.Task.WaitAsync(deadline.Token);
            var result = await ExchangeAsync(session, "qmp_capabilities", null, deadline.Token);
            if (!result.TryGetProperty("return", out _))
                throw new IOException("QEMU rejected QMP capabilities.");
            lock (_sessionLock)
            {
                if (!ReferenceEquals(_session, session)) throw new IOException("QEMU session changed.");
                session.Ready = true;
            }
        }
        catch { session.Ended.Cancel(); throw; }
    }

    internal async Task VerifyVncListenerAsync(int port, CancellationToken ct, int? clientPort = null)
    {
        PipeSession session;
        lock (_sessionLock)
            session = _session is { Ready: true } current && !current.Ended.IsCancellationRequested
                ? current : throw new IOException("No verified QMP session.");
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct, session.Ended.Token);
        deadline.CancelAfter(TimeSpan.FromSeconds(5));
        bool entered = false;
        try
        {
            await _lock.WaitAsync(deadline.Token);
            entered = true;
            var response = await ExchangeAsync(session, "query-vnc", null, deadline.Token);
            if (!response.TryGetProperty("return", out var vnc) || !IsExpectedVncListener(vnc, port))
                throw new IOException("QEMU did not confirm the requested password-protected loopback display.");
            if (clientPort is int client && !IsExpectedVncClient(vnc, client))
                throw new VncPeerMismatchException();
        }
        catch (VncPeerMismatchException) { throw; }
        catch { if (entered) session.Ended.Cancel(); throw; }
        finally { if (entered) _lock.Release(); }
    }

    internal static bool IsExpectedVncListener(System.Text.Json.JsonElement vnc, int port) =>
        vnc.ValueKind == System.Text.Json.JsonValueKind.Object &&
        vnc.TryGetProperty("enabled", out var enabled) && enabled.ValueKind == System.Text.Json.JsonValueKind.True &&
        vnc.TryGetProperty("host", out var host) && host.ValueKind == System.Text.Json.JsonValueKind.String &&
        host.GetString() == "127.0.0.1" &&
        vnc.TryGetProperty("service", out var service) && service.ValueKind == System.Text.Json.JsonValueKind.String &&
        service.GetString() == port.ToString(System.Globalization.CultureInfo.InvariantCulture) &&
        vnc.TryGetProperty("auth", out var auth) && auth.ValueKind == System.Text.Json.JsonValueKind.String &&
        auth.GetString() == "vnc";

    private sealed class VncPeerMismatchException() : IOException("The exact QEMU process did not confirm this VNC connection.");

    internal static bool IsExpectedVncClient(System.Text.Json.JsonElement vnc, int clientPort) =>
        vnc.TryGetProperty("clients", out var clients) && clients.ValueKind == System.Text.Json.JsonValueKind.Array &&
        clients.EnumerateArray().Any(client => client.ValueKind == System.Text.Json.JsonValueKind.Object &&
            client.TryGetProperty("host", out var host) && host.ValueKind == System.Text.Json.JsonValueKind.String &&
            host.GetString() == "127.0.0.1" &&
            client.TryGetProperty("service", out var service) && service.ValueKind == System.Text.Json.JsonValueKind.String &&
            service.GetString() == clientPort.ToString(System.Globalization.CultureInfo.InvariantCulture));

    public void EndSession()
    {
        lock (_sessionLock)
        {
            _session?.Ended.Cancel();
            _session = null;
        }
    }

    internal static bool IsUnverifiedRamSnapshotCommand(string command)
    {
        string verb = command.TrimStart().Split(' ', 2)[0];
        return verb is "savevm" or "loadvm";
    }

    public async Task<string> SendCommandAsync(string command, int timeoutMs = 4000)
    {
        if (string.IsNullOrWhiteSpace(command) || command.Length > 4096 ||
            command.Any(c => c < 32 || c > 126))
            return "ERROR: Invalid monitor command.";
        // No callers may create or restore unverified RAM state via raw HMP.
        // Listing and explicitly requested deletion of existing snapshots remain available.
        if (IsUnverifiedRamSnapshotCommand(command))
            return "ERROR: RAM snapshot save/restore is disabled pending verified encrypted resume support.";
        PipeSession? session;
        lock (_sessionLock)
        {
            session = _session;
            if (session == null || !session.Ready || session.Ended.IsCancellationRequested)
                return "ERROR: No active monitor session.";
        }
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(session.Ended.Token);
        deadline.CancelAfter(Math.Clamp(timeoutMs, 100, 120_000));
        var token = deadline.Token;
        bool entered = false;
        try
        {
            await _lock.WaitAsync(token);
            entered = true;
            var response = await ExchangeAsync(session, "human-monitor-command",
                new Dictionary<string, object> { ["command-line"] = command }, token);
            if (response.TryGetProperty("error", out _)) return "ERROR: QEMU rejected monitor command.";
            if (!response.TryGetProperty("return", out var value) || value.ValueKind != System.Text.Json.JsonValueKind.String)
                throw new IOException("Invalid QMP monitor response.");
            return NormalizeReply(command, value.GetString() ?? "");
        }
        catch (OperationCanceledException)
        {
            // A timed-out in-flight command has unknown outcome. Never associate
            // any later reply with another operation; disable the monitor.
            if (entered) session.Ended.Cancel();
            return "ERROR: Monitor request timed out or its VM session ended.";
        }
        catch (Exception ex) when (ex is IOException or InvalidOperationException or System.Text.Json.JsonException)
        {
            session.Ended.Cancel();
            return $"ERROR: Monitor unavailable ({ex.GetType().Name}).";
        }
        finally { if (entered) _lock.Release(); }
    }

    private async Task<System.Text.Json.JsonElement> ExchangeAsync(PipeSession session, string command,
        Dictionary<string, object>? arguments, CancellationToken ct)
    {
        ct.ThrowIfCancellationRequested();
        var completion = new TaskCompletionSource<System.Text.Json.JsonElement>(TaskCreationOptions.RunContinuationsAsynchronously);
        long id;
        lock (_sessionLock)
        {
            if (!ReferenceEquals(_session, session) || session.Ended.IsCancellationRequested)
                throw new IOException("QMP child session ended.");
            id = ++session.Sequence;
            session.ReplyId = id;
            session.Reply = completion;
        }
        var request = new Dictionary<string, object> { ["execute"] = command, ["id"] = id };
        if (arguments != null) request["arguments"] = arguments;
        byte[] bytes = Encoding.UTF8.GetBytes(System.Text.Json.JsonSerializer.Serialize(request) + "\n");
        try
        {
            await session.Input.WriteAsync(bytes, ct);
            await session.Input.FlushAsync(ct);
            return await completion.Task.WaitAsync(ct);
        }
        finally
        {
            lock (_sessionLock)
                if (ReferenceEquals(session.Reply, completion)) session.Reply = null;
        }
    }

    private async Task ReadRepliesAsync(PipeSession session)
    {
        // Keep draining stdout for the child's lifetime, even after a timeout
        // disables control. This prevents a noisy QEMU process blocking on its pipe.
        byte[] chunk = new byte[4096];
        using var line = new MemoryStream();
        try
        {
            int read;
            while ((read = await session.Output.ReadAsync(chunk)) != 0)
            {
                if (session.Ended.IsCancellationRequested) continue;
                for (int i = 0; i < read; i++)
                {
                    if (chunk[i] != (byte)'\n')
                    {
                        if (line.Length >= MaxReplyBytes) throw new IOException("QMP reply exceeds limit.");
                        line.WriteByte(chunk[i]);
                        continue;
                    }
                    if (line.Length == 0) continue;
                    using var document = System.Text.Json.JsonDocument.Parse(line.ToArray());
                    line.SetLength(0);
                    var root = document.RootElement;
                    if (root.ValueKind != System.Text.Json.JsonValueKind.Object)
                        throw new IOException("Invalid QMP message.");
                    if (root.TryGetProperty("QMP", out var greeting) && greeting.ValueKind == System.Text.Json.JsonValueKind.Object)
                    {
                        if (!session.Greeting.TrySetResult()) throw new IOException("Unexpected QMP greeting.");
                        continue;
                    }
                    if (root.TryGetProperty("event", out _)) continue;
                    lock (_sessionLock)
                    {
                        if (!session.Ended.IsCancellationRequested && ReferenceEquals(_session, session))
                        {
                            if (!root.TryGetProperty("id", out var id) || !id.TryGetInt64(out long n) ||
                                n != session.ReplyId || session.Reply == null ||
                                (!root.TryGetProperty("return", out _) && !root.TryGetProperty("error", out _)) ||
                                !session.Reply.TrySetResult(root.Clone()))
                                throw new IOException("Unmatched QMP reply.");
                        }
                    }
                }
            }
        }
        catch (Exception ex) when (ex is IOException or InvalidOperationException or System.Text.Json.JsonException)
        {
            session.Ended.Cancel();
            // The original pipe is still owned by the process; drain until exit.
            try { await session.Output.CopyToAsync(Stream.Null); } catch { }
        }
        finally { session.Ended.Cancel(); }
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

}
