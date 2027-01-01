namespace Telos.AndroidVm;

/// <summary>Verified guest APKs are content-addressed, never read from a host-bundled APK.</summary>
internal static class TelosGuestApkCache
{
    internal sealed record CachedApk(string Path, TelosApkVerifier.Identity Identity);
    internal sealed record Candidate(string Path, Version Version, string Sha256);
    private static readonly SemaphoreSlim Gate = new(1, 1);

    private static string DirectoryFor(string dataRoot, string abi)
    {
        _ = TelosReleaseClient.ApkName(abi); // validates ABI before deriving a path
        return Path.Combine(dataRoot, "updates", "verified-telos", abi);
    }

    private static IReadOnlyList<Candidate> Candidates(string dataRoot, string abi)
    {
        string dir = DirectoryFor(dataRoot, abi);
        if (!Directory.Exists(dir)) return [];
        var candidates = new List<Candidate>();
        foreach (var path in Directory.EnumerateFiles(dir, "v*.apk", SearchOption.TopDirectoryOnly))
        {
            string name = Path.GetFileNameWithoutExtension(path);
            int separator = name.LastIndexOf('-');
            if (separator <= 0 ||
                !TelosReleaseVersion.TryParseAndroidTag(name[..separator], out var version) ||
                !TelosReleaseVersion.IsSha256(name[(separator + 1)..])) continue;
            candidates.Add(new Candidate(path, version, name[(separator + 1)..].ToLowerInvariant()));
        }
        return candidates.OrderByDescending(c => c.Version).ThenBy(c => c.Sha256, StringComparer.Ordinal).ToList();
    }

    // Existence for setup display only; never use this unverified path for installation.
    internal static string? CachedCandidatePath(string dataRoot, string abi) =>
        Candidates(dataRoot, abi).FirstOrDefault()?.Path;

    internal static async Task<CachedApk?> LastVerifiedAsync(string dataRoot, string abi, Action<string>? log,
        CancellationToken ct = default)
    {
        foreach (var candidate in Candidates(dataRoot, abi))
        {
            ct.ThrowIfCancellationRequested();
            try
            {
                var identity = await Task.Run(() => TelosApkVerifier.VerifyOfficial(candidate.Path,
                    candidate.Version.ToString(3), abi, candidate.Sha256, ct), ct).ConfigureAwait(false);
                return new CachedApk(candidate.Path, identity);
            }
            catch (Exception ex) when (ex is IOException or InvalidDataException or UnauthorizedAccessException or
                System.Security.Cryptography.CryptographicException or FormatException or ArgumentException)
            {
                log?.Invoke($"Cached Telos v{candidate.Version} rejected; not using it.");
            }
        }
        return null;
    }

    internal static async Task<CachedApk?> ResolvePendingAsync(string dataRoot, string abi, string? version,
        string? sha256, CancellationToken ct = default)
    {
        if (!TelosReleaseVersion.TryParseVersion(version, out var parsed) || !TelosReleaseVersion.IsSha256(sha256))
            return null;
        string path = Path.Combine(DirectoryFor(dataRoot, abi), $"v{parsed}-{sha256!.ToLowerInvariant()}.apk");
        if (!File.Exists(path)) return null;
        try
        {
            var identity = await Task.Run(() => TelosApkVerifier.VerifyOfficial(path, parsed.ToString(3),
                abi, sha256, ct), ct).ConfigureAwait(false);
            return new CachedApk(path, identity);
        }
        catch (Exception ex) when (ex is IOException or InvalidDataException or UnauthorizedAccessException or
            System.Security.Cryptography.CryptographicException or FormatException or ArgumentException)
        { return null; }
    }

    internal static async Task<CachedApk> GetVerifiedAsync(string dataRoot, string abi, TelosReleaseAsset asset,
        TelosReleaseClient client, IProgress<(double Percent, string Status)>? progress,
        CancellationToken ct = default)
    {
        if (asset.Name != TelosReleaseClient.ApkName(abi) || asset.Size <= 0 ||
            asset.Size > TelosApkVerifier.MaxApkBytes ||
            !TelosReleaseVersion.TryParseAndroidTag(asset.Tag, out var tagVersion) || tagVersion != asset.Version)
            throw new InvalidDataException("Release does not contain the exact guest APK.");
        await Gate.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            string sha = await client.ResolveSha256Async(asset, ct).ConfigureAwait(false);
            string version = asset.Version.ToString(3);
            string dir = DirectoryFor(dataRoot, abi);
            Directory.CreateDirectory(dir);
            string destination = Path.Combine(dir, $"v{version}-{sha}.apk");
            if (File.Exists(destination))
            {
                try
                {
                    var existing = await Task.Run(() => TelosApkVerifier.VerifyOfficial(destination, version, abi,
                        sha, ct), ct).ConfigureAwait(false);
                    if (existing.SizeBytes != asset.Size) throw new InvalidDataException("Cache size mismatch.");
                    progress?.Report((100, $"Verified cached Telos v{version}."));
                    return new CachedApk(destination, existing);
                }
                catch (Exception ex) when (ex is IOException or InvalidDataException or UnauthorizedAccessException or
                    System.Security.Cryptography.CryptographicException or FormatException or ArgumentException)
                {
                    // A corrupted cache entry must not shadow a fresh official download.
                    // Keep the old contents untouched until the verified replacement is ready.
                }
            }

            string temporary = Path.Combine(dir, $".download-{Guid.NewGuid():N}.partial");
            try
            {
                await client.DownloadToTemporaryAsync(asset, sha, temporary, progress, ct).ConfigureAwait(false);
                progress?.Report((96, "Verifying Telos release signer, package, version and native ABI..."));
                var identity = await Task.Run(() => TelosApkVerifier.VerifyOfficial(temporary, version, abi,
                    sha, ct), ct).ConfigureAwait(false);
                if (identity.SizeBytes != asset.Size) throw new InvalidDataException("APK size mismatch.");
                ct.ThrowIfCancellationRequested();
                File.Move(temporary, destination, overwrite: true);
                progress?.Report((100, $"Telos v{version} verified and cached."));
                return new CachedApk(destination, identity);
            }
            finally
            {
                try { if (File.Exists(temporary)) File.Delete(temporary); } catch { }
            }
        }
        finally { Gate.Release(); }
    }

    // Only prune our own content-addressed cache entries, never local/legacy
    // APKs; keep current and one previous version for an offline recovery.
    // Called after the guest has confirmed installation (not on download).
    internal static void PruneAfterInstall(string dataRoot, string abi, string activePath)
    {
        var entries = Candidates(dataRoot, abi);
        var keep = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { activePath };
        foreach (var entry in entries.Take(2)) keep.Add(entry.Path);
        foreach (var entry in entries)
            if (!keep.Contains(entry.Path))
                try { File.Delete(entry.Path); } catch { }
    }
}
