using System.Diagnostics;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace Telos.AndroidVm;

internal enum VmFleetOwnership { OwnedRunning, NotOwnedUnknown, PendingOrUnverified, MatchingProcessNotOwned, StaleReservation }
internal enum VmReservationProcessState { Gone, Matches, Unknown }

/// <summary>Persistent crash guard in addition to the live vault lease. It never kills a PID.</summary>
internal sealed class VmRuntimeReservation
{
    internal sealed record Identity(string Session, string Disk, int? Pid, long? StartUtcTicks);
    private readonly string _path;
    private readonly Identity _pending;
    private bool _cleared;

    private VmRuntimeReservation(string path, Identity pending) { _path = path; _pending = pending; }

    private static string DirectoryPath(string root) => Path.Combine(root, ".telos-vm-runtime");
    private static string ReservationPath(string root, string? cloneDisk)
    {
        if (cloneDisk == null) return Path.Combine(DirectoryPath(root), "primary.json");
        string path = Path.GetFullPath(cloneDisk);
        if (OperatingSystem.IsWindows()) path = path.ToUpperInvariant();
        string key = Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(path))).ToLowerInvariant();
        return Path.Combine(DirectoryPath(root), $"clone-{key}.json");
    }

    // Must run under the primary/shared+clone OS lease; a peer cannot reserve
    // this same disk between the check and the launch. Other distinct clones
    // may still share the read-only base.
    internal static void CheckBeforeUse(string root, string? cloneDisk, Func<Identity, bool>? isConfirmedGone = null)
    {
        string directory = DirectoryPath(root);
        IEnumerable<string> paths;
        try
        {
            paths = cloneDisk == null
                ? Directory.EnumerateFiles(directory, "*.json").ToArray()
                : new[] { ReservationPath(root, null), ReservationPath(root, cloneDisk) };
        }
        catch (DirectoryNotFoundException) { return; }
        foreach (string path in paths)
        {
            Identity? identity = null;
            try { identity = Read(path); }
            catch (FileNotFoundException) { continue; }
            catch (DirectoryNotFoundException) { continue; }
            catch { } // unreadable, malformed or inaccessible reservation blocks use
            if (identity is { Pid: > 0, StartUtcTicks: > 0 } &&
                (isConfirmedGone ?? ProcessDefinitelyGone)(identity))
            {
                // A missing PID means that exact non-daemonized process has
                // exited. A reused/live PID or unavailable identity is never
                // sufficient: leave the reservation, even if it inconveniences us.
                File.Delete(path);
                continue;
            }
            string process = identity?.Pid is int pid
                ? $"Recorded PID {pid}; launch time UTC ticks {identity.StartUtcTicks}."
                : "Launch was not recorded conclusively.";
            throw new InvalidOperationException(
                $"A previous VM session may still own this vault. {process} " +
                $"Reservation: {path}. Inspect the process and its full command line/disk path in your OS. " +
                "Only after confirming no QEMU process uses this vault or any dependent clone, move this reservation to a backup location and retry. Never kill a process based on this PID alone.");
        }
    }

    // Read-only observation, never claims an externally-owned process is a
    // running guest and never cleans a stale marker from a status refresh.
    internal static VmFleetOwnership ObserveFleet(string root, string? cloneDisk, bool ownedRunning,
        Func<Identity, VmReservationProcessState>? probe = null)
    {
        if (ownedRunning) return VmFleetOwnership.OwnedRunning;
        Identity identity;
        try { identity = Read(ReservationPath(root, cloneDisk)); }
        catch (FileNotFoundException) { return VmFleetOwnership.NotOwnedUnknown; }
        catch (DirectoryNotFoundException) { return VmFleetOwnership.NotOwnedUnknown; }
        catch { return VmFleetOwnership.PendingOrUnverified; }
        if (identity is not { Pid: > 0, StartUtcTicks: > 0 }) return VmFleetOwnership.PendingOrUnverified;
        try
        {
            return (probe ?? InspectRecordedProcess)(identity) switch
            {
                VmReservationProcessState.Gone => VmFleetOwnership.StaleReservation,
                VmReservationProcessState.Matches => VmFleetOwnership.MatchingProcessNotOwned,
                _ => VmFleetOwnership.PendingOrUnverified
            };
        }
        catch { return VmFleetOwnership.PendingOrUnverified; }
    }

    private static VmReservationProcessState InspectRecordedProcess(Identity identity)
    {
        try
        {
            using var process = Process.GetProcessById(identity.Pid!.Value);
            if (process.HasExited) return VmReservationProcessState.Gone;
            return process.StartTime.ToUniversalTime().Ticks == identity.StartUtcTicks
                ? VmReservationProcessState.Matches : VmReservationProcessState.Unknown;
        }
        catch (ArgumentException) { return VmReservationProcessState.Gone; }
        catch { return VmReservationProcessState.Unknown; }
    }

    internal static VmRuntimeReservation Create(string root, string? cloneDisk, string activeDisk)
    {
        string directory = DirectoryPath(root);
        if (OperatingSystem.IsWindows()) Directory.CreateDirectory(directory);
        else Directory.CreateDirectory(directory, UnixFileMode.UserRead | UnixFileMode.UserWrite | UnixFileMode.UserExecute);
        string path = ReservationPath(root, cloneDisk);
        var pending = new Identity(Guid.NewGuid().ToString("N"), Path.GetFullPath(activeDisk), null, null);
        WritePrivate(path, pending, false);
        return new VmRuntimeReservation(path, pending);
    }

    internal void RecordProcess(Process process)
    {
        // Taken from the exact Process.Start result, not a process-name/PID scan.
        RecordIdentity(process.Id, process.StartTime.ToUniversalTime().Ticks);
    }

    internal void RecordIdentity(int pid, long startTicks)
    {
        if (_cleared || pid <= 0 || startTicks <= 0 || Read(_path).Session != _pending.Session)
            throw new InvalidOperationException("The VM reservation could not be updated safely.");
        WritePrivate(_path, _pending with { Pid = pid, StartUtcTicks = startTicks }, true);
    }

    internal void ClearAfterConfirmedExit()
    {
        if (_cleared) return;
        if (Read(_path).Session != _pending.Session)
            throw new InvalidOperationException("The VM reservation belongs to a different session.");
        File.Delete(_path);
        _cleared = true;
    }

    private static bool ProcessDefinitelyGone(Identity identity)
    {
        try
        {
            using var process = Process.GetProcessById(identity.Pid!.Value);
            return process.HasExited;
        }
        catch (ArgumentException) { return true; } // no such PID
        catch { return false; } // access denied/unknown: fail closed
    }

    private static Identity Read(string path)
    {
        using var input = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
        if (input.Length > 16 * 1024) throw new InvalidDataException("VM reservation is invalid.");
        var identity = JsonSerializer.Deserialize<Identity>(input);
        if (identity == null || !Guid.TryParseExact(identity.Session, "N", out _) ||
            string.IsNullOrWhiteSpace(identity.Disk) || !Path.IsPathFullyQualified(identity.Disk))
            throw new InvalidDataException("VM reservation is invalid.");
        return identity;
    }

    private static void WritePrivate(string path, Identity identity, bool overwrite)
    {
        // Existing helper writes 0600/owner-only ACL, flushes before publication.
        string? temporary = null;
        try
        {
            temporary = VmHostSafety.CreateSecretFile(JsonSerializer.Serialize(identity), Path.GetDirectoryName(path));
            File.Move(temporary, path, overwrite);
            temporary = null;
        }
        finally { VmHostSafety.WipeSecretFile(temporary); }
    }
}

internal static class VmShutdownPolicy
{
    internal static async Task<bool> WaitForGracefulExitAsync(Func<CancellationToken, Task> requestShutdown,
        Func<CancellationToken, Task> waitForExit, Func<bool> isAlive, TimeSpan grace)
    {
        if (!isAlive()) return true;
        using var deadline = new CancellationTokenSource(grace);
        try
        {
            await requestShutdown(deadline.Token);
            if (isAlive()) await waitForExit(deadline.Token);
        }
        catch (OperationCanceledException) when (deadline.IsCancellationRequested) { }
        return !isAlive();
    }
}

internal sealed class VmShutdownTimeoutException() : InvalidOperationException(
    "Android did not shut down within 45 seconds. QEMU is still running and its vault remains locked. A forced stop can lose unsaved guest data.");
