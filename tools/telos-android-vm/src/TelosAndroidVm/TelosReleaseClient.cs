using System.Net;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

internal static class TelosReleaseVersion
{
    internal static bool TryParseVersion(string? text, out Version version)
    {
        version = new Version(0, 0, 0);
        if (text == null || !Regex.IsMatch(text, @"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$",
                RegexOptions.CultureInvariant) || !Version.TryParse(text, out var parsed)) return false;
        version = parsed; return true;
    }
    internal static bool TryParseAndroidTag(string? text, out Version version)
    {
        version = new Version(0, 0, 0);
        return text?.StartsWith("v", StringComparison.Ordinal) == true && TryParseVersion(text[1..], out version);
    }
    internal static bool TryParseDesktopTag(string? text, out Version version)
    {
        version = new Version(0, 0, 0);
        if (text == null) return false;
        var match = Regex.Match(text, @"^desktop-v(2\.0\.[0-9]+)-[0-9a-f]{40}$", RegexOptions.CultureInvariant);
        return match.Success && TryParseVersion(match.Groups[1].Value, out version) &&
            version.Build is > 0 and < 65535;
    }
    internal static bool IsSha256(string? text) => text?.Length == 64 && text.All(Uri.IsHexDigit);

    // Prior host builds used the Android tag as assembly version (1.x).
    // New desktop releases use their own 2.0.N lane; migration is explicitly
    // an update even if an old build's inherited patch number was larger.
    internal static bool IsDesktopUpdate(Version running, Version offered) =>
        offered.Major == 2 && (running.Major < 2 || offered > running);
}

internal sealed record TelosReleaseAsset(Version Version, string Tag, string Name, Uri Url,
    long Size, string? Digest, Uri? ChecksumsUrl);

internal sealed record TelosReleaseSelection(TelosReleaseAsset? AndroidApk, Version? NewestAndroid,
    TelosReleaseAsset? Desktop, TelosReleaseAsset? PrebuiltBaseAsset, bool DesktopDiscoveryIncomplete = false);

/// <summary>Unauthenticated, bounded discovery and downloads from the one official repository.</summary>
internal sealed class TelosReleaseClient(HttpClient client)
{
    internal const string ApiRoot = "https://api.github.com/repos/koukomin/Telos-Launcher/releases";
    internal const string WebRoot = "https://github.com/koukomin/Telos-Launcher/releases";
    private const int PageSize = 100;
    private const int MaxPages = 8;
    private const int MaxHostTagLookups = 24;
    private const string GitApiRoot = "https://api.github.com/repos/koukomin/Telos-Launcher/git";
    private const int MaxJsonBytes = 16 * 1024 * 1024;
    private const int MaxChecksumsBytes = 256 * 1024;
    internal const long MaxDesktopBytes = 4L * 1024 * 1024 * 1024;
    private static readonly HashSet<string> RedirectHosts = new(StringComparer.OrdinalIgnoreCase)
    {
        "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
        "github-releases.githubusercontent.com"
    };

    internal static HttpClient CreateHttpClient(TimeSpan timeout)
    {
        var handler = new HttpClientHandler { AllowAutoRedirect = false, UseCookies = false };
        var client = new HttpClient(handler) { Timeout = timeout };
        client.DefaultRequestHeaders.UserAgent.Add(new ProductInfoHeaderValue("TelosAndroidVm", "2.0"));
        client.DefaultRequestHeaders.Accept.Add(new MediaTypeWithQualityHeaderValue("application/vnd.github+json"));
        return client;
    }

    internal static string ApkName(string abi) => abi switch
    {
        "arm64-v8a" => "telos-arm64-v8a.apk",
        "x86_64" => "telos-x86_64.apk",
        _ => throw new InvalidDataException("Unsupported guest ABI."),
    };

    internal async Task<TelosReleaseSelection> FindAsync(string abi, string? hostRid, CancellationToken ct = default)
    {
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(TimeSpan.FromSeconds(90));
        var token = deadline.Token;
        string apkName = ApkName(abi);
        TelosReleaseAsset? android = null;
        Version? newestAndroid = null;
        TelosReleaseAsset? prebuilt = null;

        void AcceptAndroid(JsonElement item)
        {
            if (item.ValueKind != JsonValueKind.Object || !Published(item)) return;
            string? tag = String(item, "tag_name");
            bool isAndroid = TelosReleaseVersion.TryParseAndroidTag(tag, out var version) &&
                item.TryGetProperty("prerelease", out var pre) && pre.ValueKind == JsonValueKind.False;
            if (!isAndroid) return;
            if (newestAndroid == null || version > newestAndroid) newestAndroid = version;
            var apk = FindAsset(item, tag!, version, n => n == apkName, TelosApkVerifier.MaxApkBytes);
            if (apk != null && (android == null || apk.Version > android.Version))
            {
                android = apk;
                string guest = abi == "arm64-v8a" ? "arm64" : "x86_64";
                prebuilt = FindAsset(item, tag!, version, n => n == $"android-base-{guest}.qcow2",
                    MaxDesktopBytes);
            }
        }

        // Guest selection keeps the existing latest/compatible Android lane.
        // Never scan Android releases simply to find an independently published host.
        using (var latest = await GetAsync(new Uri(ApiRoot + "/latest"), api: true, token))
        {
            if (latest.StatusCode != HttpStatusCode.NotFound)
            {
                EnsureSuccess(latest);
                using var doc = JsonDocument.Parse(await ReadBoundedAsync(latest, MaxJsonBytes, token));
                AcceptAndroid(doc.RootElement);
            }
        }
        if (android == null)
        {
            for (int page = 1; page <= MaxPages; page++)
            {
                using var response = await GetAsync(new Uri($"{ApiRoot}?per_page={PageSize}&page={page}"), api: true, token);
                EnsureSuccess(response);
                using var doc = JsonDocument.Parse(await ReadBoundedAsync(response, MaxJsonBytes, token));
                if (doc.RootElement.ValueKind != JsonValueKind.Array)
                    throw new InvalidDataException("GitHub release list is invalid.");
                foreach (var item in doc.RootElement.EnumerateArray()) AcceptAndroid(item);
                if (android != null || doc.RootElement.GetArrayLength() < PageSize) break;
            }
        }
        if (hostRid == null) return new TelosReleaseSelection(android, newestAndroid, null, prebuilt);

        // A host can be months older than every Android release in those pages.
        // The official Git reference index is independent of release creation date.
        try
        {
            var (desktop, incomplete) = await FindDesktopByRefsAsync(hostRid, token);
            return new TelosReleaseSelection(android, newestAndroid, desktop, prebuilt, incomplete);
        }
        catch (HttpRequestException ex) when ((int?)ex.StatusCode == 429)
        {
            // Do not immediately spend extra requests after an explicit rate limit.
            return new TelosReleaseSelection(android, newestAndroid, null, prebuilt, true);
        }
        catch (Exception ex) when (!ct.IsCancellationRequested && IsDiscoveryFailure(ex))
        {
            // Compatibility fallback if the matching-ref endpoint is unavailable.
            // Verify each candidate's exact lightweight ref independently; never
            // accept a release's target_commitish or a URL as a substitute.
            try
            {
                var (desktop, incomplete) = await FindDesktopInRecentReleasesAsync(hostRid, token);
                return new TelosReleaseSelection(android, newestAndroid, desktop, prebuilt, incomplete);
            }
            catch (Exception fallback) when (!ct.IsCancellationRequested && IsDiscoveryFailure(fallback))
            {
                // A failed host query must not discard an already known Android release.
                return new TelosReleaseSelection(android, newestAndroid, null, prebuilt, true);
            }
        }
    }

    private static bool IsDiscoveryFailure(Exception ex) =>
        ex is HttpRequestException or OperationCanceledException or IOException or InvalidDataException or JsonException;

    private static bool HasVerifiedDesktopRef(JsonElement item, string tag)
    {
        if (item.ValueKind != JsonValueKind.Object || String(item, "ref") != "refs/tags/" + tag ||
            !TelosReleaseVersion.TryParseDesktopTag(tag, out _) ||
            !item.TryGetProperty("object", out var target) || target.ValueKind != JsonValueKind.Object)
            return false;
        // The host publisher creates a lightweight tag at the source commit.
        return String(target, "type") == "commit" && String(target, "sha") == tag[^40..];
    }

    private static TelosReleaseAsset? FindDesktopAsset(JsonElement item, string tag, Version version, string hostRid)
    {
        if (item.ValueKind != JsonValueKind.Object || !Published(item) || String(item, "tag_name") != tag)
            return null;
        // Only exact host package names, with the independent version embedded.
        string stem = $"telos-android-vm-{hostRid}-{version}";
        string preferred = hostRid.StartsWith("win-", StringComparison.Ordinal) ? stem + "-setup.exe" :
            hostRid.StartsWith("osx-", StringComparison.Ordinal) ? stem + ".dmg" :
            hostRid.StartsWith("linux-", StringComparison.Ordinal) ? stem + ".AppImage" : "";
        string portable = hostRid.StartsWith("win-", StringComparison.Ordinal) ? stem + "-portable.zip" :
            hostRid.StartsWith("linux-", StringComparison.Ordinal) ? stem + "-portable.tar.gz" : "";
        if (preferred.Length == 0) return null;
        return FindAsset(item, tag, version, n => n == preferred, MaxDesktopBytes)
            ?? (portable.Length == 0 ? null : FindAsset(item, tag, version, n => n == portable, MaxDesktopBytes));
    }

    private async Task<(TelosReleaseAsset? Asset, bool Incomplete)> FindDesktopByRefsAsync(
        string hostRid, CancellationToken ct)
    {
        using var response = await GetAsync(new Uri(GitApiRoot + "/matching-refs/tags/desktop-v"), api: true, ct);
        EnsureSuccess(response);
        using var doc = JsonDocument.Parse(await ReadBoundedAsync(response, MaxJsonBytes, ct));
        if (doc.RootElement.ValueKind != JsonValueKind.Array)
            throw new InvalidDataException("GitHub host tag index is invalid.");
        var tags = new Dictionary<string, Version>(StringComparer.Ordinal);
        bool incomplete = false;
        foreach (var item in doc.RootElement.EnumerateArray())
        {
            if (item.ValueKind != JsonValueKind.Object) continue;
            const string prefix = "refs/tags/";
            string? reference = String(item, "ref");
            if (reference == null || !reference.StartsWith(prefix, StringComparison.Ordinal)) continue;
            string tag = reference[prefix.Length..];
            if (!TelosReleaseVersion.TryParseDesktopTag(tag, out var version)) continue;
            if (!HasVerifiedDesktopRef(item, tag)) { incomplete = true; continue; }
            tags[tag] = version;
        }
        int lookedUp = 0;
        foreach (var group in tags.GroupBy(x => x.Value).OrderByDescending(x => x.Key))
        {
            // Run number is unique by design. Conflicting same-version tags
            // cannot be ordered reliably; never offer an arbitrary package.
            if (group.Count() != 1) { incomplete = true; continue; }
            if (lookedUp++ >= MaxHostTagLookups) return (null, true);
            string tag = group.Single().Key;
            using var release = await GetAsync(new Uri(ApiRoot + "/tags/" + tag), api: true, ct);
            if (release.StatusCode == HttpStatusCode.NotFound) continue; // tag not published yet
            EnsureSuccess(release);
            using var releaseDoc = JsonDocument.Parse(await ReadBoundedAsync(release, MaxJsonBytes, ct));
            if (releaseDoc.RootElement.ValueKind != JsonValueKind.Object || String(releaseDoc.RootElement, "tag_name") != tag)
                throw new InvalidDataException("GitHub returned a different host release tag.");
            var asset = FindDesktopAsset(releaseDoc.RootElement, tag, group.Key, hostRid);
            if (asset != null) return (asset, incomplete);
        }
        return (null, incomplete);
    }

    private async Task<(TelosReleaseAsset? Asset, bool Incomplete)> FindDesktopInRecentReleasesAsync(
        string hostRid, CancellationToken ct)
    {
        var candidates = new Dictionary<string, TelosReleaseAsset>(StringComparer.Ordinal);
        // Fallback is deliberately bounded. Report incomplete discovery if old
        // host tags may not be represented rather than claim no update exists.
        bool incomplete = false;
        for (int page = 1; page <= MaxPages; page++)
        {
            using var response = await GetAsync(new Uri($"{ApiRoot}?per_page={PageSize}&page={page}"), api: true, ct);
            EnsureSuccess(response);
            using var doc = JsonDocument.Parse(await ReadBoundedAsync(response, MaxJsonBytes, ct));
            if (doc.RootElement.ValueKind != JsonValueKind.Array)
                throw new InvalidDataException("GitHub release list is invalid.");
            foreach (var item in doc.RootElement.EnumerateArray())
            {
                if (item.ValueKind != JsonValueKind.Object) continue;
                string? tag = String(item, "tag_name");
                if (!TelosReleaseVersion.TryParseDesktopTag(tag, out var version)) continue;
                var candidate = FindDesktopAsset(item, tag!, version, hostRid);
                if (candidate != null) candidates[tag!] = candidate;
            }
            if (doc.RootElement.GetArrayLength() < PageSize) break;
            if (page == MaxPages) incomplete = true;
        }
        int lookedUp = 0;
        foreach (var group in candidates.Values.GroupBy(x => x.Version).OrderByDescending(x => x.Key))
        {
            if (group.Count() != 1) { incomplete = true; continue; }
            if (lookedUp++ >= MaxHostTagLookups) return (null, true);
            var candidate = group.Single();
            using var reference = await GetAsync(new Uri(GitApiRoot + "/ref/tags/" + candidate.Tag), api: true, ct);
            if (reference.StatusCode == HttpStatusCode.NotFound) { incomplete = true; continue; }
            EnsureSuccess(reference);
            using var doc = JsonDocument.Parse(await ReadBoundedAsync(reference, MaxJsonBytes, ct));
            if (HasVerifiedDesktopRef(doc.RootElement, candidate.Tag)) return (candidate, incomplete);
            incomplete = true;
        }
        return (null, incomplete);
    }

    private static bool Published(JsonElement item) =>
        item.TryGetProperty("draft", out var draft) && draft.ValueKind == JsonValueKind.False &&
        DateTimeOffset.TryParse(String(item, "published_at"), out _);

    private static string? String(JsonElement item, string key) =>
        item.TryGetProperty(key, out var value) && value.ValueKind == JsonValueKind.String ? value.GetString() : null;

    private static TelosReleaseAsset? FindAsset(JsonElement item, string tag, Version version,
        Func<string, bool> matches, long maximum)
    {
        if (!item.TryGetProperty("assets", out var assets) || assets.ValueKind != JsonValueKind.Array)
            return null;
        Uri? checksums = null;
        TelosReleaseAsset? found = null;
        foreach (var asset in assets.EnumerateArray())
        {
            string? name = String(asset, "name");
            if (name == null) continue;
            bool wanted = matches(name), sums = name == "SHA256SUMS.txt";
            if (!wanted && !sums) continue;
            var expected = new Uri($"{WebRoot}/download/{tag}/{name}");
            // Do not fetch a URL supplied by an untrusted release response.
            if (!Uri.TryCreate(String(asset, "browser_download_url"), UriKind.Absolute, out var supplied) ||
                !IsExactOfficialAsset(supplied, tag, name)) continue;
            if (sums) { checksums = expected; continue; }
            if (!asset.TryGetProperty("size", out var sz) || !sz.TryGetInt64(out long size) ||
                size <= 0 || size > maximum) continue;
            string? digest = String(asset, "digest");
            if (digest != null)
            {
                if (!digest.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase) ||
                    !TelosReleaseVersion.IsSha256(digest[7..])) continue;
                digest = digest[7..].ToLowerInvariant();
            }
            if (found != null) throw new InvalidDataException("Duplicate matching release assets.");
            found = new TelosReleaseAsset(version, tag, name, expected, size, digest, null);
        }
        return found == null ? null : found with { ChecksumsUrl = checksums };
    }

    internal static bool IsExactOfficialAsset(Uri uri, string tag, string name)
    {
        if (uri.Scheme != Uri.UriSchemeHttps || !uri.IsDefaultPort || uri.UserInfo.Length != 0 ||
            !uri.Host.Equals("github.com", StringComparison.OrdinalIgnoreCase) ||
            uri.Query.Length != 0 || uri.Fragment.Length != 0) return false;
        var parts = uri.AbsolutePath.TrimStart('/').Split('/');
        return parts.Length == 6 &&
            parts[0].Equals("koukomin", StringComparison.OrdinalIgnoreCase) &&
            parts[1].Equals("Telos-Launcher", StringComparison.OrdinalIgnoreCase) &&
            parts[2] == "releases" && parts[3] == "download" &&
            parts[4] == tag && parts[5] == name;
    }

    internal async Task<string> ResolveSha256Async(TelosReleaseAsset asset, CancellationToken ct = default)
    {
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(TimeSpan.FromSeconds(30));
        var token = deadline.Token;
        string? apiDigest = asset.Digest, listedDigest = null;
        if (asset.ChecksumsUrl != null)
        {
            if (!IsExactOfficialAsset(asset.ChecksumsUrl, asset.Tag, "SHA256SUMS.txt"))
                throw new InvalidDataException("Checksum URL is not the selected release.");
            try
            {
                using var response = await GetAsync(asset.ChecksumsUrl, api: false, token);
                EnsureSuccess(response);
                string sums = new UTF8Encoding(false, true).GetString(await ReadBoundedAsync(response, MaxChecksumsBytes, token));
                listedDigest = ParseChecksum(sums, asset.Name);
            }
            catch (HttpRequestException) when (apiDigest != null) { /* API digest independently available. */ }
            catch (OperationCanceledException) when (!ct.IsCancellationRequested && apiDigest != null) { }
        }
        if (listedDigest != null && apiDigest != null &&
            !listedDigest.Equals(apiDigest, StringComparison.OrdinalIgnoreCase))
            throw new InvalidDataException("Release checksum and GitHub asset digest disagree.");
        string? digest = listedDigest ?? apiDigest;
        if (!TelosReleaseVersion.IsSha256(digest))
            throw new InvalidDataException("Release asset lacks a trustworthy SHA-256 digest.");
        return digest!.ToLowerInvariant();
    }

    internal static string? ParseChecksum(string sums, string filename)
    {
        string? found = null;
        foreach (string line in sums.Split('\n'))
        {
            // GNU sha256sum format: 64 hex, two spaces OR space+*, exact basename.
            var match = Regex.Match(line.TrimEnd('\r'), @"^([0-9a-fA-F]{64})[ \t]+\*?([^\r\n]+)$",
                RegexOptions.CultureInvariant);
            if (!match.Success) continue;
            string name = match.Groups[2].Value;
            if (name != filename && name != "./" + filename) continue;
            if (found != null) throw new InvalidDataException("Duplicate release checksum entries.");
            found = match.Groups[1].Value.ToLowerInvariant();
        }
        return found;
    }

    // Write only to caller's unique temporary path. A separate verified,
    // atomic promotion follows after checks (including APK signature/manifest).
    internal async Task DownloadToTemporaryAsync(TelosReleaseAsset asset, string sha256, string temporaryPath,
        IProgress<(double Percent, string Status)>? progress, CancellationToken ct = default)
    {
        if (!IsExactOfficialAsset(asset.Url, asset.Tag, asset.Name) ||
            !TelosReleaseVersion.IsSha256(sha256) || asset.Size <= 0 || asset.Size > MaxDesktopBytes)
            throw new InvalidDataException("Asset download metadata is invalid.");
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(asset.Name.EndsWith(".apk", StringComparison.Ordinal) ? TimeSpan.FromMinutes(15) : TimeSpan.FromHours(2));
        var token = deadline.Token;
        bool created = false;
        try
        {
            using var response = await GetAsync(asset.Url, api: false, token);
            EnsureSuccess(response);
            if (response.Content.Headers.ContentLength is long length && length != asset.Size)
                throw new InvalidDataException("Asset Content-Length differs from its release size.");
            using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
            await using var remote = await response.Content.ReadAsStreamAsync(token);
            await using var output = new FileStream(temporaryPath, FileMode.CreateNew, FileAccess.Write,
                FileShare.None, 128 * 1024, FileOptions.Asynchronous);
            created = true;
            var buffer = new byte[128 * 1024]; long received = 0; int n;
            var lastReport = DateTime.UtcNow;
            while ((n = await remote.ReadAsync(buffer, token)) != 0)
            {
                received += n;
                if (received > asset.Size) throw new InvalidDataException("Asset exceeded published size.");
                hash.AppendData(buffer, 0, n);
                await output.WriteAsync(buffer.AsMemory(0, n), token);
                if ((DateTime.UtcNow - lastReport).TotalMilliseconds >= 250)
                {
                    progress?.Report((received * 95d / asset.Size,
                        $"Downloading {asset.Name}: {received / 1048576d:F1} / {asset.Size / 1048576d:F1} MB"));
                    lastReport = DateTime.UtcNow;
                }
            }
            if (received != asset.Size) throw new InvalidDataException("Asset download is incomplete.");
            if (!CryptographicOperations.FixedTimeEquals(hash.GetHashAndReset(), Convert.FromHexString(sha256)))
                throw new InvalidDataException("Downloaded asset SHA-256 differs from release metadata.");
            output.Flush(flushToDisk: true);
            progress?.Report((95, "Download checksum validated."));
        }
        catch
        {
            try { if (created && File.Exists(temporaryPath)) File.Delete(temporaryPath); } catch { }
            throw;
        }
    }

    private async Task<HttpResponseMessage> GetAsync(Uri uri, bool api, CancellationToken ct)
    {
        for (int redirects = 0; redirects < 6; redirects++)
        {
            bool hostAllowed = api ? uri.Host.Equals("api.github.com", StringComparison.OrdinalIgnoreCase) :
                RedirectHosts.Contains(uri.Host);
            if (!hostAllowed || uri.Scheme != Uri.UriSchemeHttps || !uri.IsDefaultPort ||
                uri.UserInfo.Length != 0 || uri.Fragment.Length != 0)
                throw new InvalidDataException("Release redirect is not an allowed HTTPS origin.");
            using var request = new HttpRequestMessage(HttpMethod.Get, uri);
            if (!api)
            {
                request.Headers.Accept.Clear();
                request.Headers.Accept.Add(new MediaTypeWithQualityHeaderValue("application/octet-stream"));
            }
            HttpResponseMessage response;
            try { response = await client.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, ct); }
            catch (HttpRequestException ex) { throw new HttpRequestException("GitHub release network request failed.", null, ex.StatusCode); }
            int status = (int)response.StatusCode;
            if (status is 301 or 302 or 303 or 307 or 308)
            {
                var location = response.Headers.Location;
                response.Dispose();
                if (location == null) throw new InvalidDataException("Release redirect has no destination.");
                uri = location.IsAbsoluteUri ? location : new Uri(uri, location);
                continue;
            }
            return response;
        }
        throw new InvalidDataException("Too many release redirects.");
    }

    private static void EnsureSuccess(HttpResponseMessage response)
    {
        // Do not include signed redirect URLs/query strings in errors or logs.
        if (!response.IsSuccessStatusCode)
            throw new HttpRequestException($"GitHub release request failed (HTTP {(int)response.StatusCode}).",
                null, response.StatusCode);
    }

    private static async Task<byte[]> ReadBoundedAsync(HttpResponseMessage response, int maximum, CancellationToken ct)
    {
        if (response.Content.Headers.ContentLength is long size && size > maximum)
            throw new InvalidDataException("Release response exceeded size limit.");
        await using var input = await response.Content.ReadAsStreamAsync(ct);
        using var output = new MemoryStream(); var buffer = new byte[64 * 1024]; int n;
        while ((n = await input.ReadAsync(buffer, ct)) != 0)
        {
            if (output.Length + n > maximum) throw new InvalidDataException("Release response exceeded size limit.");
            output.Write(buffer, 0, n);
        }
        return output.ToArray();
    }
}
