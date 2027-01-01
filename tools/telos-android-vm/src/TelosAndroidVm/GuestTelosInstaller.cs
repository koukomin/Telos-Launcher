using System.Diagnostics;
using System.Globalization;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

/// <summary>Checked, non-downgrading ADB install of an already authenticated official APK.</summary>
internal static class GuestTelosInstaller
{
    internal sealed record AdbResult(int ExitCode, string Stdout, string Stderr);
    internal delegate Task<AdbResult> RunAdb(IReadOnlyList<string> arguments, TimeSpan timeout, CancellationToken ct);
    internal sealed record InstalledApp(string Version, long VersionCode);
    internal sealed record Guest(string Abi, int Sdk, InstalledApp? Installed);
    internal sealed record InstallResult(string Version, long VersionCode, bool InstalledNow, string Status);
    internal enum InstallDecision { Install, Same, NewerInstalled, Inconsistent }

    internal static async Task<Guest> ProbeAsync(RunAdb run, string expectedAbi, CancellationToken ct = default)
    {
        _ = TelosReleaseClient.ApkName(expectedAbi);
        var abi = await CheckedAsync(run, ["shell", "getprop", "ro.product.cpu.abi"],
            TimeSpan.FromSeconds(15), ct).ConfigureAwait(false);
        var sdkText = await CheckedAsync(run, ["shell", "getprop", "ro.build.version.sdk"],
            TimeSpan.FromSeconds(15), ct).ConfigureAwait(false);
        if (!abi.Trim().Equals(expectedAbi, StringComparison.Ordinal))
            throw new InvalidDataException($"Guest primary ABI does not match the host's {expectedAbi} package selection.");
        if (!int.TryParse(sdkText.Trim(), NumberStyles.None, CultureInfo.InvariantCulture, out int sdk) || sdk < 24)
            throw new InvalidDataException("Guest Android SDK is unsupported or could not be verified.");
        return new Guest(expectedAbi, sdk, await ReadInstalledAsync(run, ct).ConfigureAwait(false));
    }

    private static async Task<InstalledApp?> ReadInstalledAsync(RunAdb run, CancellationToken ct)
    {
        var listed = await CheckedAsync(run, ["shell", "pm", "list", "packages", "--user", "0", TelosApkVerifier.PackageName],
            TimeSpan.FromSeconds(30), ct).ConfigureAwait(false);
        var lines = listed.Split('\n', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
        if (lines.Any(l => !l.StartsWith("package:", StringComparison.Ordinal)))
            throw new InvalidDataException("Could not reliably query the installed Telos package.");
        if (!lines.Contains("package:" + TelosApkVerifier.PackageName, StringComparer.Ordinal)) return null;
        var dump = await CheckedAsync(run, ["shell", "dumpsys", "package", TelosApkVerifier.PackageName],
            TimeSpan.FromSeconds(30), ct).ConfigureAwait(false);
        var name = Regex.Match(dump, @"(?m)^\s*versionName=([^\r\n]+)\r?$");
        var code = Regex.Match(dump, @"(?m)^\s*versionCode=([0-9]+)(?:\s|$)");
        if (!name.Success || !code.Success ||
            !long.TryParse(code.Groups[1].Value, NumberStyles.None, CultureInfo.InvariantCulture, out long versionCode) ||
            versionCode <= 0 || !TelosReleaseVersion.TryParseVersion(name.Groups[1].Value.Trim(), out _))
            throw new InvalidDataException("Installed Telos version could not be safely identified; no update attempted.");
        return new InstalledApp(name.Groups[1].Value.Trim(), versionCode);
    }

    internal static InstallDecision Decide(InstalledApp? current, TelosApkVerifier.Identity offered)
    {
        if (current == null) return InstallDecision.Install;
        if (!TelosReleaseVersion.TryParseVersion(current.Version, out var currentVersion) ||
            !TelosReleaseVersion.TryParseVersion(offered.Version, out var offeredVersion))
            return InstallDecision.Inconsistent;
        if (currentVersion == offeredVersion && current.VersionCode == offered.VersionCode)
            return InstallDecision.Same;
        if (currentVersion >= offeredVersion && current.VersionCode >= offered.VersionCode &&
            currentVersion != offeredVersion && current.VersionCode != offered.VersionCode)
            return InstallDecision.NewerInstalled;
        if (offeredVersion > currentVersion && offered.VersionCode > current.VersionCode)
            return InstallDecision.Install;
        // A disagreement between versionName and versionCode is never silently
        // overridden; Android's own downgrade protection remains enabled too.
        return InstallDecision.Inconsistent;
    }

    internal static async Task<InstallResult> InstallAsync(RunAdb run, string expectedAbi,
        TelosGuestApkCache.CachedApk cached, Action<string>? log, CancellationToken ct = default)
    {
        // Re-authenticate the cache immediately before the guest operation.
        var identity = await Task.Run(() => TelosApkVerifier.VerifyOfficial(cached.Path,
            cached.Identity.Version, expectedAbi, cached.Identity.Sha256, ct), ct).ConfigureAwait(false);
        return await InstallVerifiedAsync(run, expectedAbi, cached.Path, identity, log, ct).ConfigureAwait(false);
    }

    // Testable orchestration after file verification. Real callers use InstallAsync.
    internal static async Task<InstallResult> InstallVerifiedAsync(RunAdb run, string expectedAbi,
        string path, TelosApkVerifier.Identity identity, Action<string>? log, CancellationToken ct = default)
    {
        var guest = await ProbeAsync(run, expectedAbi, ct).ConfigureAwait(false);
        if (identity.Abi != guest.Abi || guest.Sdk < identity.MinSdk ||
            (identity.MaxSdk != null && guest.Sdk > identity.MaxSdk))
            throw new InvalidDataException("Verified APK is incompatible with the guest ABI or Android SDK.");
        var decision = Decide(guest.Installed, identity);
        if (decision is InstallDecision.Same or InstallDecision.NewerInstalled)
        {
            var installed = guest.Installed!;
            string status = decision == InstallDecision.Same
                ? $"Telos v{installed.Version} already present; not reinstalling."
                : $"Guest already has newer Telos v{installed.Version}; not installing cached/offered v{identity.Version}.";
            log?.Invoke(status);
            return new InstallResult(installed.Version, installed.VersionCode, false, status);
        }
        if (decision == InstallDecision.Inconsistent)
            throw new InvalidDataException("Installed and offered Telos versionName/versionCode disagree; no downgrade or replacement attempted.");
        ct.ThrowIfCancellationRequested();
        log?.Invoke($"Installing verified Telos v{identity.Version} ({identity.Abi})...");
        var result = await run(["install", "-r", path], TimeSpan.FromMinutes(5), ct).ConfigureAwait(false);
        if (result.ExitCode != 0 || !result.Stdout.Split('\n', StringSplitOptions.TrimEntries)
                .Contains("Success", StringComparer.Ordinal) ||
            (result.Stdout + result.Stderr).Contains("Failure [", StringComparison.OrdinalIgnoreCase))
        {
            var failure = Regex.Match(result.Stdout + result.Stderr, @"INSTALL_FAILED_[A-Z0-9_]+");
            throw new InvalidOperationException(failure.Success ?
                $"Android rejected Telos installation ({failure.Value}); existing APK was not uninstalled." :
                "Android did not confirm APK installation; existing APK was not uninstalled.");
        }
        var actual = await ReadInstalledAsync(run, ct).ConfigureAwait(false);
        if (actual == null || actual.Version != identity.Version || actual.VersionCode != identity.VersionCode)
            throw new InvalidOperationException("ADB reported success but the guest did not confirm the requested Telos version.");
        // Preserve the user's chosen HOME on updates; select Telos only for a
        // first installation, matching the VM's initial setup behavior.
        if (guest.Installed == null)
        {
            const string component = TelosApkVerifier.PackageName + "/de.mm20.launcher2.ui.launcher.LauncherActivity";
            try
            {
                var home = await run(["shell", "cmd", "package", "set-home-activity", component],
                    TimeSpan.FromSeconds(20), ct).ConfigureAwait(false);
                if (home.ExitCode == 0 && home.Stdout.Contains("Success", StringComparison.OrdinalIgnoreCase))
                    _ = await run(["shell", "input", "keyevent", "3"], TimeSpan.FromSeconds(15), ct).ConfigureAwait(false);
                else log?.Invoke("Telos installed; Android did not confirm changing HOME. Select Telos manually.");
            }
            catch (Exception ex) when (ex is not OperationCanceledException)
            { log?.Invoke("Telos installed; HOME setup unavailable. Select Telos manually."); }
        }
        string completed = $"Guest confirmed Telos v{actual.Version} (versionCode {actual.VersionCode}).";
        log?.Invoke(completed);
        return new InstallResult(actual.Version, actual.VersionCode, true, completed);
    }

    private static async Task<string> CheckedAsync(RunAdb run, IReadOnlyList<string> args, TimeSpan timeout,
        CancellationToken ct)
    {
        var result = await run(args, timeout, ct).ConfigureAwait(false);
        if (result.ExitCode != 0) throw new InvalidOperationException("ADB guest verification command failed.");
        return result.Stdout;
    }

    internal static RunAdb ForPort(string adbPath, int port)
    {
        if (port is < 1 or > 65535) throw new ArgumentOutOfRangeException(nameof(port));
        return async (args, timeout, ct) =>
        {
            ct.ThrowIfCancellationRequested();
            var psi = new ProcessStartInfo
            {
                FileName = adbPath, CreateNoWindow = true, UseShellExecute = false,
                RedirectStandardOutput = true, RedirectStandardError = true,
            };
            psi.ArgumentList.Add("-s"); psi.ArgumentList.Add($"127.0.0.1:{port}");
            foreach (var arg in args) psi.ArgumentList.Add(arg);
            using var process = Process.Start(psi) ?? throw new InvalidOperationException("Could not start ADB.");
            using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
            deadline.CancelAfter(timeout);
            try
            {
                var stdout = process.StandardOutput.ReadToEndAsync(deadline.Token);
                var stderr = process.StandardError.ReadToEndAsync(deadline.Token);
                await process.WaitForExitAsync(deadline.Token).ConfigureAwait(false);
                return new AdbResult(process.ExitCode, await stdout.ConfigureAwait(false), await stderr.ConfigureAwait(false));
            }
            catch (OperationCanceledException)
            {
                try { if (!process.HasExited) process.Kill(entireProcessTree: true); } catch { }
                if (ct.IsCancellationRequested) throw;
                throw new TimeoutException("ADB operation timed out; installation is not confirmed.");
            }
        };
    }
}
