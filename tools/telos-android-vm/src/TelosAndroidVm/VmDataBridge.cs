using System.Diagnostics;
using System.Text;

namespace Telos.AndroidVm;

/// <summary>Bounded ADB operations for opt-in host/guest data transfer. Every invocation selects the captured loopback guest.</summary>
internal static class VmDataBridge
{
    internal static async Task<string> CaptureTextAsync(string adb, int port, IReadOnlyList<string> args,
        int maxBytes, CancellationToken ct, TimeSpan? timeout = null)
    {
        using var output = new MemoryStream();
        await CaptureAsync(adb, port, args, output, maxBytes, timeout ?? TimeSpan.FromSeconds(15), ct);
        return new UTF8Encoding(false, true).GetString(output.ToArray());
    }

    internal static async Task<long> CaptureAsync(string adb, int port, IReadOnlyList<string> args,
        Stream output, long limit, TimeSpan timeout, CancellationToken ct)
    {
        if (port is < 1024 or > 65535) throw new InvalidDataException("Invalid guest bridge port.");
        var start = new ProcessStartInfo { FileName = adb, CreateNoWindow = true, UseShellExecute = false,
            RedirectStandardOutput = true, RedirectStandardError = true };
        start.ArgumentList.Add("-s");
        start.ArgumentList.Add($"127.0.0.1:{port}");
        foreach (var arg in args) start.ArgumentList.Add(arg);
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(timeout);
        ct.ThrowIfCancellationRequested();
        using var process = Process.Start(start) ?? throw new IOException("Unable to start guest bridge.");
        // Drain stderr independently without storing notification contents or
        // unbounded error text. A failure is never reported as a successful copy.
        var stderr = DrainAsync(process.StandardError.BaseStream, deadline.Token);
        try
        {
            var copy = VmDataSharingPolicy.CopyBoundedAsync(process.StandardOutput.BaseStream, output, limit, deadline.Token);
            long count = await copy;
            await process.WaitForExitAsync(deadline.Token);
            await stderr;
            deadline.Token.ThrowIfCancellationRequested();
            if (process.ExitCode != 0) throw new IOException("Guest bridge operation was not confirmed.");
            return count;
        }
        finally
        {
            if (!process.HasExited) { try { process.Kill(true); } catch { } }
            try { await process.WaitForExitAsync().WaitAsync(TimeSpan.FromSeconds(2)); } catch { }
            try { await stderr.WaitAsync(TimeSpan.FromSeconds(2)); } catch { }
        }
    }

    private static async Task DrainAsync(Stream source, CancellationToken ct)
    {
        byte[] buffer = new byte[4096];
        while (await source.ReadAsync(buffer, ct) != 0) { }
    }

    internal static string[] Names(string listing) => listing.Split(new[] { '\r', '\n' },
        StringSplitOptions.RemoveEmptyEntries).Where(VmHostSafety.IsSafeSharedName)
        .Distinct(StringComparer.Ordinal).Take(VmDataSharingPolicy.MaxListingItems).ToArray();

    private static FileStream OpenPrivateOutput(string path)
    {
        var options = new FileStreamOptions
        {
            Mode = FileMode.CreateNew, Access = FileAccess.Write, Share = FileShare.None,
            Options = FileOptions.Asynchronous | FileOptions.SequentialScan
        };
        if (!OperatingSystem.IsWindows()) options.UnixCreateMode = UnixFileMode.UserRead | UnixFileMode.UserWrite;
        return new FileStream(path, options);
    }

    private static async Task<long> GetGuestFileSizeAsync(string adb, int port, string quotedPath, CancellationToken ct)
    {
        string stat = await CaptureTextAsync(adb, port,
            ["shell", $"if [ -f {quotedPath} ] && [ ! -L {quotedPath} ]; then stat -c %s {quotedPath}; else exit 1; fi"],
            1024, ct);
        if (!long.TryParse(stat.Trim(), System.Globalization.NumberStyles.None,
            System.Globalization.CultureInfo.InvariantCulture, out long size) || size <= 0)
            throw new InvalidDataException("Guest file size could not be verified or is empty.");
        return size;
    }

    internal static async Task QueueLocalFileAsync(string source, string destination, CancellationToken ct = default)
    {
        if (!VmDataSharingPolicy.SafeLocalFile(source) ||
            !VmDataSharingPolicy.SafeLocalDirectory(Path.GetDirectoryName(Path.GetFullPath(destination))!))
            throw new InvalidDataException("Unsafe automatic sharing file or directory.");
        string temporary = VmHostSafety.TemporarySibling(destination);
        bool created = false;
        try
        {
            await using (var input = new FileStream(source, FileMode.Open, FileAccess.Read, FileShare.Read))
            await using (var output = OpenPrivateOutput(temporary))
            {
                created = true;
                await VmDataSharingPolicy.CopyBoundedAsync(input, output, VmDataSharingPolicy.MaxFileBytes, ct);
                output.Flush(true);
            }
            ct.ThrowIfCancellationRequested();
            File.Move(temporary, destination, overwrite: false);
        }
        finally { if (created) VmHostSafety.TryDelete(temporary); }
    }

    internal static async Task<long> PullAsync(string adb, int port, string fromAndroid, string name, long limit, CancellationToken ct)
    {
        if (!VmHostSafety.IsSafeSharedName(name) || !VmDataSharingPolicy.SafeLocalDirectory(fromAndroid))
            throw new InvalidDataException("Unsafe shared path.");
        string dest = Path.Combine(fromAndroid, name);
        if (File.Exists(dest) || Directory.Exists(dest)) throw new IOException("An existing host file will not be overwritten.");
        string remote = VmHostSafety.AdbShellQuote("/sdcard/Download/ToWindows/" + name);
        string temporary = VmHostSafety.TemporarySibling(dest);
        bool created = false;
        try
        {
            long expected = await GetGuestFileSizeAsync(adb, port, remote, ct);
            if (expected > limit) throw new InvalidDataException("Guest file exceeds the permitted size.");
            long count;
            await using (var output = OpenPrivateOutput(temporary))
            {
                created = true;
                // Refuse directories/links; exact size and bounded streaming
                // guard even older adb exec-out implementations without exit status.
                count = await CaptureAsync(adb, port, ["exec-out", $"if [ -f {remote} ] && [ ! -L {remote} ]; then cat {remote} 2>/dev/null; else exit 1; fi"],
                    output, expected, TimeSpan.FromMinutes(2), ct);
                if (count != expected || await GetGuestFileSizeAsync(adb, port, remote, ct) != expected)
                    throw new InvalidDataException("Guest file changed or transfer was incomplete.");
                ct.ThrowIfCancellationRequested();
                output.Flush(true);
            }
            ct.ThrowIfCancellationRequested();
            if (!VmDataSharingPolicy.SafeLocalDirectory(fromAndroid)) throw new IOException("Shared directory changed.");
            File.Move(temporary, dest, overwrite: false);
            return count;
        }
        finally { if (created) VmHostSafety.TryDelete(temporary); }
    }

    internal static async Task<long> PushAsync(string adb, int port, string source, long limit, CancellationToken ct)
    {
        if (!VmDataSharingPolicy.SafeLocalFile(source)) throw new InvalidDataException("Unsafe or oversized shared file.");
        string filename = Path.GetFileName(source);
        string localTemp = Path.Combine(Path.GetTempPath(), $"telos-share-{Guid.NewGuid():N}.partial");
        // The automatic bridge transfers bytes only, including APKs. Installation
        // always remains a separate explicit action.
        string remoteTemp = "/sdcard/Download/TelosShared/.telos-" + Guid.NewGuid().ToString("N") + ".partial";
        string remoteDest = "/sdcard/Download/TelosShared/" + filename;
        string temporaryQuoted = VmHostSafety.AdbShellQuote(remoteTemp);
        string destQuoted = VmHostSafety.AdbShellQuote(remoteDest);
        bool created = false;
        try
        {
            long count;
            await using (var input = new FileStream(source, FileMode.Open, FileAccess.Read, FileShare.Read))
            await using (var outFile = OpenPrivateOutput(localTemp))
            {
                created = true;
                if (!VmDataSharingPolicy.SafeLocalFile(source)) throw new IOException("Shared file changed.");
                count = await VmDataSharingPolicy.CopyBoundedAsync(input, outFile, limit, ct);
                outFile.Flush(true);
            }
            ct.ThrowIfCancellationRequested();
            await CaptureTextAsync(adb, port, ["push", localTemp, remoteTemp], 16 * 1024, ct, TimeSpan.FromMinutes(2));
            // mv -n never overwrites an existing destination; a remaining temp
            // file means the transfer was not published. Never remove dest.
            string command = $"if [ -e {destQuoted} ] || [ -L {destQuoted} ]; then exit 1; fi; mv -n {temporaryQuoted} {destQuoted} && [ ! -e {temporaryQuoted} ]";
            await CaptureTextAsync(adb, port, ["shell", command], 4096, ct);
            return count;
        }
        finally
        {
            if (created) VmHostSafety.TryDelete(localTemp);
            // The only remote path eligible for cleanup is our random temporary.
            if (!ct.IsCancellationRequested)
                try { await CaptureTextAsync(adb, port, ["shell", "rm -f " + temporaryQuoted], 4096, ct); } catch { }
        }
    }
}
