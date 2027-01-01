using Telos.AndroidVm;
internal static class DataSharingTests
{
    static void Check(bool value) { if (!value) throw new Exception("Sharing fixture assertion failed."); }
    static async Task Reject(Func<Task> action)
    {
        try { await action(); }
        catch (Exception ex) when (ex is IOException or InvalidOperationException or InvalidDataException or OperationCanceledException) { return; }
        throw new Exception("Expected sharing rejection.");
    }
    internal static Task ConsentAndText()
    {
        Check(!VmDataSharingPolicy.Confirmed(0, false, null));
        Check(!VmDataSharingPolicy.Confirmed(0, true, null));
        Check(!VmDataSharingPolicy.Confirmed(0, true, true));
        Check(VmDataSharingPolicy.NeedsReview(0, true, null));
        Check(!VmDataSharingPolicy.Confirmed(1, true, false));
        Check(!VmDataSharingPolicy.Confirmed(1, false, true));
        Check(VmDataSharingPolicy.Confirmed(1, true, true));
        Check(!VmDataSharingPolicy.Confirmed(2, true, true));
        Check(!VmDataSharingPolicy.Automatic(1, true, true, true));
        Check(VmDataSharingPolicy.Automatic(1, true, true, false));
        Check(!VmDataSharingPolicy.ShouldDecodeClipboard(32, false));
        Check(!VmDataSharingPolicy.ShouldDecodeClipboard(4097, true));
        Check(VmDataSharingPolicy.ShouldDecodeClipboard(4096, true));
        Check(VmDataSharingPolicy.AcceptClipboard("κείμενο"));
        Check(!VmDataSharingPolicy.AcceptClipboard(new string('α', 4096)));
        Check(!VmDataSharingPolicy.AcceptClipboard("a\0b"));
        Check(VmDataSharingPolicy.PrepareTypedText("a b") == "a%sb");
        Check(VmDataSharingPolicy.PrepareTypedText("a\nb") == null);
        Check(VmDataSharingPolicy.PrepareTypedText("a%s") == null);
        Check(VmDataSharingPolicy.PrepareTypedText("ελληνικά") == null);
        const string dump = """
            Archive:
              NotificationRecord(key=archive)
                android.title=String (archive)
            Notification List:
              NotificationRecord(key=good)
                android.title=String (title)
                android.text=String (body)
              NotificationRecord(key=secret vis=SECRET)
                android.title=String (hidden)
              NotificationRecord(key=redacted)
                android.text=String (<redacted>)
            Enqueued Notification List:
              NotificationRecord(key=queued)
                android.title=String (not active)
            """;
        var notifications = VmDataSharingPolicy.ParseNotifications(dump);
        Check(notifications.Count == 1 && notifications[0].Key == "good" && notifications[0].Text == "body");
        Check(VmDataSharingPolicy.ParseNotifications(new string('a', VmDataSharingPolicy.MaxNotificationDumpBytes + 1)).Count == 0);
        Check(VmDataSharingPolicy.ToastText("foo\r\nbar\u202e", 200) == "foo  bar");
        var flags = new System.Diagnostics.ProcessStartInfo("scrcpy");
        flags.ArgumentList.Add("--no-window");
        VmDataSharingPolicy.ConfigurePrivateScrcpy(flags);
        VmDataSharingPolicy.ConfigurePrivateScrcpy(flags);
        Check(flags.ArgumentList.Count(x => x == "--no-clipboard-autosync") == 1);
        return Task.CompletedTask;
    }

    internal static async Task Bridge(string work)
    {
        var budget = new VmDataSharingPolicy.TransferBudget();
        for (int i = 0; i < 8; i++) budget.Charge(VmDataSharingPolicy.MaxFileBytes);
        Check(!budget.CanTransfer && budget.Remaining == 0);
        var countBudget = new VmDataSharingPolicy.TransferBudget();
        for (int i = 0; i < VmDataSharingPolicy.MaxSessionFiles; i++) countBudget.Charge(0);
        Check(!countBudget.CanTransfer);
        using var buffer = new MemoryStream();
        await Reject(() => VmDataSharingPolicy.CopyBoundedAsync(new MemoryStream(new byte[8]), buffer, 4, CancellationToken.None));
        Check(buffer.Length <= 4);
        await Reject(() => VmDataSharingPolicy.CopyBoundedAsync(new MemoryStream(new byte[8]), buffer, 8, new CancellationToken(true)));
        Check(VmDataBridge.Names("../unsafe\ngood.txt\ngood.txt\nsub/path\n").SequenceEqual(new[] { "good.txt" }));

        string root = Path.Combine(work, "share-fixture");
        Directory.CreateDirectory(root);
        string source = Path.Combine(root, "fixture.apk"), queued = Path.Combine(root, "queued.apk");
        await File.WriteAllTextAsync(source, "data");
        await VmDataBridge.QueueLocalFileAsync(source, queued);
        Check(File.ReadAllText(queued) == "data");
        await Reject(() => VmDataBridge.QueueLocalFileAsync(source, queued));
        Check(File.ReadAllText(queued) == "data");
        if (OperatingSystem.IsWindows()) return; // the subprocess fixture below is intentionally POSIX

        // This is a local synthetic process, not adb or a guest. It records
        // arguments only for this fixture and emits controlled stat/data replies.
        string fake = Path.Combine(root, "fake-adb"), trace = Path.Combine(root, "trace");
        string quote(string text) => "'" + text.Replace("'", "'\\''") + "'";
        await File.WriteAllTextAsync(fake, "#!/bin/sh\n" +
            "printf '%s\\n' \"$@\" >> " + quote(trace) + "\n" +
            "case \"$3\" in\n" +
            "exec-out) printf data ;;\n" +
            "shell) case \"$4\" in *'stat -c %s'*) printf '4\\n';; esac ;;\n" +
            "push) printf 'copied\\n' ;;\n" +
            "*) exit 7 ;;\n" +
            "esac\n");
        File.SetUnixFileMode(fake, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute);
        Check(await VmDataBridge.PushAsync(fake, 5557, source, 64, CancellationToken.None) == 4);
        Check(await VmDataBridge.PullAsync(fake, 5557, root, "received.dat", 64, CancellationToken.None) == 4);
        Check(File.ReadAllText(Path.Combine(root, "received.dat")) == "data");
        await Reject(() => VmDataBridge.PullAsync(fake, 5557, root, "received.dat", 64, CancellationToken.None));
        await Reject(() => VmDataBridge.PullAsync(fake, 5557, root, "oversize.dat", 2, CancellationToken.None));
        Check(!File.Exists(Path.Combine(root, "oversize.dat")));
        string args = File.ReadAllText(trace);
        Check(args.Contains("\npush\n") && args.Contains("mv -n") && !args.Contains("\ninstall\n"));
        Check(args.Contains("127.0.0.1:5557"));
        Check(File.ReadAllText(source) == "data");
        // An older mock executable refuses the privacy option. The wrapper must
        // fail, with no second launch that drops the required flag.
        string old = Path.Combine(root, "old-scrcpy");
        string oldTrace = Path.Combine(root, "scrcpy-trace");
        await File.WriteAllTextAsync(old, "#!/bin/sh\nprintf '%s\\n' \"$@\" >> " + quote(oldTrace) + "\nexit 2\n");
        File.SetUnixFileMode(old, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute);
        try
        {
            using var invalid = VmDataSharingPolicy.StartPrivateScrcpy(new System.Diagnostics.ProcessStartInfo(old) { UseShellExecute = false });
            throw new Exception("Expected privacy-incompatible binary to fail.");
        }
        catch (InvalidOperationException ex) { Check(ex.Message.Contains("exit 2")); }
        Check(File.ReadAllLines(oldTrace).SequenceEqual(new[] { "--no-clipboard-autosync" }));
    }
    internal static Task LocalizationCoverage()
    {
        string[] languages = Localization.SupportedLanguages.Where(l => l.Code != "auto").Select(l => l.Code).ToArray();
        Check(languages.Length == 10);
        var keys = VmSharingLocalization.Keys.ToArray();
        Check(keys.Length == 44 && keys.Distinct(StringComparer.Ordinal).Count() == keys.Length);
        Localization.Apply("en");
        var english = keys.ToDictionary(key => key, Localization.T);
        foreach (var language in languages)
        {
            Localization.Apply(language);
            int distinct = 0;
            foreach (var key in keys)
            {
                Check(VmSharingLocalization.TryGet(language, key, out var value));
                Check(!string.IsNullOrWhiteSpace(value) && value != key && Localization.T(key) == value);
                var actual = System.Text.RegularExpressions.Regex.Matches(value, @"\{[0-9]+\}")
                    .Select(match => match.Value).Order().ToArray();
                var expected = System.Text.RegularExpressions.Regex.Matches(english[key], @"\{[0-9]+\}")
                    .Select(match => match.Value).Order().ToArray();
                Check(actual.SequenceEqual(expected));
                _ = string.Format(value, "example", "path");
                if (value != english[key]) distinct++;
            }
            // A legitimately identical word (for example FR notifications) is
            // allowed; the language cannot simply fall back to the English row.
            if (language != "en") Check(distinct >= keys.Length - 2);
        }
        Localization.Apply("en");
        return Task.CompletedTask;
    }
}
