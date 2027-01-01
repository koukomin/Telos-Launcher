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
        var channel = cfg.AndroidChannel;
        var variant = cfg.AndroidVariant;
        var arch = PlatformInfo.GuestArch;

        // A live RSS listing has no authenticated image digest. Never replace a
        // pinned image with an unsigned URL chosen from unrelated feed elements.
        // GApps and beta images must be selected manually until a matching digest
        // is supplied in the bundled lock.
        if (arch == "x86_64" && (variant == "gapps" || channel == "beta"))
            return new AndroidUpdateInfo
            {
                Channel = channel, Variant = variant, GuestArch = arch,
                Id = cfg.CurrentAndroidId, Version = cfg.CurrentAndroidVersion,
                DocsUrl = channel == "beta" ? "https://sourceforge.net/projects/blissos-dev/files/Official/" :
                    "https://sourceforge.net/projects/blissos-x86/files/Official/BlissOS16/GApps/Generic/",
                Available = false
            };

        if (channel is not ("stable" or "beta"))
            return new AndroidUpdateInfo { GuestArch = arch, Variant = variant, Available = false };

        // 2. Fallback / ARM64 channel lookup from bundled android.lock.json
        if (File.Exists(lockPath))
        {
            var lockInfo = new FileInfo(lockPath);
            if (lockInfo.Length is <= 0 or > 131072) throw VmImagePolicy.Error("image_error_archive");
            using var doc = JsonDocument.Parse(await File.ReadAllTextAsync(lockPath),
                new JsonDocumentOptions { MaxDepth = 16 });
            if (doc.RootElement.TryGetProperty("channels", out var chans) &&
                chans.TryGetProperty(arch, out var archChans) &&
                archChans.TryGetProperty(channel, out var ch))
            {
                var id = ch.TryGetProperty("id", out var idEl) ? idEl.GetString() ?? cfg.CurrentAndroidId : cfg.CurrentAndroidId;
                var ver = ch.TryGetProperty("version", out var vEl) ? vEl.GetString() ?? cfg.CurrentAndroidVersion : cfg.CurrentAndroidVersion;
                var url = ch.TryGetProperty("url", out var uEl) ? uEl.GetString() ?? string.Empty : string.Empty;
                var docsUrl = ch.TryGetProperty("docsUrl", out var dEl) ? dEl.GetString() : null;
                var sha = ch.TryGetProperty("sha256", out var sEl) ? sEl.GetString() : null;
                bool reviewed = VmImagePolicy.IsArchiveChannel(arch, channel, variant) &&
                    VmImagePolicy.IsArchivePin(id, url, sha) && ver == VmImagePolicy.ArchiveVersion;
                return new AndroidUpdateInfo
                {
                    Channel = channel,
                    Variant = variant,
                    GuestArch = arch,
                    Id = id,
                    Version = ver,
                    ImageUrl = reviewed ? url : string.Empty,
                    DocsUrl = docsUrl,
                    ExpectedSha256 = reviewed ? VmImagePolicy.ArchiveSha256 : null,
                    Available = false // a frozen archive is not a newer OS release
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
        using var client = CreateClient(TimeSpan.FromHours(2));
        await VmImageDownload.FetchAsync(client, url, destinationPath, expectedSha256, progress, ct);
    }

    public static async Task UpgradeAndroidImageAsync(
        VmConfig cfg,
        AndroidUpdateInfo update,
        IProgress<(double Percent, string Status)> progress,
        CancellationToken ct = default)
    {
        if (!cfg.ActiveInstanceName.Equals("default", StringComparison.OrdinalIgnoreCase))
            throw VmImagePolicy.Error("image_error_primary");
        if (!VmImagePolicy.IsArchiveChannel(PlatformInfo.GuestArch, cfg.AndroidChannel, cfg.AndroidVariant) ||
            !VmImagePolicy.IsArchiveChannel(update.GuestArch, update.Channel, update.Variant) ||
            !VmImagePolicy.IsArchivePin(update.Id, update.ImageUrl, update.ExpectedSha256) ||
            update.Version != VmImagePolicy.ArchiveVersion)
            throw VmImagePolicy.Error("image_error_archive");
        string root = ConfigStore.ResolveDataRoot(cfg);
        string? selected = cfg.CustomAndroidImagePath, selectedHash = cfg.CustomAndroidImageSha256,
            selectedExpected = cfg.CustomAndroidExpectedSha256;
        bool selectedConsent = cfg.CustomAndroidImageConsent;
        bool SameSelection() => cfg.ActiveInstanceName == "default" &&
            ConfigStore.ResolveDataRoot(cfg) == root &&
            VmImagePolicy.IsArchiveChannel(PlatformInfo.GuestArch, cfg.AndroidChannel, cfg.AndroidVariant) &&
            selected == cfg.CustomAndroidImagePath && selectedHash == cfg.CustomAndroidImageSha256 &&
            selectedExpected == cfg.CustomAndroidExpectedSha256 && selectedConsent == cfg.CustomAndroidImageConsent;
        using var lease = VmHostSafety.AcquireVaultLease(root);
        var imagesDir = Path.Combine(root, "images");
        Directory.CreateDirectory(imagesDir);
        // Only the reviewed x86 archive has an automatic download.
        var active = Path.Combine(imagesDir, "android-system-x86_64.iso");
        var next = VmHostSafety.TemporarySibling(active);
        try
        {
            if (File.Exists(active))
            {
                progress.Report((0, Localization.T("image_verifying")));
                var old = await VmImagePolicy.InspectAsync(active, ct);
                if (old.Sha256 != VmImagePolicy.ArchiveSha256 || old.Format != "raw")
                    throw VmImagePolicy.Error("image_error_preserve");
                // Do not download the same frozen archive again or pretend
                // this is an OS upgrade.
            }
            else
            {
                await DownloadFileWithProgressAsync(update.ImageUrl, next, VmImagePolicy.ArchiveSha256, progress, ct);
                ct.ThrowIfCancellationRequested();
                if (!SameSelection()) throw VmImagePolicy.Error("image_error_selection_changed");
                File.Move(next, active, overwrite: false);
            }
            ct.ThrowIfCancellationRequested();
            if (!SameSelection()) throw VmImagePolicy.Error("image_error_selection_changed");
            cfg.CurrentAndroidId = VmImagePolicy.ArchiveId;
            cfg.CurrentAndroidVersion = VmImagePolicy.ArchiveVersion;
            cfg.CurrentAndroidSha256 = VmImagePolicy.ArchiveSha256;
            VmImagePolicy.ClearCustom(cfg); // explicit owner chose the archive
            ConfigStore.Save(cfg);
            progress.Report((100, Localization.T("image_archive_cached")));
        }
        finally { VmHostSafety.TryDelete(next); }
    }

    public static async Task<bool> RollbackAndroidImageAsync(VmConfig cfg, CancellationToken ct = default)
    {
        if (!cfg.ActiveInstanceName.Equals("default", StringComparison.OrdinalIgnoreCase))
            throw VmImagePolicy.Error("image_error_primary");
        if (!VmImagePolicy.IsArchiveChannel(PlatformInfo.GuestArch, cfg.AndroidChannel, cfg.AndroidVariant))
            throw VmImagePolicy.Error("image_error_archive");
        string root = ConfigStore.ResolveDataRoot(cfg);
        string? selected = cfg.CustomAndroidImagePath, selectedHash = cfg.CustomAndroidImageSha256,
            selectedExpected = cfg.CustomAndroidExpectedSha256;
        bool selectedConsent = cfg.CustomAndroidImageConsent;
        using var lease = VmHostSafety.AcquireVaultLease(root);
        var imagesDir = Path.Combine(ConfigStore.ResolveDataRoot(cfg), "images");
        var ext = PlatformInfo.IsArm64 ? ".img" : ".iso";
        var active = Path.Combine(imagesDir, $"android-system-{PlatformInfo.GuestArch}{ext}");
        var prev = Path.Combine(imagesDir, $"android-previous-{PlatformInfo.GuestArch}{ext}");
        if (!File.Exists(prev)) return false;
        var previousImage = await VmImagePolicy.InspectAsync(prev, ct);
        if (previousImage.Sha256 != VmImagePolicy.ArchiveSha256 || previousImage.Format != "raw")
            throw VmImagePolicy.Error("image_error_preserve");
        if (File.Exists(active))
        {
            var activeImage = await VmImagePolicy.InspectAsync(active, ct);
            if (activeImage.Sha256 != VmImagePolicy.ArchiveSha256 || activeImage.Format != "raw")
                throw VmImagePolicy.Error("image_error_preserve");
        }
        ct.ThrowIfCancellationRequested();
        if (cfg.ActiveInstanceName != "default" || ConfigStore.ResolveDataRoot(cfg) != root ||
            !VmImagePolicy.IsArchiveChannel(PlatformInfo.GuestArch, cfg.AndroidChannel, cfg.AndroidVariant) ||
            selected != cfg.CustomAndroidImagePath || selectedHash != cfg.CustomAndroidImageSha256 ||
            selectedExpected != cfg.CustomAndroidExpectedSha256 || selectedConsent != cfg.CustomAndroidImageConsent)
            throw VmImagePolicy.Error("image_error_selection_changed");
        var temp = VmHostSafety.TemporarySibling(active);
        if (File.Exists(active))
        {
            VmHostSafety.ReplaceWithBackup(active, prev, temp);
            // The previous image is already active. Retain the replaced image even
            // if moving it to the standard rollback slot fails.
            File.Move(temp, prev, overwrite: false);
        }
        else File.Move(prev, active, overwrite: false);
        cfg.CurrentAndroidId = VmImagePolicy.ArchiveId;
        cfg.CurrentAndroidVersion = VmImagePolicy.ArchiveVersion;
        cfg.CurrentAndroidSha256 = VmImagePolicy.ArchiveSha256;
        cfg.PreviousAndroidId = File.Exists(prev) ? VmImagePolicy.ArchiveId : null;
        cfg.PreviousAndroidVersion = File.Exists(prev) ? VmImagePolicy.ArchiveVersion : null;
        cfg.PreviousAndroidSha256 = File.Exists(prev) ? VmImagePolicy.ArchiveSha256 : null;
        VmImagePolicy.ClearCustom(cfg);
        cfg.PreviousAndroidImage = File.Exists(prev) ? prev : null;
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
