using System.IO;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Text.Json;

namespace Telos.AndroidVm;

public sealed class AddonReleaseInfo
{
    public string AddonId { get; set; } = string.Empty; // "microg" | "magisk" | "kernelsu"
    public string LatestVersion { get; set; } = string.Empty;
    public bool UpdateAvailable { get; set; }
    public string ReleaseUrl { get; set; } = string.Empty;
    public List<(string FileName, string Url, string? Sha256)> ApkAssets { get; set; } = new();
}

/// <summary>
/// Manages official GitHub Releases updates and ADB installation for microG (GmsCore/FakeStore/GsfProxy)
/// and Root Manager APKs (Magisk / KernelSU). Strictly uses HTTPS GitHub Releases API without shell injection.
/// </summary>
public static class AddonManager
{
    private const string MicroGRepoApi = "https://api.github.com/repos/microg/GmsCore/releases/latest";
    private const string MagiskRepoApi = "https://api.github.com/repos/topjohnwu/Magisk/releases/latest";
    private const string KernelSuRepoApi = "https://api.github.com/repos/tiann/KernelSU/releases/latest";

    private static HttpClient CreateClient()
    {
        var c = new HttpClient { Timeout = TimeSpan.FromSeconds(25) };
        c.DefaultRequestHeaders.UserAgent.Add(new ProductInfoHeaderValue("TelosAndroidVm", "3.0"));
        c.DefaultRequestHeaders.Accept.Add(new MediaTypeWithQualityHeaderValue("application/vnd.github+json"));
        return c;
    }

    public static string GetAddonsDir(VmConfig cfg, string subDir)
    {
        var dir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "addons", subDir);
        Directory.CreateDirectory(dir);
        return dir;
    }

    public static async Task<AddonReleaseInfo> CheckMicroGAsync(VmConfig cfg)
    {
        using var client = CreateClient();
        var json = await client.GetStringAsync(MicroGRepoApi);
        using var doc = JsonDocument.Parse(json);
        var root = doc.RootElement;
        var tag = (root.GetProperty("tag_name").GetString() ?? "0.0.0").TrimStart('v', 'V');
        var info = new AddonReleaseInfo
        {
            AddonId = "microg",
            LatestVersion = tag,
            UpdateAvailable = !string.Equals(tag, cfg.CurrentMicroGVersion, StringComparison.OrdinalIgnoreCase),
            ReleaseUrl = root.TryGetProperty("html_url", out var h) ? h.GetString() ?? "" : ""
        };

        if (root.TryGetProperty("assets", out var assets) && assets.ValueKind == JsonValueKind.Array)
        {
            foreach (var a in assets.EnumerateArray())
            {
                var name = a.GetProperty("name").GetString() ?? "";
                var url = a.GetProperty("browser_download_url").GetString() ?? "";
                if (!name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase) || string.IsNullOrEmpty(url)) continue;
                // Pick standard release APKs (exclude -hw variants intended for Huawei)
                if (name.Contains("-hw", StringComparison.OrdinalIgnoreCase)) continue;
                if (name.StartsWith("com.google.android.gms", StringComparison.OrdinalIgnoreCase) ||
                    name.StartsWith("com.android.vending", StringComparison.OrdinalIgnoreCase) ||
                    name.StartsWith("com.google.android.gsf", StringComparison.OrdinalIgnoreCase))
                {
                    info.ApkAssets.Add((name, url, ParseDigest(a)));
                }
            }
        }
        return info;
    }

    public static async Task<AddonReleaseInfo> CheckRootManagerAsync(VmConfig cfg)
    {
        var provider = string.Equals(cfg.RootProvider, "kernelsu", StringComparison.OrdinalIgnoreCase) ? "kernelsu" : "magisk";
        var apiUrl = provider == "kernelsu" ? KernelSuRepoApi : MagiskRepoApi;
        using var client = CreateClient();
        var json = await client.GetStringAsync(apiUrl);
        using var doc = JsonDocument.Parse(json);
        var root = doc.RootElement;
        var tag = (root.GetProperty("tag_name").GetString() ?? "0.0.0").TrimStart('v', 'V');
        var info = new AddonReleaseInfo
        {
            AddonId = provider,
            LatestVersion = tag,
            UpdateAvailable = !string.Equals(tag, cfg.CurrentRootVersion, StringComparison.OrdinalIgnoreCase),
            ReleaseUrl = root.TryGetProperty("html_url", out var h) ? h.GetString() ?? "" : ""
        };

        if (root.TryGetProperty("assets", out var assets) && assets.ValueKind == JsonValueKind.Array)
        {
            foreach (var a in assets.EnumerateArray())
            {
                var name = a.GetProperty("name").GetString() ?? "";
                var url = a.GetProperty("browser_download_url").GetString() ?? "";
                if (!name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase) || string.IsNullOrEmpty(url)) continue;
                if (provider == "magisk" && name.StartsWith("Magisk-", StringComparison.OrdinalIgnoreCase))
                {
                    info.ApkAssets.Add((name, url, ParseDigest(a)));
                    break;
                }
                if (provider == "kernelsu" && name.StartsWith("KernelSU", StringComparison.OrdinalIgnoreCase))
                {
                    info.ApkAssets.Add((name, url, ParseDigest(a)));
                    break;
                }
            }
        }
        return info;
    }

    public static async Task<List<string>> DownloadAddonApksAsync(
        VmConfig cfg,
        AddonReleaseInfo info,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        var dir = GetAddonsDir(cfg, info.AddonId);
        var downloaded = new List<string>();
        int total = Math.Max(1, info.ApkAssets.Count);
        for (int i = 0; i < info.ApkAssets.Count; i++)
        {
            var (name, url, sha256) = info.ApkAssets[i];
            var safeName = Path.GetFileName(name);
            var dest = Path.Combine(dir, safeName);
            var stepBase = (i * 100.0) / total;
            var subProg = new Progress<(double Percent, string Status)>(p =>
            {
                progress.Report((stepBase + p.Percent / total, $"[{info.AddonId}] {safeName}: {p.Status}"));
            });
            // Verify against the GitHub asset digest when published; these
            // APKs are installed into the guest, microG with -g permissions.
            await UpdateEngine.DownloadFileWithProgressAsync(url, dest, sha256, subProg, ct);
            downloaded.Add(dest);
        }
        // Only now drop stale APKs from older versions, so a failed download
        // leaves the previously working set untouched.
        foreach (var old in Directory.GetFiles(dir, "*.apk"))
        {
            if (!downloaded.Contains(old, StringComparer.OrdinalIgnoreCase))
            {
                try { File.Delete(old); } catch { }
            }
        }

        if (info.AddonId == "microg")
            cfg.CurrentMicroGVersion = info.LatestVersion;
        else
            cfg.CurrentRootVersion = info.LatestVersion;
        ConfigStore.Save(cfg);
        return downloaded;
    }

    // GitHub release assets carry "digest": "sha256:<hex>" when available.
    private static string? ParseDigest(JsonElement asset)
    {
        if (asset.TryGetProperty("digest", out var d) && d.ValueKind == JsonValueKind.String)
        {
            var value = d.GetString();
            if (value != null && value.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase) &&
                TelosReleaseVersion.IsSha256(value["sha256:".Length..]))
                return value["sha256:".Length..].ToLowerInvariant();
        }
        return null;
    }

    public static List<string> ListLocalAddonApks(VmConfig cfg, string subDir)
    {
        var dir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "addons", subDir);
        if (!Directory.Exists(dir)) return new List<string>();
        return Directory.GetFiles(dir, "*.apk").OrderBy(f => f).ToList();
    }
}
