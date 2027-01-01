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
    public string? NewestAndroidVersion { get; set; }
    public string? DesktopLatestVersion { get; set; }
    public bool DesktopDiscoveryIncomplete { get; set; }
    internal TelosReleaseAsset? AndroidApk { get; set; }
    internal TelosReleaseAsset? DesktopAsset { get; set; }
    public string? DesktopAssetUrl { get; set; }
    public string? DesktopAssetName { get; set; }
    public string? DesktopAssetSha256 { get; set; }
    public long DesktopAssetSize { get; set; }
    public string? ChecksumsUrl { get; set; }
    public string? PrebuiltBaseUrl { get; set; }
    internal TelosReleaseAsset? PrebuiltBaseAsset { get; set; }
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

    public static async Task DownloadPrebuiltBaseAsync(VmConfig cfg, TelosUpdateInfo info,
        IProgress<(double Percent, string Status)>? progress, CancellationToken ct = default)
    {
        var asset = info.PrebuiltBaseAsset ?? throw new InvalidDataException("No official pre-built image selected.");
        var destination = StorageEngine.GetDiskPath(cfg);
        if (File.Exists(destination)) throw new IOException("An existing vault will not be overwritten.");
        Directory.CreateDirectory(Path.GetDirectoryName(destination)!);
        string temporary = VmHostSafety.TemporarySibling(destination);
        try
        {
            using var http = TelosReleaseClient.CreateHttpClient(TimeSpan.FromMinutes(2));
            var client = new TelosReleaseClient(http);
            string digest = await client.ResolveSha256Async(asset, ct);
            await client.DownloadToTemporaryAsync(asset, digest, temporary, progress, ct);
            ct.ThrowIfCancellationRequested();
            await StorageEngine.ImportUnencryptedVaultAsync(cfg, temporary);
        }
        finally { VmHostSafety.TryDelete(temporary); }
    }

    public static async Task<TelosUpdateInfo> CheckTelosUpdateAsync(VmConfig cfg)
    {
        using var http = TelosReleaseClient.CreateHttpClient(TimeSpan.FromSeconds(30));
        var releaseClient = new TelosReleaseClient(http);
        string abi = PlatformInfo.IsArm64 ? "arm64-v8a" : "x86_64";
        var selection = await releaseClient.FindAsync(abi, PlatformInfo.HostRid);
        var android = selection.AndroidApk;
        var desktop = selection.Desktop;
        bool currentKnown = TelosReleaseVersion.TryParseVersion(cfg.CurrentTelosVersion, out var current) &&
            cfg.CurrentTelosVersionConfirmed;
        bool hostKnown = TelosReleaseVersion.TryParseVersion(GetRunningAppVersion(), out var running);
        var info = new TelosUpdateInfo
        {
            LatestVersion = android?.Version.ToString(3) ?? "—",
            NewestAndroidVersion = selection.NewestAndroid?.ToString(3),
            AndroidApk = android,
            ApkUrl = android?.Url.AbsoluteUri,
            Available = android != null && (!currentKnown || android.Version > current),
            ReleaseUrl = android == null ? TelosReleaseClient.WebRoot : $"{TelosReleaseClient.WebRoot}/tag/{android.Tag}",
            DesktopLatestVersion = desktop?.Version.ToString(3),
            DesktopDiscoveryIncomplete = selection.DesktopDiscoveryIncomplete,
            DesktopAsset = desktop,
            DesktopAssetUrl = desktop?.Url.AbsoluteUri,
            DesktopAssetName = desktop?.Name,
            DesktopAssetSize = desktop?.Size ?? 0,
            DesktopUpdateAvailable = desktop != null && (!hostKnown || TelosReleaseVersion.IsDesktopUpdate(running, desktop.Version)),
            ChecksumsUrl = desktop?.ChecksumsUrl?.AbsoluteUri,
            PrebuiltBaseUrl = selection.PrebuiltBaseAsset?.Url.AbsoluteUri,
            PrebuiltBaseAsset = selection.PrebuiltBaseAsset,
        };
        if (desktop != null)
        {
            try { info.DesktopAssetSha256 = await releaseClient.ResolveSha256Async(desktop); }
            catch (Exception ex) when (ex is HttpRequestException or IOException or InvalidDataException or TaskCanceledException)
            {
                // Missing or conflicting integrity metadata never enables a host installer.
                info.DesktopUpdateAvailable = false;
            }
        }
        return info;
    }

    public static async Task<string> DownloadAndLaunchDesktopUpdateAsync(
        TelosUpdateInfo info,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        var asset = info.DesktopAsset;
        if (asset == null || !info.DesktopUpdateAvailable ||
            !TelosReleaseVersion.IsSha256(info.DesktopAssetSha256))
            throw new InvalidOperationException("No newer desktop package with verified release checksum is available.");

        var updateDir = Path.Combine(Path.GetTempPath(), "TelosAndroidVmUpdater", Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(updateDir);
        var safeFileName = Path.GetFileName(asset.Name);
        var destPath = Path.Combine(updateDir, safeFileName);
        var temporary = destPath + ".partial";
        using var http = TelosReleaseClient.CreateHttpClient(TimeSpan.FromHours(2));
        try
        {
            await new TelosReleaseClient(http).DownloadToTemporaryAsync(asset, info.DesktopAssetSha256!, temporary, progress, ct);
            File.Move(temporary, destPath);
        }
        finally { try { if (File.Exists(temporary)) File.Delete(temporary); } catch { } }
        progress.Report((100, "Desktop package checksum validated."));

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
