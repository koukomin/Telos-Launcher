using System.IO;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Telos.AndroidVm;

public sealed class TelosUpdateInfo
{
    public bool Available { get; set; }
    public string LatestVersion { get; set; } = string.Empty;
    public string? ApkUrl { get; set; }
    public string? PortableZipUrl { get; set; }
    public string? SetupExeUrl { get; set; }
    public string ReleaseUrl { get; set; } = "https://github.com/koukomin/Telos-Launcher/releases";
}

public sealed class AndroidUpdateInfo
{
    public bool Available { get; set; }
    public string Channel { get; set; } = "stable";
    public string Id { get; set; } = string.Empty;
    public string Version { get; set; } = string.Empty;
    public string IsoUrl { get; set; } = string.Empty;
    public string? ExpectedSha256 { get; set; }
}

public static class UpdateEngine
{
    private const string TelosReleasesLatestApi = "https://api.github.com/repos/koukomin/Telos-Launcher/releases/latest";

    private static HttpClient CreateClient(TimeSpan timeout)
    {
        var client = new HttpClient { Timeout = timeout };
        client.DefaultRequestHeaders.UserAgent.Add(new ProductInfoHeaderValue("TelosAndroidVm", "1.0"));
        client.DefaultRequestHeaders.Accept.Add(new MediaTypeWithQualityHeaderValue("application/vnd.github+json"));
        return client;
    }

    public static async Task<TelosUpdateInfo> CheckTelosUpdateAsync(VmConfig cfg)
    {
        using var client = CreateClient(TimeSpan.FromSeconds(20));
        var json = await client.GetStringAsync(TelosReleasesLatestApi);
        using var doc = JsonDocument.Parse(json);
        var root = doc.RootElement;
        var tag = root.GetProperty("tag_name").GetString() ?? "v0.0.0";
        var latestVer = tag.TrimStart('v', 'V');
        var info = new TelosUpdateInfo
        {
            LatestVersion = latestVer,
            Available = CompareVersions(latestVer, cfg.CurrentTelosVersion) > 0,
            ReleaseUrl = root.TryGetProperty("html_url", out var urlEl)
                ? (urlEl.GetString() ?? "https://github.com/koukomin/Telos-Launcher/releases")
                : "https://github.com/koukomin/Telos-Launcher/releases"
        };

        if (root.TryGetProperty("assets", out var assets) && assets.ValueKind == JsonValueKind.Array)
        {
            foreach (var asset in assets.EnumerateArray())
            {
                var name = asset.GetProperty("name").GetString() ?? string.Empty;
                var dl = asset.GetProperty("browser_download_url").GetString();
                if (name.Equals("telos-x86_64.apk", StringComparison.OrdinalIgnoreCase))
                    info.ApkUrl = dl;
                else if (name.StartsWith("telos-android-vm-windows-x64-", StringComparison.OrdinalIgnoreCase) && name.EndsWith("-portable.zip", StringComparison.OrdinalIgnoreCase))
                    info.PortableZipUrl = dl;
                else if (name.StartsWith("telos-android-vm-windows-x64-", StringComparison.OrdinalIgnoreCase) && name.EndsWith("-setup.exe", StringComparison.OrdinalIgnoreCase))
                    info.SetupExeUrl = dl;
            }
        }
        return info;
    }

    public static async Task<AndroidUpdateInfo> CheckAndroidUpdateAsync(VmConfig cfg)
    {
        var lockPath = Path.Combine(ConfigStore.AppBaseDir, "android.lock.json");
        var channel = cfg.AndroidChannel == "beta" ? "beta" : "stable";

        // 1. Live check against SourceForge RSS for newer official BlissOS x86_64 ISO
        try
        {
            var rssUrl = channel == "beta"
                ? "https://sourceforge.net/projects/blissos-dev/rss?path=/Official"
                : "https://sourceforge.net/projects/blissos-x86/rss?path=/Official/BlissOS16/FOSS/Generic";

            using var client = CreateClient(TimeSpan.FromSeconds(20));
            var xml = await client.GetStringAsync(rssUrl);
            var match = Regex.Match(xml, @"<title><!\[CDATA\[[^\]]*(Bliss[^\]]*x86_64[^\]]*\.iso)\]\]></title>", RegexOptions.IgnoreCase);
            var linkMatch = Regex.Match(xml, @"<link>(https://sourceforge\.net/projects/[^<]*x86_64[^<]*\.iso/download)</link>", RegexOptions.IgnoreCase);
            if (match.Success && linkMatch.Success)
            {
                var filename = match.Groups[1].Value.Trim();
                var id = Path.GetFileNameWithoutExtension(filename);
                var dlUrl = linkMatch.Groups[1].Value.Trim();
                var verMatch = Regex.Match(filename, @"v?(\d+\.\d+(?:\.\d+)?)");
                var ver = verMatch.Success ? verMatch.Groups[1].Value : "latest";
                return new AndroidUpdateInfo
                {
                    Channel = channel,
                    Id = id,
                    Version = ver,
                    IsoUrl = dlUrl,
                    Available = !string.Equals(id, cfg.CurrentAndroidId, StringComparison.OrdinalIgnoreCase)
                };
            }
        }
        catch
        {
            // Fall through to local lockfile fallback
        }

        // 2. Fallback to bundled android.lock.json
        if (File.Exists(lockPath))
        {
            using var doc = JsonDocument.Parse(await File.ReadAllTextAsync(lockPath));
            var ch = doc.RootElement.GetProperty("channels").GetProperty("stable");
            var id = ch.GetProperty("id").GetString() ?? cfg.CurrentAndroidId;
            var ver = ch.GetProperty("version").GetString() ?? cfg.CurrentAndroidVersion;
            var url = ch.GetProperty("url").GetString() ?? string.Empty;
            var sha = ch.TryGetProperty("sha256", out var s) ? s.GetString() : null;
            return new AndroidUpdateInfo
            {
                Channel = "stable",
                Id = id,
                Version = ver,
                IsoUrl = url,
                ExpectedSha256 = sha,
                Available = !string.Equals(id, cfg.CurrentAndroidId, StringComparison.OrdinalIgnoreCase)
            };
        }

        return new AndroidUpdateInfo { Channel = channel, Id = cfg.CurrentAndroidId, Version = cfg.CurrentAndroidVersion, Available = false };
    }

    public static async Task DownloadFileWithProgressAsync(
        string url,
        string destinationPath,
        string? expectedSha256,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(destinationPath)!);
        var tempFile = destinationPath + ".partial";
        using var client = CreateClient(TimeSpan.FromHours(2));
        using var response = await client.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct);
        response.EnsureSuccessStatusCode();

        var totalBytes = response.Content.Headers.ContentLength ?? -1L;
        await using (var remoteStream = await response.Content.ReadAsStreamAsync(ct))
        await using (var localStream = File.Create(tempFile))
        {
            var buffer = new byte[128 * 1024];
            long received = 0;
            int read;
            var lastReport = DateTime.UtcNow;

            while ((read = await remoteStream.ReadAsync(buffer, ct)) > 0)
            {
                await localStream.WriteAsync(buffer.AsMemory(0, read), ct);
                received += read;
                if ((DateTime.UtcNow - lastReport).TotalMilliseconds > 200)
                {
                    var pct = totalBytes > 0 ? Math.Min(99.0, (received * 100.0) / totalBytes) : 0;
                    var mb = received / (1024d * 1024d);
                    var totMb = totalBytes > 0 ? totalBytes / (1024d * 1024d) : 0;
                    var msg = totalBytes > 0 ? $"Downloading... {mb:F1} / {totMb:F1} MB ({pct:F0}%)" : $"Downloading... {mb:F1} MB";
                    progress.Report((pct, msg));
                    lastReport = DateTime.UtcNow;
                }
            }
        }

        if (!string.IsNullOrWhiteSpace(expectedSha256))
        {
            progress.Report((99.2, "Verifying SHA-256 checksum..."));
            var actualHash = await ComputeSha256Async(tempFile, ct);
            if (!string.Equals(actualHash, expectedSha256.Trim(), StringComparison.OrdinalIgnoreCase))
            {
                File.Delete(tempFile);
                throw new InvalidDataException($"SHA-256 mismatch! Expected {expectedSha256}, got {actualHash}.");
            }
        }

        File.Move(tempFile, destinationPath, overwrite: true);
        progress.Report((100.0, "Download verified and ready."));
    }

    public static async Task UpgradeAndroidIsoAsync(
        VmConfig cfg,
        AndroidUpdateInfo update,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        var imagesDir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images");
        Directory.CreateDirectory(imagesDir);
        var activeIso = Path.Combine(imagesDir, "blissos-x86_64.iso");
        var previousIso = Path.Combine(imagesDir, "blissos-previous.iso");
        var stagingIso = Path.Combine(imagesDir, "blissos-next.iso");

        await DownloadFileWithProgressAsync(update.IsoUrl, stagingIso, update.ExpectedSha256, progress, ct);

        if (File.Exists(activeIso))
        {
            File.Move(activeIso, previousIso, overwrite: true);
            cfg.PreviousAndroidIso = previousIso;
        }
        File.Move(stagingIso, activeIso, overwrite: true);
        cfg.CurrentAndroidId = update.Id;
        cfg.CurrentAndroidVersion = update.Version;
        if (!string.IsNullOrWhiteSpace(update.ExpectedSha256))
            cfg.CurrentAndroidSha256 = update.ExpectedSha256;
        ConfigStore.Save(cfg);
        progress.Report((100, $"Android upgraded to {update.Version}. Encrypted data disk preserved."));
    }

    public static bool RollbackAndroidIso(VmConfig cfg)
    {
        var imagesDir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images");
        var activeIso = Path.Combine(imagesDir, "blissos-x86_64.iso");
        var previousIso = Path.Combine(imagesDir, "blissos-previous.iso");
        if (!File.Exists(previousIso)) return false;

        var temp = Path.Combine(imagesDir, "blissos-rollback.iso");
        if (File.Exists(activeIso)) File.Move(activeIso, temp, overwrite: true);
        File.Move(previousIso, activeIso, overwrite: true);
        if (File.Exists(temp)) File.Move(temp, previousIso, overwrite: true);
        cfg.CurrentAndroidId = "Rollback-Previous";
        ConfigStore.Save(cfg);
        return true;
    }

    private static async Task<string> ComputeSha256Async(string filePath, CancellationToken ct)
    {
        await using var fs = File.OpenRead(filePath);
        var hash = await SHA256.HashDataAsync(fs, ct);
        return Convert.ToHexString(hash).ToLowerInvariant();
    }

    private static int CompareVersions(string a, string b)
    {
        var pa = a.Split('.').Select(s => int.TryParse(s, out var n) ? n : 0).ToArray();
        var pb = b.Split('.').Select(s => int.TryParse(s, out var n) ? n : 0).ToArray();
        var len = Math.Max(pa.Length, pb.Length);
        for (int i = 0; i < len; i++)
        {
            var va = i < pa.Length ? pa[i] : 0;
            var vb = i < pb.Length ? pb[i] : 0;
            if (va != vb) return va.CompareTo(vb);
        }
        return 0;
    }
}
