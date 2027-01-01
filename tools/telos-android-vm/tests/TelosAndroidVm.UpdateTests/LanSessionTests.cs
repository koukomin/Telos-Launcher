using System.Net;
using System.Net.Sockets;
using System.Text;
using Telos.AndroidVm;

internal static class LanSessionTests
{
    private static void Assert(bool value, string message)
    { if (!value) throw new Exception(message); }

    internal static async Task SessionLifetime()
    {
        Assert(LanSessionSafety.SelectAddress(false).Equals(IPAddress.Loopback), "Local default must not bind LAN.");
        Assert(LanSessionSafety.IsPrivateLanAddress(IPAddress.Parse("192.168.3.2")), "Private LAN rejected.");
        Assert(!LanSessionSafety.IsPrivateLanAddress(IPAddress.Parse("8.8.8.8")), "Public interface accepted.");
        Assert(!LanSessionSafety.IsPrivateLanAddress(IPAddress.Any), "Wildcard accepted.");
        bool current = true;
        using var vm = new CancellationTokenSource();
        var lease = new LanGuestLease(5556, vm.Token, () => current);
        var listener = new TcpListener(IPAddress.Loopback, 0);
        listener.Start();
        int port = ((IPEndPoint)listener.LocalEndpoint).Port;
        using var session = new LanSessionSafety(listener, lease, TimeSpan.FromMilliseconds(100));
        Assert(session.IsRunning && session.Port == 5556, "Lease not started or wrong guest port.");
        await Task.Delay(250);
        Assert(!session.IsRunning && session.Token.IsCancellationRequested, "Pairing did not expire.");
        using var client = new TcpClient();
        bool refused = false;
        try { await client.ConnectAsync(IPAddress.Loopback, port); }
        catch (SocketException) { refused = true; }
        Assert(refused, "Expired listener still accepts connections.");

        listener = new TcpListener(IPAddress.Loopback, 0); listener.Start();
        using var offline = new LanSessionSafety(listener, lease);
        int probes = 0;
        await offline.MonitorAsync(_ => { ++probes; return Task.FromResult(false); }, TimeSpan.FromMilliseconds(10));
        Assert(!offline.IsRunning && probes == 1, "ADB loss did not revoke the lease.");
        listener = new TcpListener(IPAddress.Loopback, 0); listener.Start();
        using var stopped = new LanSessionSafety(listener, lease);
        current = false;
        try { stopped.EnsureReady(); throw new Exception("Stale guest accepted."); }
        catch (OperationCanceledException) { }
        Assert(!stopped.IsRunning && stopped.Token.IsCancellationRequested, "Changed VM did not revoke lease.");

        current = true;
        listener = new TcpListener(IPAddress.Loopback, 0); listener.Start();
        using var cancelled = new LanSessionSafety(listener, lease);
        vm.Cancel();
        Assert(!cancelled.IsRunning && cancelled.Token.IsCancellationRequested, "VM stop did not cancel listener.");
    }

    internal static async Task RequestSafety()
    {
        var request = new MemoryStream(Encoding.ASCII.GetBytes("POST /tap?token=abc&x=3&y=4 HTTP/1.1\r\nHost: localhost\r\nContent-Length: 0\r\n\r\n"));
        Assert(await LanSessionSafety.ReadEmptyBodyRequestAsync(request, default) is { Method: "POST" }, "Valid empty POST rejected.");
        foreach (var bad in new[]
        {
            "POST /tap HTTP/1.1\r\nContent-Length: 1\r\n\r\nX",
            "POST /tap HTTP/1.1\r\nContent-Length: 0\r\nContent-Length: 0\r\n\r\n",
            "POST /tap HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n",
            "GET / HTTP/1.1\r\n\r\nGET /",
            "GET / HTTP/1.1\r\nX: " + new string('a', 8192),
        })
            Assert(await LanSessionSafety.ReadEmptyBodyRequestAsync(new MemoryStream(Encoding.ASCII.GetBytes(bad)), default) == null,
                "Ambiguous or oversized request accepted.");
        Assert(!LanSessionSafety.TryParseQuery("/tap?x=3&x=4", out _), "Duplicate coordinate accepted.");
        Assert(LanSessionSafety.TryParseQuery("/tap?x=3&y=4", out var args) && args["x"] == "3", "Valid query rejected.");
        Assert(LanSessionSafety.TryWebUri("https://example.org/path", out _), "Bounded HTTPS URL rejected.");
        Assert(!LanSessionSafety.TryWebUri("file:///etc/passwd", out _), "Local URL accepted.");
        Assert(!LanSessionSafety.TryWebUri("https://trusted.example@unexpected.example", out _), "Userinfo URL accepted.");
        Assert(!LanSessionSafety.TryWebUri("https://example.org/" + new string('x', 2048), out _), "Oversized URL accepted.");
        Assert(LanSessionSafety.TryGuestText("hello world", out var text) && text == "hello%sworld", "Text encoding failed.");
        Assert(!LanSessionSafety.TryGuestText("already%sencoded", out _), "Ambiguous Android input accepted.");
        Assert(!LanSessionSafety.TryGuestText("line\nbreak", out _), "Invisible transformation accepted.");
    }

    internal static Task Localizations()
    {
        var supported = Localization.SupportedLanguages.Where(x => x.Code != "auto").Select(x => x.Code).ToHashSet();
        Assert(supported.SetEquals(LanLocalization.Languages), "LAN localization languages differ from host UI languages.");
        Assert(LanLocalization.Keys.Count() == 77, "Expected all LAN UI and browser keys.");
        foreach (var language in LanLocalization.Languages)
        {
            Localization.Apply(language);
            Assert(Localization.CurrentCode == language, "Host language did not resolve.");
            foreach (var key in LanLocalization.Keys)
            {
                var value = LanLocalization.Get(language, key);
                Assert(!string.IsNullOrWhiteSpace(value) && value != key, "Missing translation.");
                Assert(Localization.T(key) == value, "Host localization did not use selected language.");
                Assert(WebUtility.HtmlDecode(LanLocalization.Html(language, key)) == value, "HTML encoding round trip failed.");
                var js = LanLocalization.Js(language, key);
                Assert(System.Text.Json.JsonSerializer.Deserialize<string>(js) == value &&
                    !js.Contains('<') && !js.Contains('>') && !js.Contains('&'), "Unsafe JavaScript string encoding.");
            }
        }
        Assert(LanLocalization.LanguageCode("<script>") == "en", "HTML language injection allowed.");
        Localization.Apply("en");
        return Task.CompletedTask;
    }
}
