using System.Security.Cryptography;

namespace Telos.AndroidVm;

internal static class VmImageDownload
{
    internal const long MaxBytes = 8L * 1024 * 1024 * 1024;
    internal static async Task FetchAsync(HttpClient client, string url, string destination, string? expectedSha256,
        IProgress<(double Percent, string Status)>? progress, CancellationToken ct = default)
    {
        if (!Uri.TryCreate(url, UriKind.Absolute, out var uri) || uri.Scheme != Uri.UriSchemeHttps || uri.UserInfo.Length != 0)
            throw new InvalidDataException("Download requires an HTTPS URL without embedded credentials.");
        bool hasDigest = !string.IsNullOrWhiteSpace(expectedSha256);
        if (hasDigest && !TelosReleaseVersion.IsSha256(expectedSha256))
            throw new InvalidDataException("Invalid expected SHA-256 digest.");
        Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(destination))!);
        string temporary = VmHostSafety.TemporarySibling(destination);
        using var deadline = CancellationTokenSource.CreateLinkedTokenSource(ct);
        deadline.CancelAfter(TimeSpan.FromHours(2));
        var token = deadline.Token;
        try
        {
            using var response = await client.GetAsync(uri, HttpCompletionOption.ResponseHeadersRead, token);
            response.EnsureSuccessStatusCode();
            var final = response.RequestMessage?.RequestUri;
            if (final != null && (final.Scheme != Uri.UriSchemeHttps || final.UserInfo.Length != 0))
                throw new InvalidDataException("Download redirected to an unsafe URL.");
            var contentType = response.Content.Headers.ContentType?.MediaType;
            if (contentType != null && (contentType.StartsWith("text/", StringComparison.OrdinalIgnoreCase) ||
                contentType.Contains("html", StringComparison.OrdinalIgnoreCase) || contentType.Contains("xml", StringComparison.OrdinalIgnoreCase)))
                throw new InvalidDataException("Expected a binary asset, but the server returned a document.");
            long? total = response.Content.Headers.ContentLength;
            if (total is <= 0 or > MaxBytes) throw new InvalidDataException("Invalid download size.");
            using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
            await using var remote = await response.Content.ReadAsStreamAsync(token);
            long received = 0;
            await using (var output = new FileStream(temporary, FileMode.CreateNew, FileAccess.Write, FileShare.None,
                128 * 1024, FileOptions.Asynchronous | FileOptions.SequentialScan))
            {
                var buffer = new byte[128 * 1024];
                int n;
                DateTime last = DateTime.UtcNow;
                while ((n = await remote.ReadAsync(buffer, token)) != 0)
                {
                    received += n;
                    if (received > MaxBytes || total.HasValue && received > total)
                        throw new InvalidDataException("Download exceeded the expected size.");
                    hash.AppendData(buffer, 0, n);
                    await output.WriteAsync(buffer.AsMemory(0, n), token);
                    if ((DateTime.UtcNow - last).TotalMilliseconds > 200)
                    {
                        progress?.Report((total.HasValue ? Math.Min(99d, received * 100d / total.Value) : 0,
                            $"Downloading {received / 1048576d:F1} MB"));
                        last = DateTime.UtcNow;
                    }
                }
                if (received == 0 || total.HasValue && received != total) throw new InvalidDataException("Incomplete download.");
                if (hasDigest && !Convert.ToHexString(hash.GetHashAndReset()).Equals(expectedSha256, StringComparison.OrdinalIgnoreCase))
                    throw new InvalidDataException("Download SHA-256 does not match the published digest.");
                token.ThrowIfCancellationRequested();
                output.Flush(true);
            }
            token.ThrowIfCancellationRequested();
            File.Move(temporary, destination, overwrite: true);
            progress?.Report((100, hasDigest ? "Download checksum verified." : "Download complete; no published checksum was provided."));
        }
        finally { VmHostSafety.TryDelete(temporary); }
    }
}
