using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

/// <summary>Explicit consent is a separate persisted choice. Legacy requested settings are not evidence of consent.</summary>
internal static class VmDataSharingPolicy
{
    // Genymobile scrcpy enables clipboard autosync by default. Every invocation
    // must disable it; an older incompatible binary is an explicit failure.
    internal static void ConfigurePrivateScrcpy(System.Diagnostics.ProcessStartInfo start)
    {
        if (!start.ArgumentList.Contains("--no-clipboard-autosync"))
            start.ArgumentList.Add("--no-clipboard-autosync");
    }

    internal static System.Diagnostics.Process StartPrivateScrcpy(System.Diagnostics.ProcessStartInfo start, Action<string>? reportFailure = null)
    {
        ConfigurePrivateScrcpy(start);
        var process = System.Diagnostics.Process.Start(start) ?? throw new IOException("Unable to start scrcpy.");
        if (process.WaitForExit(250))
        {
            int code = process.ExitCode;
            process.Dispose();
            throw new InvalidOperationException($"scrcpy exited before startup (exit {code}); use a version supporting --no-clipboard-autosync. Telos did not retry without the privacy option.");
        }
        if (reportFailure != null)
        {
            process.Exited += (_, _) =>
            {
                try
                {
                    if (process.ExitCode != 0) reportFailure($"scrcpy exited (code {process.ExitCode}); Telos did not retry without the privacy option.");
                }
                catch (InvalidOperationException) { }
            };
            process.EnableRaisingEvents = true;
        }
        return process;
    }

    internal const int ConsentVersion = 1;
    internal const int MaxClipboardBytes = 4096;
    internal const int MaxNotificationDumpBytes = 512 * 1024;
    internal const int MaxNotificationItems = 8;
    internal const long MaxFileBytes = 64L * 1024 * 1024;
    internal const long MaxSessionBytes = 512L * 1024 * 1024;
    internal const int MaxSessionFiles = 128;
    internal const int MaxListingBytes = 16 * 1024;
    internal const int MaxListingItems = 128;
    internal static bool Confirmed(int version, bool requested, bool? consent) =>
        version == ConsentVersion && requested && consent == true;
    internal static bool Automatic(int version, bool requested, bool? consent, bool incognito) =>
        !incognito && Confirmed(version, requested, consent);
    internal static bool NeedsReview(int version, bool requested, bool? consent) =>
        requested && (version != ConsentVersion || consent == null);

    internal static bool ShouldDecodeClipboard(int wireBytes, bool consent) =>
        consent && wireBytes > 0 && wireBytes <= MaxClipboardBytes;

    internal static bool AcceptClipboard(string? text) =>
        !string.IsNullOrWhiteSpace(text) && Encoding.UTF8.GetByteCount(text) <= MaxClipboardBytes &&
        !text.Any(c => char.IsControl(c) && c is not ('\r' or '\n' or '\t'));

    // Android ADB "input text" is not a general clipboard protocol. Refuse text
    // it cannot faithfully type rather than silently dropping/replacing data.
    internal static string? PrepareTypedText(string? text)
    {
        if (!AcceptClipboard(text) || text!.Any(c => c < 32 || c > 126 || c == '%')) return null;
        return text!.Replace(" ", "%s");
    }

    internal static string ToastText(string? value, int max)
    {
        string safe = string.Concat((value ?? "").Select(c => char.IsControl(c) ||
            char.GetUnicodeCategory(c) == UnicodeCategory.Format ? ' ' : c)).Trim();
        if (safe.Length <= max) return safe;
        int n = max;
        if (n > 0 && char.IsHighSurrogate(safe[n - 1])) n--;
        return safe[..n];
    }

    // Only the active Notification List, not archive/history/listener records.
    // The guest command deliberately requests the normal, redacted Android dump.
    internal static List<(string Key, string Title, string Text)> ParseNotifications(string dump)
    {
        List<(string, string, string)> result = [];
        if (Encoding.UTF8.GetByteCount(dump) > MaxNotificationDumpBytes) return result;
        string? key = null;
        string title = "", text = "";
        bool active = false, secret = false;
        void Flush()
        {
            if (key != null && !secret && result.Count < MaxNotificationItems &&
                (!string.IsNullOrWhiteSpace(title) || !string.IsNullOrWhiteSpace(text)))
                result.Add((key, ToastText(title, 80), ToastText(text, 200)));
            key = null; title = ""; text = ""; secret = false;
        }
        foreach (var raw in dump.Split('\n'))
        {
            var line = raw.Trim();
            if (!active)
            {
                if (line.Equals("Notification List:", StringComparison.OrdinalIgnoreCase)) active = true;
                continue;
            }
            if (line.StartsWith("NotificationRecord(", StringComparison.Ordinal))
            {
                Flush();
                if (result.Count >= MaxNotificationItems) break;
                var match = Regex.Match(line, @"key=([^\s\)]+)");
                key = match.Success && match.Groups[1].Length <= 512 ? match.Groups[1].Value : null;
                secret = line.Contains("visibility=SECRET", StringComparison.OrdinalIgnoreCase) ||
                    line.Contains("vis=SECRET", StringComparison.OrdinalIgnoreCase);
            }
            else if (line.EndsWith(':') && raw.Length - raw.TrimStart().Length <= 2)
            {
                Flush();
                break;
            }
            else if (key != null)
            {
                if (line.Contains("visibility=SECRET", StringComparison.OrdinalIgnoreCase) ||
                    line.Contains("vis=SECRET", StringComparison.OrdinalIgnoreCase)) secret = true;
                else if (line.StartsWith("android.title=String (", StringComparison.Ordinal)) title = Extract(line);
                else if (line.StartsWith("android.text=String (", StringComparison.Ordinal)) text = Extract(line);
            }
        }
        Flush();
        return result;
    }

    private static string Extract(string line)
    {
        int begin = line.IndexOf('('), end = line.LastIndexOf(')');
        if (begin < 0 || end <= begin) return "";
        string value = line[(begin + 1)..end].Trim();
        return value.Equals("redacted", StringComparison.OrdinalIgnoreCase) ||
            value.Equals("<redacted>", StringComparison.OrdinalIgnoreCase) ? "" : value;
    }

    internal sealed class TransferBudget
    {
        private long bytes;
        private int files;
        internal long Remaining => Math.Max(0, MaxSessionBytes - bytes);
        internal bool CanTransfer => files < MaxSessionFiles && Remaining > 0;
        internal long Limit => CanTransfer ? Math.Min(MaxFileBytes, Remaining) : 0;
        internal void Charge(long count)
        {
            if (count < 0 || count > Limit) throw new InvalidDataException("Shared bridge transfer exceeds the session limit.");
            bytes += count;
            files++;
        }
    }

    internal static async Task<long> CopyBoundedAsync(Stream input, Stream output, long limit, CancellationToken ct)
    {
        if (limit <= 0 || limit > MaxFileBytes) throw new InvalidDataException("Shared transfer limit is invalid.");
        var buffer = new byte[64 * 1024];
        long received = 0;
        while (true)
        {
            int read = await input.ReadAsync(buffer, ct);
            if (read == 0) return received;
            if (read > limit - received) throw new InvalidDataException("Shared transfer exceeds the permitted size.");
            await output.WriteAsync(buffer.AsMemory(0, read), ct);
            received += read;
        }
    }

    internal static bool SafeLocalFile(string path)
    {
        try
        {
            var info = new FileInfo(path);
            if (!info.Exists || info.Length > MaxFileBytes || (info.Attributes & FileAttributes.ReparsePoint) != 0) return false;
            for (var dir = info.Directory; dir != null; dir = dir.Parent)
                if ((dir.Attributes & FileAttributes.ReparsePoint) != 0) return false;
            return VmHostSafety.IsSafeSharedName(info.Name);
        }
        catch { return false; }
    }

    internal static bool SafeLocalDirectory(string path)
    {
        try
        {
            for (DirectoryInfo? dir = new(path); dir != null; dir = dir.Parent)
                if (dir.Exists && (dir.Attributes & FileAttributes.ReparsePoint) != 0) return false;
            return true;
        }
        catch { return false; }
    }
}
