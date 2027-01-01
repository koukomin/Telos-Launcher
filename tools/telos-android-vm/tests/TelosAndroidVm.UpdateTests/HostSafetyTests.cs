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
    internal static async Task Monitor()
    {
        static async Task Write(System.Net.Sockets.NetworkStream stream, string text) =>
            await stream.WriteAsync(System.Text.Encoding.ASCII.GetBytes(text));
        using var listener = new System.Net.Sockets.TcpListener(System.Net.IPAddress.Loopback, 0);
        listener.Start();
        int port = ((System.Net.IPEndPoint)listener.LocalEndpoint).Port;
        var monitor = new QemuMonitorClient { Port = port };
        var service = Task.Run(async () =>
        {
            using var peer = await listener.AcceptTcpClientAsync();
            using var stream = peer.GetStream();
            await Write(stream, "QEMU monitor fixture\r\n(qe");
            // Fragmentation and a response taking longer than the old 450ms wait.
            await Write(stream, "mu) ");
            using var reader = new StreamReader(stream, System.Text.Encoding.ASCII, leaveOpen: true);
            Check(await reader.ReadLineAsync() == "info status");
            await Task.Delay(750);
            await Write(stream, "info status\r\nVM status: paused\r\n(qemu) ");
        });
        Check(await monitor.GetPausedStateAsync() == true);
        await service;
        Check(QemuMonitorClient.ParsePausedState("VM status: running") == false);
        Check(QemuMonitorClient.ParsePausedState("ERROR: paused") == null);
        Check(QemuMonitorClient.IsError(QemuMonitorClient.NormalizeReply("savevm test", "savevm test\r\nDevice does not support snapshots\r\n(qemu) ")));
        Check(QemuMonitorClient.NormalizeReply("stop", "stop\r\n(qemu) ") == "OK");

        var started = new TaskCompletionSource(TaskCreationOptions.RunContinuationsAsynchronously);
        var stalled = Task.Run(async () =>
        {
            using var peer = await listener.AcceptTcpClientAsync();
            using var stream = peer.GetStream();
            await Write(stream, "(qemu) ");
            using var reader = new StreamReader(stream, System.Text.Encoding.ASCII, leaveOpen: true);
            Check(await reader.ReadLineAsync() == "info status");
            started.SetResult();
            await Task.Delay(1000);
        });
        var request = monitor.SendCommandAsync("info status", 10_000);
        await started.Task.WaitAsync(TimeSpan.FromSeconds(2));
        var queued = monitor.SendCommandAsync("stop", 10_000);
        monitor.EndSession();
        Check(QemuMonitorClient.IsError(await request));
        Check(QemuMonitorClient.IsError(await queued));
        Check(QemuMonitorClient.IsError(await monitor.SendCommandAsync("cont")));
        await stalled;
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
