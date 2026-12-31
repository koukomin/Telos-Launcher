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
    public bool DesktopUpdateAvailable { get; set; }
    public string LatestVersion { get; set; } = string.Empty;
    public string? ApkUrl { get; set; }
    public string? DesktopAssetUrl { get; set; }
    public string? DesktopAssetName { get; set; }
    public string? DesktopAssetSha256 { get; set; }
    public long DesktopAssetSize { get; set; }
    public string? ChecksumsUrl { get; set; }
    public string? PrebuiltBaseUrl { get; set; }
    public string ReleaseUrl { get; set; } = "https://github.com/koukomin/Telos-Launcher/releases";
}

public sealed class AndroidUpdateInfo
{
    public bool Available { get; set; }
    public string Channel { get; set; } = "stable";
    public string Variant { get; set; } = "foss";
    public string GuestArch { get; set; } = PlatformInfo.GuestArch;
    public string Id { get; set; } = string.Empty;
    public string Version { get; set; } = string.Empty;
    public string ImageUrl { get; set; } = string.Empty;
    public string? DocsUrl { get; set; }
    public string? ExpectedSha256 { get; set; }
}

public static class UpdateEngine
{
    private const string TelosReleasesLatestApi = "https://api.github.com/repos/koukomin/Telos-Launcher/releases/latest";

    public static string GetRunningAppVersion()
    {
        try
        {
            var ver = System.Reflection.Assembly.GetExecutingAssembly().GetName().Version;
            if (ver != null && (ver.Major > 0 || ver.Minor > 0 || ver.Build > 0))
                return $"{ver.Major}.{ver.Minor}.{Math.Max(0, ver.Build)}";
        }
        catch { }
        return "0.0.0";
    }

    private static HttpClient CreateClient(TimeSpan timeout)
    {
        var client = new HttpClient { Timeout = timeout };
        client.DefaultRequestHeaders.UserAgent.Add(new ProductInfoHeaderValue("TelosAndroidVm", "2.0"));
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
        var preferredApk = PlatformInfo.PreferredApkAssetName;
        var ridPrefix = $"telos-android-vm-{PlatformInfo.HostRid}-";
        var altWinPrefix = PlatformInfo.IsWindows ? $"telos-android-vm-win-{PlatformInfo.ArchKey}-" : string.Empty;
        var preferredExt = PlatformInfo.IsWindows ? "-setup.exe" : PlatformInfo.IsMacOS ? ".dmg" : ".AppImage";
        var runningVer = GetRunningAppVersion();

        var info = new TelosUpdateInfo
        {
            LatestVersion = latestVer,
            Available = CompareVersions(latestVer, cfg.CurrentTelosVersion) > 0,
            DesktopUpdateAvailable = runningVer != "0.0.0" && CompareVersions(latestVer, runningVer) > 0,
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
                var size = asset.TryGetProperty("size", out var szEl) && szEl.TryGetInt64(out var szVal) ? szVal : 0L;
                string? digestSha = null;
                if (asset.TryGetProperty("digest", out var dgEl) && dgEl.ValueKind == JsonValueKind.String)
                {
                    var dg = dgEl.GetString() ?? string.Empty;
                    if (dg.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase))
                        digestSha = dg["sha256:".Length..].Trim();
                }

                if (name.Equals(preferredApk, StringComparison.OrdinalIgnoreCase))
                    info.ApkUrl = dl;
                else if (info.ApkUrl == null && name.Equals("telos-arm64-v8a.apk", StringComparison.OrdinalIgnoreCase) && PlatformInfo.IsArm64)
                    info.ApkUrl = dl;
                else if (name.Equals("SHA256SUMS.txt", StringComparison.OrdinalIgnoreCase))
                    info.ChecksumsUrl = dl;
                else if (name.Equals($"android-base-{PlatformInfo.GuestArch}.qcow2", StringComparison.OrdinalIgnoreCase))
                    info.PrebuiltBaseUrl = dl;
                else if (name.StartsWith(ridPrefix, StringComparison.OrdinalIgnoreCase) ||
                         (!string.IsNullOrEmpty(altWinPrefix) && name.StartsWith(altWinPrefix, StringComparison.OrdinalIgnoreCase)))
                {
                    bool isPreferred = name.EndsWith(preferredExt, StringComparison.OrdinalIgnoreCase);
                    if (info.DesktopAssetUrl == null || isPreferred)
                    {
                        info.DesktopAssetUrl = dl;
                        info.DesktopAssetName = name;
                        info.DesktopAssetSha256 = digestSha;
                        info.DesktopAssetSize = size;
                    }
                }
            }
        }

        // If asset digest wasn't returned by the API, attempt to resolve SHA-256 from SHA256SUMS.txt
        if (!string.IsNullOrEmpty(info.DesktopAssetName) &&
            string.IsNullOrWhiteSpace(info.DesktopAssetSha256) &&
            !string.IsNullOrEmpty(info.ChecksumsUrl))
        {
            try
            {
                var sums = await client.GetStringAsync(info.ChecksumsUrl);
                foreach (var line in sums.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                {
                    var parts = line.Split(new[] { ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries);
                    if (parts.Length >= 2 && parts[^1].TrimStart('*').EndsWith(info.DesktopAssetName, StringComparison.OrdinalIgnoreCase))
                    {
                        if (parts[0].Length == 64) info.DesktopAssetSha256 = parts[0].ToLowerInvariant();
                        break;
                    }
                }
            }
            catch { }
        }

        if (!info.DesktopUpdateAvailable && !string.IsNullOrEmpty(info.DesktopAssetUrl))
            info.DesktopUpdateAvailable = runningVer == "0.0.0" && info.Available;

        return info;
    }

    public static async Task<string> DownloadAndLaunchDesktopUpdateAsync(
        TelosUpdateInfo info,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(info.DesktopAssetUrl) || string.IsNullOrWhiteSpace(info.DesktopAssetName))
            throw new InvalidOperationException("No matching desktop installer asset found in the latest release.");

        var updateDir = Path.Combine(Path.GetTempPath(), "TelosAndroidVmUpdater");
        Directory.CreateDirectory(updateDir);
        var safeFileName = Path.GetFileName(info.DesktopAssetName);
        var destPath = Path.Combine(updateDir, safeFileName);

        await DownloadFileWithProgressAsync(info.DesktopAssetUrl, destPath, info.DesktopAssetSha256, progress, ct);

        if (PlatformInfo.IsWindows)
        {
            if (safeFileName.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
            {
                progress.Report((100, "Launching Windows installer..."));
                System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                {
                    FileName = destPath,
                    UseShellExecute = true
                });
                return $"Installer launched: {safeFileName}";
            }
            PlatformInfo.OpenFolder(updateDir);
            return $"Downloaded portable ZIP to {destPath}. Close this app and extract to update.";
        }

        if (PlatformInfo.IsMacOS)
        {
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
            {
                FileName = "open",
                Arguments = $"\"{destPath}\"",
                UseShellExecute = false
            });
            return $"Opened macOS DMG: {safeFileName}. Drag Telos Android to Applications.";
        }

        // Linux: mark AppImage executable and reveal folder / open
        if (safeFileName.EndsWith(".AppImage", StringComparison.OrdinalIgnoreCase))
        {
            try
            {
                System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                {
                    FileName = "chmod",
                    Arguments = $"+x \"{destPath}\"",
                    UseShellExecute = false,
                    CreateNoWindow = true
                })?.WaitForExit(5000);
            }
            catch { }
        }
        PlatformInfo.OpenFolder(updateDir);
        return $"Downloaded {safeFileName} to {updateDir}. Ready to replace your existing binary.";
    }

    public static void OpenUrlInBrowser(string url)
    {
        try
        {
            if (PlatformInfo.IsWindows)
                System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo { FileName = url, UseShellExecute = true });
            else if (PlatformInfo.IsMacOS)
                System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo { FileName = "open", Arguments = $"\"{url}\"", UseShellExecute = false });
            else
                System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo { FileName = "xdg-open", Arguments = $"\"{url}\"", UseShellExecute = false });
        }
        catch { }
    }

    public static async Task<AndroidUpdateInfo> CheckAndroidUpdateAsync(VmConfig cfg)
    {
        var lockPath = Path.Combine(ConfigStore.AppBaseDir, "android.lock.json");
        var channel = cfg.AndroidChannel == "beta" ? "beta" : "stable";
        var variant = string.Equals(cfg.AndroidVariant, "gapps", StringComparison.OrdinalIgnoreCase) ? "gapps" : "foss";
        var arch = PlatformInfo.GuestArch;

        // 1. For x86_64 hosts, check live SourceForge RSS for newer official BlissOS ISO matching FOSS or GApps
        if (arch == "x86_64")
        {
            try
            {
                var rssUrl = channel == "beta"
                    ? "https://sourceforge.net/projects/blissos-dev/rss?path=/Official"
                    : variant == "gapps"
                        ? "https://sourceforge.net/projects/blissos-x86/rss?path=/Official/BlissOS16/GApps/Generic"
                        : "https://sourceforge.net/projects/blissos-x86/rss?path=/Official/BlissOS16/FOSS/Generic";
                using var client = CreateClient(TimeSpan.FromSeconds(20));
                var xml = await client.GetStringAsync(rssUrl);
                var match = Regex.Match(xml, @"<title><!\[CDATA\[[^\]]*(Bliss[^\]]*x86_64[^\]]*\.iso)\]\]></title>", RegexOptions.IgnoreCase);
                var linkMatch = Regex.Match(xml, @"<link>(https://sourceforge.net/projects/[^<]*x86_64[^<]*\.iso/download)</link>", RegexOptions.IgnoreCase);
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
                        Variant = variant,
                        GuestArch = arch,
                        Id = id,
                        Version = ver,
                        ImageUrl = dlUrl,
                        Available = !string.Equals(id, cfg.CurrentAndroidId, StringComparison.OrdinalIgnoreCase)
                    };
                }
            }
            catch { }
        }

        // 2. Fallback / ARM64 channel lookup from bundled android.lock.json
        if (File.Exists(lockPath))
        {
            using var doc = JsonDocument.Parse(await File.ReadAllTextAsync(lockPath));
            if (doc.RootElement.TryGetProperty("channels", out var chans) &&
                chans.TryGetProperty(arch, out var archChans) &&
                archChans.TryGetProperty(channel, out var ch))
            {
                var id = ch.TryGetProperty("id", out var idEl) ? idEl.GetString() ?? cfg.CurrentAndroidId : cfg.CurrentAndroidId;
                var ver = ch.TryGetProperty("version", out var vEl) ? vEl.GetString() ?? cfg.CurrentAndroidVersion : cfg.CurrentAndroidVersion;
                var url = ch.TryGetProperty("url", out var uEl) ? uEl.GetString() ?? string.Empty : string.Empty;
                var docsUrl = ch.TryGetProperty("docsUrl", out var dEl) ? dEl.GetString() : null;
                var sha = ch.TryGetProperty("sha256", out var sEl) ? sEl.GetString() : null;
                return new AndroidUpdateInfo
                {
                    Channel = channel,
                    GuestArch = arch,
                    Id = id,
                    Version = ver,
                    ImageUrl = url,
                    DocsUrl = docsUrl,
                    ExpectedSha256 = string.IsNullOrWhiteSpace(sha) ? null : sha,
                    Available = !string.IsNullOrWhiteSpace(url) && !string.Equals(id, cfg.CurrentAndroidId, StringComparison.OrdinalIgnoreCase)
                };
            }
        }

        return new AndroidUpdateInfo
        {
            Channel = channel,
            GuestArch = arch,
            Id = cfg.CurrentAndroidId,
            Version = cfg.CurrentAndroidVersion,
            Available = false
        };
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
            var actual = await ComputeSha256Async(tempFile, ct);
            if (!string.Equals(actual, expectedSha256.Trim(), StringComparison.OrdinalIgnoreCase))
            {
                File.Delete(tempFile);
                throw new InvalidDataException($"SHA-256 mismatch! Expected {expectedSha256}, got {actual}.");
            }
        }

        File.Move(tempFile, destinationPath, overwrite: true);
        progress.Report((100.0, "Download verified and ready."));
    }

    public static async Task UpgradeAndroidImageAsync(
        VmConfig cfg,
        AndroidUpdateInfo update,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        var imagesDir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images");
        Directory.CreateDirectory(imagesDir);
        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var active = Path.Combine(imagesDir, $"android-system-{PlatformInfo.GuestArch}{ext}");
        var prev = Path.Combine(imagesDir, $"android-previous-{PlatformInfo.GuestArch}{ext}");
        var next = Path.Combine(imagesDir, $"android-next-{PlatformInfo.GuestArch}{ext}");

        await DownloadFileWithProgressAsync(update.ImageUrl, next, update.ExpectedSha256, progress, ct);
        if (File.Exists(active))
        {
            File.Move(active, prev, overwrite: true);
            cfg.PreviousAndroidImage = prev;
        }
        File.Move(next, active, overwrite: true);
        cfg.CurrentAndroidId = update.Id;
        cfg.CurrentAndroidVersion = update.Version;
        cfg.CustomAndroidImagePath = null;
        if (!string.IsNullOrWhiteSpace(update.ExpectedSha256))
            cfg.CurrentAndroidSha256 = update.ExpectedSha256;
        ConfigStore.Save(cfg);
        progress.Report((100, $"Android ({PlatformInfo.GuestArch}) upgraded to {update.Version}. Encrypted storage preserved."));
    }

    public static bool RollbackAndroidImage(VmConfig cfg)
    {
        var imagesDir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images");
        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var active = Path.Combine(imagesDir, $"android-system-{PlatformInfo.GuestArch}{ext}");
        var prev = Path.Combine(imagesDir, $"android-previous-{PlatformInfo.GuestArch}{ext}");
        if (!File.Exists(prev)) return false;

        var temp = Path.Combine(imagesDir, $"android-rollback-{PlatformInfo.GuestArch}{ext}");
        if (File.Exists(active)) File.Move(active, temp, overwrite: true);
        File.Move(prev, active, overwrite: true);
        if (File.Exists(temp)) File.Move(temp, prev, overwrite: true);
        cfg.CurrentAndroidId = "Rollback-Previous";
        ConfigStore.Save(cfg);
        return true;
    }

    private static async Task<string> ComputeSha256Async(string path, CancellationToken ct)
    {
        await using var fs = File.OpenRead(path);
        var hash = await SHA256.HashDataAsync(fs, ct);
        return Convert.ToHexString(hash).ToLowerInvariant();
    }

    private static int CompareVersions(string a, string b)
    {
        var pa = a.Split('.').Select(s => int.TryParse(s, out var n) ? n : 0).ToArray();
        var pb = b.Split('.').Select(s => int.TryParse(s, out var n) ? n : 0).ToArray();
        for (int i = 0; i < Math.Max(pa.Length, pb.Length); i++)
        {
            var va = i < pa.Length ? pa[i] : 0;
            var vb = i < pb.Length ? pb[i] : 0;
            if (va != vb) return va.CompareTo(vb);
        }
        return 0;
    }
}
