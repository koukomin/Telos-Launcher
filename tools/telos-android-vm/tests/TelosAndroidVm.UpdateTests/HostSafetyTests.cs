using Telos.AndroidVm;
internal static class HostSafetyTests
{
    static void Check(bool condition) { if (!condition) throw new Exception("Host safety assertion failed."); }
    static void Reject(Action action)
    {
        try { action(); } catch (Exception ex) when (ex is IOException or InvalidOperationException or ArgumentException or InvalidDataException) { return; }
        throw new Exception("Expected rejection.");
    }
    static async Task RejectAsync(Func<Task> action)
    {
        try { await action(); } catch (Exception ex) when (ex is IOException or InvalidOperationException or OperationCanceledException or InvalidDataException) { return; }
        throw new Exception("Expected rejection.");
    }
    internal static Task AddonMetadata()
    {
        string? Read(string json) { using var doc = System.Text.Json.JsonDocument.Parse(json); return VmHostSafety.ReadPublishedAddonDigest(doc.RootElement); }
        Check(Read("{}") == null && Read("{\"digest\":null}") == null);
        Check(Read("{\"digest\":\"SHA256:" + new string('A', 64) + "\"}") == new string('a',64));
        Reject(() => Read("{\"digest\":\"sha256:bad\"}"));
        Reject(() => Read("{\"digest\":123}"));
        Reject(() => Read("{\"digest\":\"\"}"));
        Check(VmHostSafety.ApkInstallConfirmed(0, "Performing Streamed Install\nSuccess\r\n"));
        Check(!VmHostSafety.ApkInstallConfirmed(1, "Success") &&
              !VmHostSafety.ApkInstallConfirmed(0, "Failure [INSTALL_FAILED]") &&
              !VmHostSafety.ApkInstallConfirmed(0, ""));
        return Task.CompletedTask;
    }

    internal static Task Secrets(string work)
    {
        Reject(() => VmHostSafety.RequireEncryptionPassword(true, ""));
        VmHostSafety.RequireEncryptionPassword(false, "");
        string value = new string('x', 8193);
        string file = VmHostSafety.CreateSecretFile(value, work);
        Check(File.ReadAllText(file) == value);
        if (!OperatingSystem.IsWindows()) Check(File.GetUnixFileMode(file) == (UnixFileMode.UserRead | UnixFileMode.UserWrite));
        VmHostSafety.WipeSecretFile(file);
        Check(!File.Exists(file));
        return Task.CompletedTask;
    }
    internal static async Task AtomicCopy(string work)
    {
        string source = Path.Combine(work, "copy-src"), destination = Path.Combine(work, "copy-dst");
        await File.WriteAllTextAsync(source, "candidate"); await File.WriteAllTextAsync(destination, "original");
        await RejectAsync(() => VmHostSafety.AtomicCopyAsync(source, destination, false));
        Check(File.ReadAllText(destination) == "original");
        await RejectAsync(() => VmHostSafety.AtomicCopyAsync(source, destination, true, validateCandidate: _ => throw new InvalidDataException("fixture rejected")));
        Check(File.ReadAllText(destination) == "original");
        await VmHostSafety.AtomicCopyAsync(source, destination, true);
        Check(File.ReadAllText(destination) == "candidate");
        await File.WriteAllTextAsync(source, "new");
        string backup = Path.Combine(work, "copy-backup");
        VmHostSafety.ReplaceWithBackup(destination, source, backup);
        Check(File.ReadAllText(destination) == "new" && File.ReadAllText(backup) == "candidate");
        Reject(() => VmHostSafety.ReplaceWithBackup(destination, source, backup));
        Check(File.ReadAllText(destination) == "new");
    }
    internal static Task Leases(string work)
    {
        string root = Path.Combine(work, "lease-root");
        Directory.CreateDirectory(root);
        string one = Path.Combine(root, "clone1"), two = Path.Combine(root, "clone2");
        using (VmHostSafety.AcquireVaultLease(root))
            Reject(() => VmHostSafety.AcquireVaultLease(root));
        using (VmHostSafety.AcquireVaultLease(root, one))
        {
            Reject(() => VmHostSafety.AcquireVaultLease(root));
            Reject(() => VmHostSafety.AcquireVaultLease(root, one));
            using var second = VmHostSafety.AcquireVaultLease(root, two);
        }
        using var exclusive = VmHostSafety.AcquireVaultLease(root);
        return Task.CompletedTask;
    }
    internal static Task ProtectedPrimaryMutation(string work)
    {
        string root = Path.Combine(work, "primary-mutation");
        string instances = Path.Combine(root, "instances");
        Directory.CreateDirectory(instances);
        string clone = Path.Combine(instances, "clone.qcow2");
        using (VmHostSafety.AcquirePrimaryMutationLease(root))
            Reject(() => VmHostSafety.AcquireVaultLease(root)); // clone creation cannot race the check
        using (VmHostSafety.AcquireVaultLease(root)) File.WriteAllText(clone, "fixture");
        Reject(() => VmHostSafety.AcquirePrimaryMutationLease(root));
        // Rejection releases the lease, allowing the explicit clone deletion afterwards.
        using (VmHostSafety.AcquireVaultLease(root)) File.Delete(clone);
        using var maintenance = VmHostSafety.AcquirePrimaryMutationLease(root);
        return Task.CompletedTask;
    }

    internal static Task RuntimeReservations(string work)
    {
        string root = Path.Combine(work, "runtime-reservations");
        Directory.CreateDirectory(root);
        string disk = Path.Combine(root, "primary.qcow2");
        VmRuntimeReservation pending;
        using (VmHostSafety.AcquireVaultLease(root))
            pending = VmRuntimeReservation.Create(root, null, disk);
        Reject(() => VmHostSafety.AcquireVaultLease(root)); // simulates crash before PID record
        Reject(() => VmRuntimeReservation.CheckBeforeUse(root, null, _ => true)); // pending never guessed away
        using var current = System.Diagnostics.Process.GetCurrentProcess();
        pending.RecordProcess(current);
        Reject(() => VmHostSafety.AcquireVaultLease(root)); // live recorded process, no kill
        Reject(() => VmRuntimeReservation.CheckBeforeUse(root, null, _ => false));
        // Fixture proves a recorded, conclusively gone process can clear a stale guard.
        VmRuntimeReservation.CheckBeforeUse(root, null, identity => identity.Pid == current.Id && identity.StartUtcTicks > 0);
        using (VmHostSafety.AcquireVaultLease(root))
        {
            var clean = VmRuntimeReservation.Create(root, null, disk);
            clean.RecordProcess(current);
            clean.ClearAfterConfirmedExit();
        }
        string clone1 = Path.Combine(root, "clone1.qcow2"), clone2 = Path.Combine(root, "clone2.qcow2");
        VmRuntimeReservation cloneGuard;
        using (VmHostSafety.AcquireVaultLease(root, clone1))
            cloneGuard = VmRuntimeReservation.Create(root, clone1, clone1);
        Reject(() => VmHostSafety.AcquireVaultLease(root));
        Reject(() => VmHostSafety.AcquireVaultLease(root, clone1));
        using (VmHostSafety.AcquireVaultLease(root, clone2)) { } // unrelated clones remain usable
        cloneGuard.ClearAfterConfirmedExit();
        using var final = VmHostSafety.AcquireVaultLease(root);
        return Task.CompletedTask;
    }

    internal static Task FleetOwnership(string work)
    {
        string root = Path.Combine(work, "fleet-readonly");
        Directory.CreateDirectory(root);
        string disk = Path.Combine(root, "primary.qcow2");
        // An unrelated local listener (such as an unused ADB port when
        // offline) is irrelevant to exact process ownership.
        using var unrelated = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, 0);
        unrelated.Start();
        Check(VmRuntimeReservation.ObserveFleet(root, null, false) == VmFleetOwnership.NotOwnedUnknown);
        Check(VmRuntimeReservation.ObserveFleet(root, null, true) == VmFleetOwnership.OwnedRunning);
        VmRuntimeReservation reservation;
        using (VmHostSafety.AcquireVaultLease(root))
            reservation = VmRuntimeReservation.Create(root, null, disk);
        Check(VmRuntimeReservation.ObserveFleet(root, null, false) == VmFleetOwnership.PendingOrUnverified);
        using var current = System.Diagnostics.Process.GetCurrentProcess();
        reservation.RecordProcess(current);
        Check(VmRuntimeReservation.ObserveFleet(root, null, false) == VmFleetOwnership.MatchingProcessNotOwned);
        Check(VmRuntimeReservation.ObserveFleet(root, null, false, _ => VmReservationProcessState.Gone) == VmFleetOwnership.StaleReservation);
        Check(VmRuntimeReservation.ObserveFleet(root, null, false, _ => VmReservationProcessState.Unknown) == VmFleetOwnership.PendingOrUnverified);
        // Observing a stale fixture does not delete or alter its reservation.
        Check(VmRuntimeReservation.ObserveFleet(root, null, false) == VmFleetOwnership.MatchingProcessNotOwned);
        reservation.ClearAfterConfirmedExit();
        Check(VmRuntimeReservation.ObserveFleet(root, null, false) == VmFleetOwnership.NotOwnedUnknown);
        var keys = new[] { "fleet_owned_running", "fleet_matching_not_owned", "fleet_reservation_unknown",
            "fleet_stale_reservation", "fleet_not_owned_unknown", "fleet_summary" };
        string previous = Localization.CurrentCode;
        try
        {
            foreach (string key in keys)
            {
                var translations = new HashSet<string>();
                foreach (var lang in Localization.SupportedLanguages.Where(x => x.Code != "auto"))
                {
                    Localization.Apply(lang.Code);
                    string value = Localization.T(key);
                    Check(value != key && translations.Add(value));
                    if (key == "fleet_summary") Check(string.Format(value, 12, 3, 9).Contains("12") &&
                        string.Format(value, 12, 3, 9).Contains("3") && string.Format(value, 12, 3, 9).Contains("9"));
                }
                Check(translations.Count == 10);
            }
        }
        finally { Localization.Apply(previous); }
        return Task.CompletedTask;
    }

    internal static async Task GracefulShutdown()
    {
        bool alive = true; int requests = 0;
        bool clean = await VmShutdownPolicy.WaitForGracefulExitAsync(_ => { requests++; return Task.CompletedTask; },
            _ => { alive = false; return Task.CompletedTask; }, () => alive, TimeSpan.FromSeconds(1));
        Check(clean && requests == 1 && !alive);
        alive = true;
        bool timedOut = await VmShutdownPolicy.WaitForGracefulExitAsync(_ => Task.CompletedTask,
            token => Task.Delay(Timeout.InfiniteTimeSpan, token), () => alive, TimeSpan.FromMilliseconds(30));
        Check(!timedOut && alive); // no automatic forced terminate
        bool stalled = await VmShutdownPolicy.WaitForGracefulExitAsync(token => Task.Delay(Timeout.InfiniteTimeSpan, token),
            _ => throw new Exception("wait should not be reached"), () => alive, TimeSpan.FromMilliseconds(30));
        Check(!stalled && alive);
    }

    internal static async Task VncWrites()
    {
        using var writer = new SemaphoreSlim(1, 1);
        using var output = new MemoryStream();
        await writer.WaitAsync();
        await RejectAsync(() => VmHostSafety.WriteVncMessageAsync(output, writer, new byte[] { 1 }, TimeSpan.FromMilliseconds(30)));
        Check(output.Length == 0 && writer.CurrentCount == 0); // timeout must not over-release another writer's lock
        writer.Release();
        await VmHostSafety.WriteVncMessageAsync(output, writer, new byte[] { 2, 3 }, TimeSpan.FromSeconds(1));
        Check(output.ToArray().SequenceEqual(new byte[] { 2, 3 }) && writer.CurrentCount == 1);
        using var hung = new HungWriteStream();
        await RejectAsync(() => VmHostSafety.WriteVncMessageAsync(hung, writer, new byte[] { 4 }, TimeSpan.FromMilliseconds(30)));
        Check(writer.CurrentCount == 1); // timed-out partial/socket write must release ownership
        using var cancelled = new CancellationTokenSource(); cancelled.Cancel();
        await RejectAsync(() => VmHostSafety.WriteVncMessageAsync(output, writer, new byte[] { 5 }, TimeSpan.FromSeconds(1), cancelled.Token));
        Check(writer.CurrentCount == 1);
    }

    private sealed class HungWriteStream : MemoryStream
    {
        public override async ValueTask WriteAsync(ReadOnlyMemory<byte> buffer, CancellationToken cancellationToken = default)
            => await Task.Delay(Timeout.InfiniteTimeSpan, cancellationToken);
    }

    internal static async Task LanHandoff(string work)
    {
        string token = new string('a', 32);
        Check(VmHostSafety.QueryTokenMatches("/?t=" + token, "t", token));
        Check(VmHostSafety.QueryTokenMatches("/upload?name=file.apk&t=" + token, "t", token));
        Check(VmHostSafety.QueryTokenMatches("/tap?token=" + token + "&x=3", "token", token));
        foreach (var target in new[] {
            "/t=" + token, "/?not=" + "t=" + token, "/?t=" + token + "extra",
            "/?t=" + token + "&t=" + token, "/?t=" + token + "&t", "/?t=" + token + "&T=" + token,
            "/?t=" + token + "#fragment", "/?t=" + token.ToUpperInvariant(), "/?t=" })
            Check(!VmHostSafety.QueryTokenMatches(target, "t", token));
        string root = Path.Combine(work, "handoff"); Directory.CreateDirectory(root);
        string dest = Path.Combine(root, "file.apk");
        using (var shortBody = new MemoryStream(new byte[] { 3 }))
            await RejectAsync(() => VmHostSafety.ReceiveHandoffFileAsync(shortBody, new byte[] { 1, 2 }, 4, 10, dest, default));
        Check(!File.Exists(dest) && Directory.GetFiles(root).Length == 0);
        using (var body = new MemoryStream(new byte[] { 3, 4 }))
            await VmHostSafety.ReceiveHandoffFileAsync(body, new byte[] { 1, 2 }, 4, 10, dest, default);
        Check(File.ReadAllBytes(dest).SequenceEqual(new byte[] { 1, 2, 3, 4 }));
        using (var duplicate = new MemoryStream(new byte[] { 7 }))
            await RejectAsync(() => VmHostSafety.ReceiveHandoffFileAsync(duplicate, new byte[] { 8 }, 2, 10, dest, default));
        Check(File.ReadAllBytes(dest).SequenceEqual(new byte[] { 1, 2, 3, 4 }) && Directory.GetFiles(root).Length == 1);
        string cancelledDest = Path.Combine(root, "cancelled.apk");
        using var cts = new CancellationTokenSource(); cts.Cancel();
        using (var cancelled = new MemoryStream(new byte[] { 3, 4 }))
            await RejectAsync(() => VmHostSafety.ReceiveHandoffFileAsync(cancelled, new byte[] { 1, 2 }, 4, 10, cancelledDest, cts.Token));
        Check(!File.Exists(cancelledDest) && Directory.GetFiles(root).Length == 1);
        using var tooLarge = new MemoryStream(new byte[] { 1 });
        await RejectAsync(() => VmHostSafety.ReceiveHandoffFileAsync(tooLarge, ReadOnlyMemory<byte>.Empty, 11, 10, cancelledDest, default));
        Check(!File.Exists(cancelledDest));
    }

    internal static Task Inputs()
    {
        Reject(() => VmHostSafety.ValidateLoopbackPorts(5557, 5557, 4447, false));
        Reject(() => VmHostSafety.ValidateLoopbackPorts(0, 5907, 4447, false));
        VmHostSafety.ValidateLoopbackPorts(5557, 5907, 4447, false);
        // A strict-offline startup must not probe or reserve its unused
        // ADB/monitor ports, even if an unrelated local service owns them.
        using var adbFixture = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, 0);
        using var monitorFixture = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, 0);
        adbFixture.Start(); monitorFixture.Start();
        int adbPort = ((System.Net.IPEndPoint)adbFixture.LocalEndpoint).Port;
        int monitorPort = ((System.Net.IPEndPoint)monitorFixture.LocalEndpoint).Port;
        int freeVnc = 0;
        for (int candidate = 5900; candidate <= 5999; candidate++)
        {
            if (candidate == adbPort || candidate == monitorPort) continue;
            using var probe = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, candidate);
            try { probe.Start(); freeVnc = candidate; break; }
            catch (System.Net.Sockets.SocketException) { }
        }
        Check(freeVnc != 0);
        VmHostSafety.ValidateLoopbackPorts(adbPort, freeVnc, monitorPort, true, checkAdbAvailability: false);
        Reject(() => VmHostSafety.ValidateLoopbackPorts(adbPort, freeVnc, monitorPort, true, checkAdbAvailability: true));
        Check(VmHostSafety.NormalizeLoopbackPorts(4447, 5907, 4447) == (4447, 5907, 4448));
        Check(VmHostSafety.NormalizeLoopbackPorts(5907, 5907, 5557) == (5557, 5907, 4447));
        Check(VmHostSafety.NormalizeLoopbackPorts(0, 0, 0) == (5557, 5907, 4447));
        Check(VmHostSafety.NormalizeLoopbackPorts(12345, 5999, 23456) == (12345, 5999, 23456));
        foreach (var name in new[] { "../name", "a/b", "a\\b", "CON.txt", "a.", "" }) Check(!VmHostSafety.IsSafeSharedName(name));
        Check(VmHostSafety.IsSafeSharedName("real file.pdf"));
        return Task.CompletedTask;
    }
    internal static Task Framebuffer()
    {
        Check(VmHostSafety.FramebufferByteCount(1920, 1080) == 1920 * 1080 * 4);
        Reject(() => VmHostSafety.FramebufferByteCount(65535, 65535));
        Check(VmHostSafety.RectangleFits(0, 0, 100, 100, 100, 100));
        Check(!VmHostSafety.RectangleFits(90, 90, 20, 20, 100, 100));
        return Task.CompletedTask;
    }
    private sealed class ImageHandler(Func<HttpResponseMessage> response) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            return Task.FromResult(response());
        }
    }
    internal static async Task ImageDownload(string work)
    {
        const string url = "https://example.invalid/system.iso";
        byte[] content = [1, 2, 3, 4, 5];
        string digest = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(content));
        string path = Path.Combine(work, "test-system.iso");
        await File.WriteAllTextAsync(path, "old");
        HttpClient Make(byte[] data, string type = "application/octet-stream") =>
            new(new ImageHandler(() =>
            {
                var response = new HttpResponseMessage(System.Net.HttpStatusCode.OK) { Content = new ByteArrayContent(data) };
                response.Content.Headers.ContentType = new System.Net.Http.Headers.MediaTypeHeaderValue(type);
                return response;
            }));
        using (var client = Make(content, "text/html"))
            await RejectAsync(() => VmImageDownload.FetchAsync(client, url, path, digest, null));
        using (var client = Make([]))
            await RejectAsync(() => VmImageDownload.FetchAsync(client, url, path, digest, null));
        using (var client = Make(content))
            await RejectAsync(() => VmImageDownload.FetchAsync(client, url, path, new string('0', 64), null));
        using (var client = Make(content))
            await RejectAsync(() => VmImageDownload.FetchAsync(client, url, path, digest, null, new CancellationToken(true)));
        Check(File.ReadAllText(path) == "old");
        Check(!Directory.EnumerateFiles(work, ".test-system.iso-*.partial").Any());
        using (var client = Make(content))
            await VmImageDownload.FetchAsync(client, url, path, digest, null);
        Check(File.ReadAllBytes(path).SequenceEqual(content));
    }
    internal static async Task VncPassword()
    {
        string password = VmHostSafety.NewVncPassword();
        Check(password.Length == 8);
        using var rejected = new VncAuthenticationFixture();
        await RejectAsync(() => VmHostSafety.AuthenticateVncAsync(rejected, new byte[] { 1 }, password, CancellationToken.None));
        Check(rejected.Sent.Length == 0);
        using var accepted = new VncAuthenticationFixture();
        await VmHostSafety.AuthenticateVncAsync(accepted, new byte[] { 1, 2 }, "password", CancellationToken.None);
        // Independent OpenSSL DES-ECB fixture for RFB reversed-bit key.
        Check(Convert.ToHexString(accepted.Sent.ToArray()) == "02B866924125C8EEBB9DEBC1DB61C538E2");
        using var cancelled = new VncAuthenticationFixture();
        await RejectAsync(() => VmHostSafety.AuthenticateVncAsync(cancelled, new byte[] { 2 }, "password", new CancellationToken(true)));
    }

    private sealed class VncAuthenticationFixture : Stream
    {
        private readonly MemoryStream _challenge = new(Enumerable.Range(0, 16).Select(i => (byte)i).ToArray());
        internal readonly MemoryStream Sent = new();
        public override bool CanRead => true;
        public override bool CanWrite => true;
        public override bool CanSeek => false;
        public override long Length => throw new NotSupportedException();
        public override long Position { get => throw new NotSupportedException(); set => throw new NotSupportedException(); }
        public override void Flush() { }
        public override int Read(byte[] buffer, int offset, int count) => _challenge.Read(buffer, offset, count);
        public override void Write(byte[] buffer, int offset, int count) => Sent.Write(buffer, offset, count);
        public override ValueTask<int> ReadAsync(Memory<byte> buffer, CancellationToken ct = default) => _challenge.ReadAsync(buffer, ct);
        public override ValueTask WriteAsync(ReadOnlyMemory<byte> buffer, CancellationToken ct = default) => Sent.WriteAsync(buffer, ct);
        public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();
        public override void SetLength(long value) => throw new NotSupportedException();
        protected override void Dispose(bool disposing) { if (disposing) { Sent.Dispose(); _challenge.Dispose(); } base.Dispose(disposing); }
    }

    internal static async Task Monitor()
    {
        // Loopback socket pairs are test fixtures only; the production client
        // receives the exact QEMU process's private stdin/stdout streams.
        static async Task Write(Stream stream, string text) => await stream.WriteAsync(System.Text.Encoding.UTF8.GetBytes(text));
        static async Task<long> ReadRequest(StreamReader reader, string execute, string? hmp = null)
        {
            using var doc = System.Text.Json.JsonDocument.Parse((await reader.ReadLineAsync())!);
            var request = doc.RootElement;
            Check(request.GetProperty("execute").GetString() == execute);
            if (hmp != null) Check(request.GetProperty("arguments").GetProperty("command-line").GetString() == hmp);
            return request.GetProperty("id").GetInt64();
        }
        static async Task Greet(Stream stream, StreamReader reader)
        {
            await Write(stream, "{\"QMP\":");
            await Write(stream, "{\"version\":{},\"capabilities\":[]}}\r\n");
            long id = await ReadRequest(reader, "qmp_capabilities");
            await Write(stream, "{\"return\":{},\"id\":" + id + "}\r\n");
        }
        using var listener = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, 0);
        listener.Start();
        int port = ((System.Net.IPEndPoint)listener.LocalEndpoint).Port;
        var monitor = new QemuMonitorClient();
        using var client = new System.Net.Sockets.TcpClient();
        await client.ConnectAsync(System.Net.IPAddress.Loopback, port);
        using var peer = await listener.AcceptTcpClientAsync();
        using var stream = peer.GetStream();
        using var reader = new StreamReader(stream, System.Text.Encoding.UTF8, leaveOpen: true);
        Task pump = monitor.AttachPipes(client.GetStream(), client.GetStream());
        var service = Task.Run(async () =>
        {
            await Greet(stream, reader);
            long id = await ReadRequest(reader, "query-vnc");
            await Write(stream, "{\"event\":\"VNC_CONNECTED\"}\n{\"return\":{\"enabled\":true,\"host\":\"127.0.0.1\",\"service\":\"5900\",\"auth\":\"vnc\",\"clients\":[{\"host\":\"127.0.0.1\",\"service\":\"51001\"}]},\"id\":" + id + "}\n");
            id = await ReadRequest(reader, "human-monitor-command", "info status");
            await Task.Delay(750);
            await Write(stream, "{\"return\":\"VM status: paused\\r\\n\",\"id\":" + id + "}\r\n");
            id = await ReadRequest(reader, "human-monitor-command", "stop");
            await Write(stream, "{\"error\":{\"class\":\"GenericError\",\"desc\":\"fixture\"},\"id\":" + id + "}\n");
            id = await ReadRequest(reader, "human-monitor-command", "cont");
            await Write(stream, "{\"return\":\"\",\"id\":" + (id + 1) + "}\n"); // wrong ID disables session
        });
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("stop")));
        await monitor.InitializeAsync(CancellationToken.None);
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("savevm telos-warm")));
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync(" loadvm telos-warm")));
        Check(!QemuMonitorClient.IsUnverifiedRamSnapshotCommand("delvm telos-warm"));
        Check(!QemuMonitorClient.IsUnverifiedRamSnapshotCommand("info snapshots"));
        await monitor.VerifyVncListenerAsync(5900, CancellationToken.None, 51001);
        Check(await monitor.GetPausedStateAsync() == true);
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("stop")));
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("cont")));
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("cont")));
        await service;
        monitor.EndSession();
        peer.Close();
        await pump.WaitAsync(TimeSpan.FromSeconds(2));
        using var valid = System.Text.Json.JsonDocument.Parse("{\"enabled\":true,\"host\":\"127.0.0.1\",\"service\":\"5900\",\"auth\":\"vnc\",\"clients\":[{\"host\":\"127.0.0.1\",\"service\":\"51001\"}]}");
        Check(QemuMonitorClient.IsExpectedVncListener(valid.RootElement, 5900));
        Check(!QemuMonitorClient.IsExpectedVncListener(valid.RootElement, 5901));
        Check(QemuMonitorClient.IsExpectedVncClient(valid.RootElement, 51001));
        Check(!QemuMonitorClient.IsExpectedVncClient(valid.RootElement, 51002));
        using var insecure = System.Text.Json.JsonDocument.Parse("{\"enabled\":true,\"host\":\"127.0.0.1\",\"service\":\"5900\",\"auth\":\"none\"}");
        Check(!QemuMonitorClient.IsExpectedVncListener(insecure.RootElement, 5900));
        Check(QemuMonitorClient.ParsePausedState("VM status: running") == false);
        Check(QemuMonitorClient.ParsePausedState("ERROR: paused") == null);
        Check(QemuMonitorClient.IsError(QemuMonitorClient.NormalizeReply("savevm test", "Device does not support snapshots")));
        Check(QemuMonitorClient.NormalizeReply("stop", "") == "OK");

        foreach (string outcome in new[] { "cancel", "timeout", "malformed" })
        {
            using var connection = new System.Net.Sockets.TcpClient();
            await connection.ConnectAsync(System.Net.IPAddress.Loopback, port);
            using var fake = await listener.AcceptTcpClientAsync();
            using var fixture = fake.GetStream();
            using var fixtureReader = new StreamReader(fixture, System.Text.Encoding.UTF8, leaveOpen: true);
            Task read = monitor.AttachPipes(connection.GetStream(), connection.GetStream());
            var started = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
            var stalled = Task.Run(async () =>
            {
                await Greet(fixture, fixtureReader);
                await ReadRequest(fixtureReader, "human-monitor-command", "info status");
                started.SetResult();
                if (outcome == "malformed") await Write(fixture, "{invalid json}\n");
            });
            await monitor.InitializeAsync(CancellationToken.None);
            var request = monitor.SendCommandAsync("info status", outcome == "timeout" ? 150 : 10_000);
            await started.Task.WaitAsync(TimeSpan.FromSeconds(2));
            if (outcome == "cancel")
            {
                var queued = monitor.SendCommandAsync("stop", 10_000);
                monitor.EndSession();
                Check(QemuMonitorClient.IsError(await queued));
            }
            Check(QemuMonitorClient.IsError(await request));
            Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("cont")));
            await stalled;
            monitor.EndSession();
            fake.Close();
            await read.WaitAsync(TimeSpan.FromSeconds(2));
        }
    }

    internal static Task QemuArgs()
    {
        Check(VmHostSafety.QemuQuotedPath("/path/a,b.iso") == "/path/a,,b.iso");
        Check(VmHostSafety.QemuQuotedPath("/path/a,b.rom", false) == "/path/a,b.rom");
        Reject(() => VmHostSafety.QemuQuotedPath("a\"b"));
        Reject(() => VmHostSafety.QemuQuotedPath("a\n-b"));
        Check(VmHostSafety.AcceleratorListed("Accelerators supported in QEMU binary:\nkvm\ntcg\n", "kvm"));
        Check(!VmHostSafety.AcceleratorListed("notkvm\ntcg\n", "kvm"));
        // Windows candidates carry options; `-accel help` lists bare names.
        Check(VmHostSafety.AcceleratorListed("Accelerators supported in QEMU binary:\r\nwhpx\r\ntcg\r\n", "whpx,kernel-irqchip=off"));
        Check(!VmHostSafety.AcceleratorListed("tcg\n", "whpx,kernel-irqchip=off"));
        Check(VmHostSafety.AdbShellQuote("a;b $(reboot)") == "'a;b $(reboot)'");
        Check(VmHostSafety.AdbShellQuote("it's") == "'it'\\''s'");
        string root = Path.GetFullPath(Path.Combine(Path.GetTempPath(), "fixture-disk-root"));
        string clone = Path.Combine(root, "instances", "clone.qcow2");
        string primary = Path.Combine(root, "images", "android-data.qcow2");
        Check(VmHostSafety.BackingMatches("../images/android-data.qcow2", clone, primary));
        Check(!VmHostSafety.BackingMatches("../images/other.qcow2", clone, primary));
        Check(!VmHostSafety.BackingMatches("json:{...}", clone, primary));
        return Task.CompletedTask;
    }
}
