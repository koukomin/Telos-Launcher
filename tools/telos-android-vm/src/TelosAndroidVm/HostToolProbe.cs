using System.Diagnostics;
using System.Text;

namespace Telos.AndroidVm;

internal sealed record HostToolProbeResult(int? ExitCode, string Stdout, string Stderr, bool TimedOut, bool Truncated)
{
    internal bool Succeeded => ExitCode == 0 && !TimedOut && !Truncated;
    internal string Combined => Stdout + "\n" + Stderr;
}

/// <summary>Bounded host tool help queries. Does not launch a guest or open a disk.</summary>
internal static class HostToolProbe
{
    internal const int MaxCaptureChars = 256 * 1024;

    internal static HostToolProbeResult Run(string executable, IReadOnlyList<string> args, TimeSpan timeout) =>
        RunAsync(executable, args, timeout).GetAwaiter().GetResult();

    internal static async Task<HostToolProbeResult> RunAsync(string executable, IReadOnlyList<string> args, TimeSpan timeout)
    {
        if (timeout <= TimeSpan.Zero) throw new ArgumentOutOfRangeException(nameof(timeout));
        using var deadline = new CancellationTokenSource(timeout);
        using var process = new Process
        {
            StartInfo = new ProcessStartInfo
            {
                FileName = executable, CreateNoWindow = true, UseShellExecute = false,
                RedirectStandardOutput = true, RedirectStandardError = true
            }
        };
        foreach (var argument in args) process.StartInfo.ArgumentList.Add(argument);
        bool started = false;
        try
        {
            started = process.Start();
            if (!started) return new(null, "", "", false, false);
            var stdout = DrainAsync(process.StandardOutput, deadline.Token);
            var stderr = DrainAsync(process.StandardError, deadline.Token);
            await Task.WhenAll(stdout, stderr, process.WaitForExitAsync(deadline.Token))
                .WaitAsync(deadline.Token).ConfigureAwait(false);
            return new(process.ExitCode, stdout.Result.Text, stderr.Result.Text,
                false, stdout.Result.Truncated || stderr.Result.Truncated);
        }
        catch (OperationCanceledException) when (deadline.IsCancellationRequested)
        {
            if (started) await StopOwnedProbeAsync(process).ConfigureAwait(false);
            return new(null, "", "", true, false);
        }
        catch
        {
            deadline.Cancel();
            if (started) await StopOwnedProbeAsync(process).ConfigureAwait(false);
            return new(null, "", "", false, false);
        }
    }

    private static async Task StopOwnedProbeAsync(Process process)
    {
        try
        {
            if (!process.HasExited) process.Kill(entireProcessTree: true);
            await process.WaitForExitAsync().WaitAsync(TimeSpan.FromSeconds(1)).ConfigureAwait(false);
        }
        catch { /* No capability is reported if the bounded probe failed. */ }
    }

    private static async Task<(string Text, bool Truncated)> DrainAsync(StreamReader stream, CancellationToken ct)
    {
        var buffer = new char[8192];
        var text = new StringBuilder();
        bool truncated = false;
        while (true)
        {
            int read = await stream.ReadAsync(buffer.AsMemory(), ct).ConfigureAwait(false);
            if (read == 0) break;
            int keep = Math.Min(read, MaxCaptureChars - text.Length);
            if (keep > 0) text.Append(buffer, 0, keep);
            if (keep < read) truncated = true;
            // Keep draining both pipes (without storing excess) until exit/deadline.
        }
        return (text.ToString(), truncated);
    }
}

/// <summary>QEMU's help is a capability listing, not a successful device initialization.</summary>
internal static class QemuHelpPolicy
{
    internal static bool DeviceListed(HostToolProbeResult result, string device)
    {
        if (!result.Succeeded) return false;
        // qdev_print_devinfo() writes name "MODEL", bus ...; a description
        // or error containing MODEL must not count as a device listing.
        string prefix = $"name \"{device}\"";
        return result.Combined.Split('\n').Select(l => l.Trim()).Any(line =>
            (line == prefix || line.StartsWith(prefix + ",", StringComparison.Ordinal)) &&
            !line.EndsWith(", no-user", StringComparison.Ordinal));
    }

    internal static bool DeviceHasProperty(HostToolProbeResult result, string device, string property)
    {
        if (!result.Succeeded) return false;
        var lines = result.Combined.Split('\n').Select(l => l.Trim()).ToArray();
        if (!lines.Contains(device + " options:", StringComparer.Ordinal)) return false;
        return lines.Any(line => line.StartsWith(property + "=<", StringComparison.Ordinal));
    }
}

internal sealed record EmbeddedGraphicsSelection(string Args, string DeviceMode, string? Deferred3d);

internal static class EmbeddedGraphicsPolicy
{
    internal static EmbeddedGraphicsSelection Select(bool arm64, bool enableGpu, string? requested)
    {
        // The current authenticated embedded VNC launch always uses -display
        // none, not a tested GL/EGL display. Retain the user's 3D preference,
        // but do not attempt a GL device on this launch mode.
        var request = (requested ?? "auto").Trim().ToLowerInvariant();
        if (!enableGpu)
            return arm64
                ? new("-device virtio-gpu-pci ", "virtio-2d", null)
                : new("-vga std ", "std", null);
        return new(arm64 ? "-device virtio-gpu-pci " : "-vga virtio ", "virtio-2d",
            request is "virgl" or "venus" ? request : null);
    }
}
