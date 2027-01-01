using System.Buffers.Binary;
using System.IO.Compression;
using System.Net;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.Json;
using Telos.AndroidVm;

internal static class Program
{
    private static int passed;
    public static async Task Main(string[] args)
    {
        if (args.Length >= 2 && args[0] == "--host-probe-fixture")
        {
            await HostToolProbeTests.RunFixtureMain(args);
            return;
        }
        string work = Path.Combine(Path.GetTempPath(), $"telos-update-tests-{Guid.NewGuid():N}");
        Directory.CreateDirectory(work);
        try
        {
            await Run("published stable Android vs partial latest, separate desktop tags", TestReleaseSelection);
            await Run("independent host tag index survives unlimited Android releases", TestHostTagIndex);
            await Run("host tag index outage uses individually verified fallback refs", TestHostTagFallback);
            await Run("rate limit and offline errors are explicit", TestNetworkFailure);
            await Run("checksums exact basename and conflicting metadata", TestChecksums);
            await Run("bounded download, safe redirect, interruption cleanup", () => TestDownloads(work));
            await Run("host assembly version migration and no host downgrades", TestHostVersion);
            await Run("v2/v3 actual signed-content verification with synthetic fixture", () => TestSignedApks(work));
            await Run("wrong signer, ABI, package, tag and tampered data rejected", () => TestRejectBadApks(work));
            await Run("failed verified promotion and no unverified legacy fallback", () => TestCacheRejects(work));
            await Run("no guest downgrades or incompatible ABIs/SDKs", TestGuestDecisions);
            await Run("install failure and post-install version mismatch do not report success", TestGuestFailures);
            await Run("checked first install and update preserve HOME choice", TestGuestSuccess);
            await Run("vault secrets created privately and empty encryption rejected", () => HostSafetyTests.Secrets(work));
            await Run("atomic copy preserves existing data on failure", () => HostSafetyTests.AtomicCopy(work));
            await Run("exclusive primary and concurrent distinct clone leases", () => HostSafetyTests.Leases(work));
            await Run("primary mutation excludes clone creation and refuses existing thin clones", () => HostSafetyTests.ProtectedPrimaryMutation(work));
            await Run("persistent vault runtime reservations block uncertain/orphaned sessions", () => HostSafetyTests.RuntimeReservations(work));
            await Run("graceful stop is bounded and does not kill on timeout", HostSafetyTests.GracefulShutdown);
            await Run("Fleet exact ownership, unrelated sockets, read-only stale reservation and all host locale labels", () => HostSafetyTests.FleetOwnership(work));
            await Run("VNC writes never silently succeed on lock/socket timeout or cancellation", HostSafetyTests.VncWrites);
            await Run("LAN pairing exact opaque query tokens and complete bounded non-overwriting uploads", () => HostSafetyTests.LanHandoff(work));
            await Run("LAN guest-bound session expiry, offline revocation and local bind", LanSessionTests.SessionLifetime);
            await Run("LAN bounded HTTP request and explicitly reviewable payloads", LanSessionTests.RequestSafety);
            await Run("LAN localization covers every host language and safe browser encoding", LanSessionTests.Localizations);
            await Run("addon digest metadata and actual APK install confirmation", HostSafetyTests.AddonMetadata);
            await Run("invalid loopback ports and unsafe shared names rejected", HostSafetyTests.Inputs);
            await Run("invalid framebuffer and rectangles rejected", HostSafetyTests.Framebuffer);
            await Run("system image downloader rejects HTML, wrong digest, empty and canceled content", () => HostSafetyTests.ImageDownload(work));
            await Run("QMP process pipe validates replies, errors, IDs and session cancellation", HostSafetyTests.Monitor);
            await Run("VNC password authentication refuses None and matches independent DES vector", HostSafetyTests.VncPassword);
            await Run("QEMU literal path escaping and actual accelerator list matching", HostSafetyTests.QemuArgs);
            await Run("bounded host help probes drain both pipes, check exit and terminate only owned fixture", () => HostToolProbeTests.ProcessFixtures(work));
            await Run("exact QEMU device and property tokens, truthful embedded 2D selection", HostToolProbeTests.HelpAndGraphics);
            await Run("graphics capability and configured-device text covers all desktop languages", HostToolProbeTests.LocalizationCoverage);
            await Run("QEMU network modes, legacy choices, ADB and physical USB boundaries", GuestNetworkPolicyTests.Modes);
            await Run("Guest network active versus pending start policy", GuestNetworkPolicyTests.ActiveVsPending);
            await Run("guest network messages cover all desktop languages and formats", GuestNetworkPolicyTests.LocalizedMessages);
            await Run("physical key release ownership and focus/session loss", VncInputPolicyTests.PhysicalKeys);
            await Run("RFB Unicode scalars, controls and CRLF mapping", VncInputPolicyTests.TextScalars);
            await Run("explicit versioned sharing consent, clipboard and redacted notification caps", DataSharingTests.ConsentAndText);
            await Run("automatic file bridge caps, cancellation and synthetic non-overwriting ADB transfers", () => DataSharingTests.Bridge(work));
            await Run("all ten host languages contain the complete data-sharing consent vocabulary", DataSharingTests.LocalizationCoverage);
            if (args.Length != 0)
                await Run("real official public x86 APK; offline verified cache fallback", () => TestOfficialCache(work, args[0]));
            Console.WriteLine($"{passed} host update regression groups passed; no Android installation or emulator used.");
        }
        finally { Directory.Delete(work, recursive: true); }
    }

    private static async Task Run(string name, Func<Task> test)
    {
        await test();
        ++passed;
        Console.WriteLine($"PASS {name}");
    }

    private static void Assert(bool value, string message = "Assertion failed.")
    { if (!value) throw new Exception(message); }

    private static async Task Reject(Func<Task> test)
    {
        try { await test(); }
        catch (Exception ex) when (ex is IOException or InvalidDataException or InvalidOperationException or HttpRequestException or
            CryptographicException or TimeoutException or OperationCanceledException or FormatException) { return; }
        throw new Exception("Expected a verification failure.");
    }

    private static Task RejectSync(Action test) => Reject(() => { test(); return Task.CompletedTask; });

    private const string ZeroDigest = "0000000000000000000000000000000000000000000000000000000000000000";
    private const string OtherDigest = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    private sealed class MockHandler(Func<HttpRequestMessage, HttpResponseMessage> handler) : HttpMessageHandler
    {
        internal readonly List<Uri> Requests = [];
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            ct.ThrowIfCancellationRequested();
            Requests.Add(request.RequestUri!);
            Assert(request.Headers.Authorization == null && !request.Headers.Contains("Cookie"), "Credentials unexpectedly attached.");
            return Task.FromResult(handler(request));
        }
    }

    private static HttpResponseMessage Json(object value) =>
        new(HttpStatusCode.OK) { Content = new StringContent(JsonSerializer.Serialize(value), Encoding.UTF8, "application/json") };

    private static object Asset(string tag, string name, long size = 10, string? url = null, string? digest = ZeroDigest) =>
        new { name, size, browser_download_url = url ?? $"{TelosReleaseClient.WebRoot}/download/{tag}/{name}",
            digest = digest == null ? null : "sha256:" + digest };

    private static object Release(string tag, bool draft, bool pre, params object[] assets) =>
        new { tag_name = tag, draft, prerelease = pre, published_at = "2026-12-30T12:00:00Z", assets };

    private static object HostRef(string tag, string? commit = null, string type = "commit") =>
        new { @ref = "refs/tags/" + tag, @object = new { type, sha = commit ?? tag[^40..] } };

    private static async Task TestReleaseSelection()
    {
        const string latest = "v1.46.538", compatible = "v1.46.537",
            host = "desktop-v2.0.12-0123456789abcdef0123456789abcdef01234567";
        object armOnly = Release(latest, false, false, Asset(latest, "telos-arm64-v8a.apk"));
        var handler = new MockHandler(req => req.RequestUri!.AbsolutePath.EndsWith("/latest")
            ? Json(armOnly)
            : req.RequestUri.AbsolutePath.EndsWith("/matching-refs/tags/desktop-v")
                ? Json(new[] { HostRef(host) })
            : req.RequestUri.AbsolutePath.EndsWith("/releases/tags/" + host)
                ? Json(Release(host, false, true, Asset(host, "telos-android-vm-linux-x64-2.0.12.AppImage")))
            : Json(new[]
            {
                Release("v9.0.0", true, false, Asset("v9.0.0", "telos-x86_64.apk")),
                Release("v8.0.0", false, true, Asset("v8.0.0", "telos-x86_64.apk")),
                Release(host, false, true, Asset(host, "telos-android-vm-linux-x64-2.0.12.AppImage")),
                armOnly,
                Release(compatible, false, false, Asset(compatible, "telos-x86_64.apk")),
                Release("v1.46.536", false, false, Asset("v1.46.536", "telos-x86_64.apk", url: "https://example.invalid/a.apk")),
            }));
        using var http = new HttpClient(handler);
        var client = new TelosReleaseClient(http);
        var x86 = await client.FindAsync("x86_64", "linux-x64");
        Assert(x86.AndroidApk?.Tag == compatible && x86.NewestAndroid?.ToString() == "1.46.538");
        Assert(x86.Desktop?.Tag == host && x86.Desktop.Version == new Version(2, 0, 12));
        var arm = await client.FindAsync("arm64-v8a", null);
        Assert(arm.AndroidApk?.Tag == latest && arm.Desktop == null);
        Assert(handler.Requests.All(u => u.Host == "api.github.com"));

        // An arbitrary URL from otherwise plausible release JSON must not be used.
        var malicious = new MockHandler(_ => Json(Release("v1.0.1", false, false,
            Asset("v1.0.1", "telos-x86_64.apk", url: "https://example.invalid/apk"))));
        using var other = new HttpClient(malicious);
        // Return a valid empty array on list pages (separate handler).
        var malicious2 = new MockHandler(req => req.RequestUri!.AbsolutePath.EndsWith("/latest")
            ? Json(Release("v1.0.1", false, false, Asset("v1.0.1", "telos-x86_64.apk", url: "https://example.invalid/apk")))
            : Json(Array.Empty<object>()));
        using var other2 = new HttpClient(malicious2);
        Assert((await new TelosReleaseClient(other2).FindAsync("x86_64", null)).AndroidApk == null);
    }

    private static async Task TestHostTagIndex()
    {
        const string latest = "v1.46.2538", good = "desktop-v2.0.9-0123456789abcdef0123456789abcdef01234567",
            wrongArch = "desktop-v2.0.12-0123456789abcdef0123456789abcdef01234567",
            draft = "desktop-v2.0.11-0123456789abcdef0123456789abcdef01234567",
            missing = "desktop-v2.0.10-0123456789abcdef0123456789abcdef01234567",
            forged = "desktop-v2.0.20-0123456789abcdef0123456789abcdef01234567";
        var h = new MockHandler(req =>
        {
            string path = req.RequestUri!.AbsolutePath;
            if (path.EndsWith("/latest")) return Json(Release(latest, false, false, Asset(latest, "telos-x86_64.apk")));
            if (path.EndsWith("/matching-refs/tags/desktop-v"))
                return Json(new[] { HostRef(good), HostRef(missing), HostRef(forged, new string('a', 40)), HostRef(draft), HostRef(wrongArch) });
            if (path.EndsWith("/tags/" + wrongArch))
                return Json(Release(wrongArch, false, true, Asset(wrongArch, "telos-android-vm-win-arm64-2.0.12-setup.exe")));
            if (path.EndsWith("/tags/" + draft))
                return Json(Release(draft, true, true, Asset(draft, "telos-android-vm-linux-x64-2.0.11.AppImage")));
            if (path.EndsWith("/tags/" + missing)) return new HttpResponseMessage(HttpStatusCode.NotFound);
            if (path.EndsWith("/tags/" + good))
                return Json(Release(good, false, true, Asset(good, "telos-android-vm-linux-x64-2.0.9.AppImage")));
            throw new Exception("Host selection must neither query forged references nor scan Android release pages.");
        });
        using var http = new HttpClient(h);
        var selected = await new TelosReleaseClient(http).FindAsync("x86_64", "linux-x64");
        Assert(selected.AndroidApk?.Tag == latest && selected.Desktop?.Tag == good);
        Assert(selected.DesktopDiscoveryIncomplete); // mismatched source was rejected
        Assert(h.Requests.Count == 6);

        // A release response cannot change what exact host tag was requested.
        var mismatch = new MockHandler(req =>
        {
            string path = req.RequestUri!.AbsolutePath;
            if (path.EndsWith("/latest")) return Json(Release(latest, false, false, Asset(latest, "telos-x86_64.apk")));
            if (path.EndsWith("/matching-refs/tags/desktop-v")) return Json(new[] { HostRef(good) });
            if (path.EndsWith("/tags/" + good))
                return Json(Release(forged, false, true, Asset(forged, "telos-android-vm-linux-x64-2.0.20.AppImage")));
            return Json(Array.Empty<object>());
        });
        using var mh = new HttpClient(mismatch);
        selected = await new TelosReleaseClient(mh).FindAsync("x86_64", "linux-x64");
        Assert(selected.AndroidApk?.Tag == latest && selected.Desktop == null);
    }

    private static async Task TestHostTagFallback()
    {
        const string latest = "v1.46.2538", good = "desktop-v2.0.9-0123456789abcdef0123456789abcdef01234567",
            bad = "desktop-v2.0.10-0123456789abcdef0123456789abcdef01234567";
        var h = new MockHandler(req =>
        {
            string path = req.RequestUri!.AbsolutePath;
            if (path.EndsWith("/latest")) return Json(Release(latest, false, false, Asset(latest, "telos-x86_64.apk")));
            if (path.EndsWith("/matching-refs/tags/desktop-v")) return new HttpResponseMessage(HttpStatusCode.ServiceUnavailable);
            if (path.EndsWith("/ref/tags/" + good)) return Json(HostRef(good));
            if (path.EndsWith("/ref/tags/" + bad)) return Json(HostRef(bad, new string('f', 40)));
            return Json(new[]
            {
                Release(bad, false, true, Asset(bad, "telos-android-vm-linux-x64-2.0.10.AppImage")),
                Release(good, false, true, Asset(good, "telos-android-vm-linux-x64-2.0.9.AppImage"))
            });
        });
        using var http = new HttpClient(h);
        var selected = await new TelosReleaseClient(http).FindAsync("x86_64", "linux-x64");
        Assert(selected.AndroidApk?.Tag == latest && selected.Desktop?.Tag == good && selected.DesktopDiscoveryIncomplete);
        Assert(h.Requests.Any(u => u.AbsolutePath.EndsWith("/ref/tags/" + bad)));

        var rateLimited = new MockHandler(req => req.RequestUri!.AbsolutePath.EndsWith("/latest")
            ? Json(Release(latest, false, false, Asset(latest, "telos-x86_64.apk")))
            : new HttpResponseMessage((HttpStatusCode)429));
        using var rh = new HttpClient(rateLimited);
        selected = await new TelosReleaseClient(rh).FindAsync("x86_64", "linux-x64");
        Assert(selected.AndroidApk?.Tag == latest && selected.Desktop == null && selected.DesktopDiscoveryIncomplete);
    }

    private static async Task TestNetworkFailure()
    {
        var limited = new MockHandler(_ => new HttpResponseMessage((HttpStatusCode)429));
        using var h = new HttpClient(limited);
        try { _ = await new TelosReleaseClient(h).FindAsync("x86_64", null); throw new Exception("Expected 429."); }
        catch (HttpRequestException ex) { Assert((int?)ex.StatusCode == 429); }
        var offline = new MockHandler(_ => throw new HttpRequestException("network unavailable"));
        using var o = new HttpClient(offline);
        await Reject(() => new TelosReleaseClient(o).FindAsync("x86_64", null));
    }

    private static TelosReleaseAsset ApkAsset(string tag, byte[] payload, string? sums = null) =>
        new(Version.Parse(tag[1..]), tag, "telos-x86_64.apk",
            new Uri($"{TelosReleaseClient.WebRoot}/download/{tag}/telos-x86_64.apk"), payload.Length,
            Hex(SHA256.HashData(payload)), sums == null ? null : new Uri($"{TelosReleaseClient.WebRoot}/download/{tag}/SHA256SUMS.txt"));

    private static async Task TestChecksums()
    {
        const string tag = "v1.46.537";
        var exact = TelosReleaseClient.ParseChecksum($"{OtherDigest}  malicious-telos-x86_64.apk\r\n{ZeroDigest} *telos-x86_64.apk\n", "telos-x86_64.apk");
        Assert(exact == ZeroDigest);
        await RejectSync(() => _ = TelosReleaseClient.ParseChecksum(
            $"{ZeroDigest}  telos-x86_64.apk\n{OtherDigest}  ./telos-x86_64.apk\n", "telos-x86_64.apk"));
        var asset = ApkAsset(tag, [1, 2, 3], "present");
        var bad = new MockHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
            { Content = new StringContent($"{OtherDigest}  telos-x86_64.apk") });
        using var bh = new HttpClient(bad);
        await Reject(() => new TelosReleaseClient(bh).ResolveSha256Async(asset));
        var noSums = new MockHandler(_ => new HttpResponseMessage(HttpStatusCode.NotFound));
        using var nh = new HttpClient(noSums);
        Assert(await new TelosReleaseClient(nh).ResolveSha256Async(asset) == asset.Digest);
        await Reject(() => new TelosReleaseClient(nh).ResolveSha256Async(asset with { Digest = null }));
    }

    private sealed class InterruptedStream : Stream
    {
        private bool sent;
        public override bool CanRead => true;
        public override bool CanSeek => false;
        public override bool CanWrite => false;
        public override long Length => throw new NotSupportedException();
        public override long Position { get => throw new NotSupportedException(); set => throw new NotSupportedException(); }
        public override void Flush() => throw new NotSupportedException();
        public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();
        public override void SetLength(long value) => throw new NotSupportedException();
        public override void Write(byte[] buffer, int offset, int count) => throw new NotSupportedException();
        public override int Read(byte[] buffer, int offset, int count)
        {
            if (sent) throw new IOException("Synthetic interrupted response.");
            sent = true; buffer[offset] = 1; return 1;
        }
    }

    private static async Task TestDownloads(string root)
    {
        byte[] bytes = [1, 2, 3, 4, 5];
        var asset = ApkAsset("v1.46.537", bytes);
        string dest = Path.Combine(root, "download.partial");
        var ok = new MockHandler(req =>
        {
            if (req.RequestUri!.Host == "github.com")
            {
                var response = new HttpResponseMessage(HttpStatusCode.Redirect);
                response.Headers.Location = new Uri("https://release-assets.githubusercontent.com/asset?temporary=mock");
                return response;
            }
            return new HttpResponseMessage(HttpStatusCode.OK) { Content = new ByteArrayContent(bytes) };
        });
        using (var h = new HttpClient(ok))
        {
            await new TelosReleaseClient(h).DownloadToTemporaryAsync(asset, asset.Digest!, dest, null);
            Assert(File.ReadAllBytes(dest).SequenceEqual(bytes)); File.Delete(dest);
        }
        var evil = new MockHandler(_ =>
        {
            var response = new HttpResponseMessage(HttpStatusCode.Redirect);
            response.Headers.Location = new Uri("https://example.invalid/file");
            return response;
        });
        using (var h = new HttpClient(evil))
        {
            await Reject(() => new TelosReleaseClient(h).DownloadToTemporaryAsync(asset, asset.Digest!, dest, null));
            Assert(evil.Requests.Count == 1 && !File.Exists(dest));
        }
        var shortBody = new MockHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
            { Content = new ByteArrayContent([1, 2]) });
        using (var h = new HttpClient(shortBody))
            await Reject(() => new TelosReleaseClient(h).DownloadToTemporaryAsync(asset, asset.Digest!, dest, null));
        Assert(!File.Exists(dest));
        var interrupted = new MockHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
            { Content = new StreamContent(new InterruptedStream()) });
        using (var h = new HttpClient(interrupted))
            await Reject(() => new TelosReleaseClient(h).DownloadToTemporaryAsync(asset, asset.Digest!, dest, null));
        Assert(!File.Exists(dest));
    }

    private static Task TestHostVersion()
    {
        Assert(TelosReleaseVersion.IsDesktopUpdate(new Version(1, 46, 538), new Version(2, 0, 1)));
        Assert(!TelosReleaseVersion.IsDesktopUpdate(new Version(2, 0, 12), new Version(2, 0, 11)));
        Assert(!TelosReleaseVersion.TryParseAndroidTag("desktop-v2.0.1-0123456789abcdef0123456789abcdef01234567", out _));
        Assert(!TelosReleaseVersion.TryParseAndroidTag("v1.46.538-beta", out _));
        Assert(!TelosReleaseVersion.TryParseDesktopTag("desktop-v2.0.0-0123456789abcdef0123456789abcdef01234567", out _));
        Assert(!TelosReleaseVersion.TryParseDesktopTag("desktop-v2.0.65535-0123456789abcdef0123456789abcdef01234567", out _));
        return Task.CompletedTask;
    }

    // Independent synthetic signing fixture. It generates an ephemeral test
    // certificate and never reads the real release private key.
    private sealed class TestSigner : IDisposable
    {
        internal readonly RSA Key = RSA.Create(2048);
        internal readonly X509Certificate2 Cert;
        internal string Pin => Hex(SHA256.HashData(Cert.RawData));
        internal TestSigner()
        {
            var request = new CertificateRequest("CN=Telos temporary test fixture", Key, HashAlgorithmName.SHA256,
                RSASignaturePadding.Pkcs1);
            Cert = request.CreateSelfSigned(DateTimeOffset.UtcNow.AddDays(-1), DateTimeOffset.UtcNow.AddDays(1));
        }
        public void Dispose() { Cert.Dispose(); Key.Dispose(); }
    }

    private static string Hex(byte[] value) => Convert.ToHexString(value).ToLowerInvariant();
    private static byte[] Join(params byte[][] data) => data.SelectMany(x => x).ToArray();
    private static byte[] U32(uint n) { var b = new byte[4]; BinaryPrimitives.WriteUInt32LittleEndian(b, n); return b; }
    private static byte[] U64(ulong n) { var b = new byte[8]; BinaryPrimitives.WriteUInt64LittleEndian(b, n); return b; }
    private static byte[] U16(ushort n) { var b = new byte[2]; BinaryPrimitives.WriteUInt16LittleEndian(b, n); return b; }
    private static byte[] LP(byte[] data) => Join(U32((uint)data.Length), data);

    private static byte[] Manifest(string package, string version, uint versionCode)
    {
        string[] strings = ["manifest", "package", package, "http://schemas.android.com/apk/res/android",
            "versionName", version, "versionCode", "uses-sdk", "minSdkVersion"];
        var contents = new List<byte>(); var offsets = new List<byte[]>();
        foreach (var value in strings)
        {
            byte[] data = Encoding.UTF8.GetBytes(value);
            offsets.Add(U32((uint)contents.Count));
            contents.Add((byte)value.Length); contents.Add((byte)data.Length);
            contents.AddRange(data); contents.Add(0);
        }
        while (contents.Count % 4 != 0) contents.Add(0);
        byte[] offsetTable = Join(offsets.ToArray()); uint poolStart = (uint)(28 + offsetTable.Length);
        byte[] pool = Join(U16(1), U16(28), U32(poolStart + (uint)contents.Count), U32((uint)strings.Length),
            U32(0), U32(0x100), U32(poolStart), U32(0), offsetTable, contents.ToArray());
        byte[] Attr(uint ns, uint name, uint raw, byte type, uint value) => Join(U32(ns), U32(name), U32(raw),
            U16(8), [0, type], U32(value));
        byte[] Element(uint name, params byte[][] attrs)
        {
            byte[] payload = Join(U32(uint.MaxValue), U32(name), U16(20), U16(20), U16((ushort)attrs.Length),
                U16(0), U16(0), U16(0), Join(attrs));
            return Join(U16(0x102), U16(16), U32((uint)(16 + payload.Length)), U32(1), U32(uint.MaxValue), payload);
        }
        byte[] manifest = Element(0,
            Attr(uint.MaxValue, 1, 2, 3, 2), Attr(3, 4, 5, 3, 5), Attr(3, 6, uint.MaxValue, 0x10, versionCode));
        byte[] sdk = Element(7, Attr(3, 8, uint.MaxValue, 0x10, 26));
        byte[] chunks = Join(pool, manifest, sdk);
        return Join(U16(3), U16(8), U32((uint)(chunks.Length + 8)), chunks);
    }

    private static byte[] SignedApk(TestSigner signer, string package = TelosApkVerifier.PackageName,
        string version = "1.46.537", uint versionCode = 123, string abi = "x86_64",
        TestSigner? alternativeV3 = null, bool includeV3 = true)
    {
        using var ms = new MemoryStream();
        using (var zip = new ZipArchive(ms, ZipArchiveMode.Create, leaveOpen: true))
        {
            using (var entry = zip.CreateEntry("AndroidManifest.xml", CompressionLevel.NoCompression).Open())
                entry.Write(Manifest(package, version, versionCode));
            using (var entry = zip.CreateEntry($"lib/{abi}/fixture.so", CompressionLevel.NoCompression).Open())
                entry.Write([0x7f, 0x45, 0x4c, 0x46, 1, 2, 3, 4]);
        }
        byte[] unsigned = ms.ToArray();
        int eocdOffset = unsigned.Length - 22;
        Assert(BinaryPrimitives.ReadUInt32LittleEndian(unsigned.AsSpan(eocdOffset)) == 0x06054b50);
        int cdStart = (int)BinaryPrimitives.ReadUInt32LittleEndian(unsigned.AsSpan(eocdOffset + 16));
        byte[] before = unsigned[..cdStart], cd = unsigned[cdStart..eocdOffset], eocd = unsigned[eocdOffset..];
        var chunks = new List<byte[]>();
        foreach (byte[] section in new[] { before, cd, eocd })
            for (int i = 0; i < section.Length; i += 1024 * 1024)
            {
                byte[] chunk = section.AsSpan(i, Math.Min(1024 * 1024, section.Length - i)).ToArray();
                chunks.Add(SHA256.HashData(Join([0xa5], U32((uint)chunk.Length), chunk)));
            }
        byte[] digest = SHA256.HashData(Join([0x5a], U32((uint)chunks.Count), Join(chunks.ToArray())));
        byte[] Scheme(TestSigner key, bool v3)
        {
            byte[] record = LP(Join(U32(0x0103), LP(digest)));
            byte[] sdk = v3 ? Join(U32(24), U32(int.MaxValue)) : [];
            byte[] attrs = v3 ? [] : LP(Join(U32(0xbeeff00d), U32(3)));
            byte[] signedData = Join(LP(record), LP(LP(key.Cert.RawData)), sdk, LP(attrs), v3 ? [] : LP([]));
            byte[] signature = key.Key.SignData(signedData, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
            byte[] sigRecord = LP(Join(U32(0x0103), LP(signature)));
            byte[] signed = Join(LP(signedData), sdk, LP(sigRecord), LP(key.Key.ExportSubjectPublicKeyInfo()));
            byte[] value = LP(LP(signed));
            return Join(U64((ulong)value.Length + 4), U32(v3 ? 0xf05368c0 : 0x7109871a), value);
        }
        byte[] pairs = Join(Scheme(signer, false), includeV3 ? Scheme(alternativeV3 ?? signer, true) : []);
        ulong blockSize = (ulong)pairs.Length + 24;
        byte[] block = Join(U64(blockSize), pairs, U64(blockSize), "APK Sig Block 42"u8.ToArray());
        BinaryPrimitives.WriteUInt32LittleEndian(eocd.AsSpan(16), (uint)(cdStart + block.Length));
        return Join(before, block, cd, eocd);
    }

    private static string Write(string root, string name, byte[] bytes)
    {
        string path = Path.Combine(root, name);
        File.WriteAllBytes(path, bytes); return path;
    }

    private static Task TestSignedApks(string root)
    {
        using var cert = new TestSigner();
        byte[] bytes = SignedApk(cert);
        string file = Write(root, "synthetic.apk", bytes);
        var valid = TelosApkVerifier.Verify(file, "1.46.537", "x86_64", Hex(SHA256.HashData(bytes)), cert.Pin);
        Assert(valid.Version == "1.46.537" && valid.VersionCode == 123 && valid.MinSdk == 26 && valid.Abi == "x86_64");
        return Task.CompletedTask;
    }

    private static async Task TestRejectBadApks(string root)
    {
        using var signer = new TestSigner(); using var other = new TestSigner();
        byte[] bytes = SignedApk(signer);
        string path = Write(root, "signed.apk", bytes);
        await RejectSync(() => TelosApkVerifier.Verify(path, "1.46.538", "x86_64", null, signer.Pin));
        await RejectSync(() => TelosApkVerifier.Verify(path, "1.46.537", "arm64-v8a", null, signer.Pin));
        await RejectSync(() => TelosApkVerifier.Verify(path, "1.46.537", "x86_64", null, other.Pin));
        await RejectSync(() => TelosApkVerifier.Verify(path, "1.46.537", "x86_64", OtherDigest, signer.Pin));
        string wrongPackage = Write(root, "wrong-package.apk", SignedApk(signer, package: "com.example.other"));
        await RejectSync(() => TelosApkVerifier.Verify(wrongPackage, "1.46.537", "x86_64", null, signer.Pin));
        string otherV3 = Write(root, "different-v3.apk", SignedApk(signer, alternativeV3: other));
        await RejectSync(() => TelosApkVerifier.Verify(otherV3, "1.46.537", "x86_64", null, signer.Pin));
        string stripped = Write(root, "stripped.apk", SignedApk(signer, includeV3: false));
        await RejectSync(() => TelosApkVerifier.Verify(stripped, "1.46.537", "x86_64", null, signer.Pin));
        bytes[60] ^= 0x01;
        string tampered = Write(root, "tampered.apk", bytes);
        await RejectSync(() => TelosApkVerifier.Verify(tampered, "1.46.537", "x86_64", null, signer.Pin));
        string truncated = Write(root, "truncated.apk", bytes[..^10]);
        await RejectSync(() => TelosApkVerifier.Verify(truncated, "1.46.537", "x86_64", null, signer.Pin));
    }

    private static async Task TestCacheRejects(string root)
    {
        using var signer = new TestSigner();
        byte[] bytes = SignedApk(signer);
        string cacheRoot = Path.Combine(root, "cache-tests"); Directory.CreateDirectory(Path.Combine(cacheRoot, "updates"));
        File.WriteAllBytes(Path.Combine(cacheRoot, "updates", "telos-x86_64.apk"), bytes); // legacy cache: never trusted
        Assert(await TelosGuestApkCache.LastVerifiedAsync(cacheRoot, "x86_64", null) == null);
        var asset = ApkAsset("v1.46.537", bytes);
        var mock = new MockHandler(_ => new HttpResponseMessage(HttpStatusCode.OK) { Content = new ByteArrayContent(bytes) });
        using var http = new HttpClient(mock);
        await Reject(() => TelosGuestApkCache.GetVerifiedAsync(cacheRoot, "x86_64", asset, new TelosReleaseClient(http), null));
        Assert(TelosGuestApkCache.CachedCandidatePath(cacheRoot, "x86_64") == null);
        Assert(!Directory.EnumerateFiles(cacheRoot, "*.partial", SearchOption.AllDirectories).Any());
    }

    private static async Task TestOfficialCache(string root, string officialPath)
    {
        var identity = TelosApkVerifier.VerifyOfficial(officialPath, "1.46.526", "x86_64",
            "724131680177b562a4ccc3cda47e262b9f22bee207d41b6029204c9c94897cc5");
        Assert(identity.VersionCode == 2026121016 && identity.MinSdk == 26);
        string cacheRoot = Path.Combine(root, "real-verified");
        string dir = Path.Combine(cacheRoot, "updates", "verified-telos", "x86_64");
        Directory.CreateDirectory(dir);
        File.Copy(officialPath, Path.Combine(dir, $"v{identity.Version}-{identity.Sha256}.apk"));
        File.WriteAllBytes(Path.Combine(dir, $"v1.46.537-{OtherDigest}.apk"), [1, 2, 3]); // tampered newer candidate
        var logs = new List<string>();
        var fallback = await TelosGuestApkCache.LastVerifiedAsync(cacheRoot, "x86_64", logs.Add);
        Assert(fallback?.Identity == identity && logs.Any(l => l.Contains("rejected")));
        Assert(await TelosGuestApkCache.LastVerifiedAsync(cacheRoot, "arm64-v8a", null) == null);
    }

    private sealed class AdbMock
    {
        private readonly Queue<(string[] Args, GuestTelosInstaller.AdbResult Result)> expected = new();
        internal void Expect(string[] arguments, string stdout, int code = 0, string stderr = "") =>
            expected.Enqueue((arguments, new GuestTelosInstaller.AdbResult(code, stdout, stderr)));
        internal void Probe(string? installed = null, long code = 0, string abi = "x86_64", int sdk = 34)
        {
            Expect(["shell", "getprop", "ro.product.cpu.abi"], abi + "\n");
            Expect(["shell", "getprop", "ro.build.version.sdk"], sdk + "\n");
            if (abi == "x86_64" && sdk >= 24) ReadPackage(installed, code);
        }
        internal void ReadPackage(string? installed, long code)
        {
            Expect(["shell", "pm", "list", "packages", "--user", "0", TelosApkVerifier.PackageName],
                installed == null ? "" : $"package:{TelosApkVerifier.PackageName}\n");
            if (installed != null) Expect(["shell", "dumpsys", "package", TelosApkVerifier.PackageName],
                $"  versionCode={code} minSdk=26 targetSdk=36\r\n  versionName={installed}\r\n");
        }
        internal Task<GuestTelosInstaller.AdbResult> Run(IReadOnlyList<string> args, TimeSpan timeout, CancellationToken ct)
        {
            Assert(expected.Count > 0, $"Unexpected ADB call: {string.Join(' ', args)}");
            var item = expected.Dequeue(); Assert(item.Args.SequenceEqual(args), "Unexpected ADB arguments.");
            return Task.FromResult(item.Result);
        }
        internal void Done() => Assert(expected.Count == 0, "Not all expected ADB operations were called.");
    }

    private static TelosApkVerifier.Identity Offered => new("1.46.537", 123, 26, null, "x86_64", ZeroDigest, 12);
    private static async Task TestGuestDecisions()
    {
        var newer = new AdbMock(); newer.Probe("1.46.538", 124);
        Assert(!(await GuestTelosInstaller.InstallVerifiedAsync(newer.Run, "x86_64", "fixture.apk", Offered, null)).InstalledNow);
        newer.Done();
        var same = new AdbMock(); same.Probe("1.46.537", 123);
        Assert(!(await GuestTelosInstaller.InstallVerifiedAsync(same.Run, "x86_64", "fixture.apk", Offered, null)).InstalledNow);
        same.Done();
        var disagreement = new AdbMock(); disagreement.Probe("1.46.536", 124);
        await Reject(() => GuestTelosInstaller.InstallVerifiedAsync(disagreement.Run, "x86_64", "fixture.apk", Offered, null));
        disagreement.Done();
        var wrongAbi = new AdbMock(); wrongAbi.Probe(abi: "arm64-v8a");
        await Reject(() => GuestTelosInstaller.InstallVerifiedAsync(wrongAbi.Run, "x86_64", "fixture.apk", Offered, null));
        wrongAbi.Done();
        var sdk = new AdbMock(); sdk.Probe(sdk: 24);
        await Reject(() => GuestTelosInstaller.InstallVerifiedAsync(sdk.Run, "x86_64", "fixture.apk", Offered, null));
        sdk.Done();
    }

    private static async Task TestGuestFailures()
    {
        var fail = new AdbMock(); fail.Probe("1.46.536", 122);
        fail.Expect(["install", "-r", "fixture.apk"], "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]", 1);
        await Reject(() => GuestTelosInstaller.InstallVerifiedAsync(fail.Run, "x86_64", "fixture.apk", Offered, null));
        fail.Done();
        var mismatch = new AdbMock(); mismatch.Probe("1.46.536", 122);
        mismatch.Expect(["install", "-r", "fixture.apk"], "Success\n");
        mismatch.ReadPackage("1.46.536", 122);
        await Reject(() => GuestTelosInstaller.InstallVerifiedAsync(mismatch.Run, "x86_64", "fixture.apk", Offered, null));
        mismatch.Done();
    }

    private static async Task TestGuestSuccess()
    {
        var first = new AdbMock(); first.Probe();
        first.Expect(["install", "-r", "fixture.apk"], "Performing Streamed Install\nSuccess\n");
        first.ReadPackage("1.46.537", 123);
        first.Expect(["shell", "cmd", "package", "set-home-activity",
            TelosApkVerifier.PackageName + "/de.mm20.launcher2.ui.launcher.LauncherActivity"], "Success");
        first.Expect(["shell", "input", "keyevent", "3"], "");
        Assert((await GuestTelosInstaller.InstallVerifiedAsync(first.Run, "x86_64", "fixture.apk", Offered, null)).InstalledNow);
        first.Done();
        var update = new AdbMock(); update.Probe("1.46.536", 122);
        update.Expect(["install", "-r", "fixture.apk"], "Success\n");
        update.ReadPackage("1.46.537", 123);
        Assert((await GuestTelosInstaller.InstallVerifiedAsync(update.Run, "x86_64", "fixture.apk", Offered, null)).InstalledNow);
        update.Done(); // no default launcher change on update
    }
}
