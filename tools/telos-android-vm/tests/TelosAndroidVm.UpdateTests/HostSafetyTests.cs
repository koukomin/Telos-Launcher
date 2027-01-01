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
    internal static Task Inputs()
    {
        Reject(() => VmHostSafety.ValidateLoopbackPorts(5557, 5557, 4447, false));
        Reject(() => VmHostSafety.ValidateLoopbackPorts(0, 5907, 4447, false));
        VmHostSafety.ValidateLoopbackPorts(5557, 5907, 4447, false);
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
}
