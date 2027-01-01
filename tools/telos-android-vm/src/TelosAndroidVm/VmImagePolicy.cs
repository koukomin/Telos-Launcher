using System.Buffers.Binary;
using System.Security.Cryptography;

namespace Telos.AndroidVm;

internal static class VmImagePolicy
{
    internal const string ArchiveId = "Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011";
    internal const string ArchiveVersion = "16.9.7";
    internal const string ArchiveSha256 = "735cb962ec6bd92b62eb82a812831a38d79a0dfdf12b7973d2d0f7ab001ba68e";
    internal const string ArchiveUrl = "https://sourceforge.net/projects/blissos-x86/files/Official/BlissOS16/FOSS/Generic/" + ArchiveId + ".iso/download";
    internal static bool IsArchivePin(string id, string url, string? sha) =>
        id == ArchiveId && url == ArchiveUrl && string.Equals(sha, ArchiveSha256, StringComparison.OrdinalIgnoreCase);
    internal static bool IsSha256(string? s) => s is { Length: 64 } && s.All(Uri.IsHexDigit);

    internal static void ClearCustom(VmConfig cfg)
    {
        cfg.CustomAndroidImagePath = null;
        cfg.CustomAndroidImageSha256 = null;
        cfg.CustomAndroidExpectedSha256 = null;
        cfg.CustomAndroidImageConsent = false;
    }

    // A recorded checksum detects replacement; only a user-provided matching checksum
    // provides external integrity evidence, and neither authenticates the publisher.
    internal static async Task SelectCustomAsync(VmConfig cfg, string path, string? expected,
        bool consent, CancellationToken ct = default)
    {
        if (!consent) throw new InvalidOperationException("Explicit trust consent is required.");
        expected = string.IsNullOrWhiteSpace(expected) ? null : expected.Trim();
        if (expected != null && !IsSha256(expected))
            throw new InvalidDataException("Expected SHA-256 must contain exactly 64 hexadecimal characters.");
        var result = await InspectAsync(path, ct);
        if (expected != null && !string.Equals(expected, result.Sha256, StringComparison.OrdinalIgnoreCase))
            throw new InvalidDataException("Selected image does not match the supplied SHA-256.");
        ct.ThrowIfCancellationRequested();
        cfg.CustomAndroidImagePath = Path.GetFullPath(path);
        cfg.CustomAndroidExpectedSha256 = expected?.ToLowerInvariant();
        cfg.CustomAndroidImageSha256 = result.Sha256;
        cfg.CustomAndroidImageConsent = true;
    }

    internal static async Task<string> VerifyForBootAsync(VmConfig cfg, string path, CancellationToken ct = default)
    {
        bool custom = !string.IsNullOrWhiteSpace(cfg.CustomAndroidImagePath);
        var expected = custom ? cfg.CustomAndroidImageSha256 : ArchiveSha256;
        if (custom && (!cfg.CustomAndroidImageConsent || !IsSha256(expected) ||
            !string.Equals(Path.GetFullPath(cfg.CustomAndroidImagePath!), Path.GetFullPath(path),
                OperatingSystem.IsWindows() ? StringComparison.OrdinalIgnoreCase : StringComparison.Ordinal) ||
            (cfg.CustomAndroidExpectedSha256 != null &&
                !string.Equals(expected, cfg.CustomAndroidExpectedSha256, StringComparison.OrdinalIgnoreCase))))
            throw new InvalidDataException("Select the custom image again and explicitly confirm its source.");
        var result = await InspectAsync(path, ct);
        if (!string.Equals(expected, result.Sha256, StringComparison.OrdinalIgnoreCase))
            throw new InvalidDataException("Android system image checksum changed. No guest was started.");
        if (!custom && result.Format != "raw")
            throw new InvalidDataException("The bundled archive must be a raw ISO.");
        if (!custom)
        {
            cfg.CurrentAndroidId = ArchiveId;
            cfg.CurrentAndroidVersion = ArchiveVersion;
            cfg.CurrentAndroidSha256 = ArchiveSha256;
        }
        return result.Format;
    }

    internal static async Task<(string Sha256, string Format)> InspectAsync(string path, CancellationToken ct = default)
    {
        var ext = Path.GetExtension(path).ToLowerInvariant();
        if (ext is not (".iso" or ".img" or ".qcow2"))
            throw new InvalidDataException("Choose an ISO, IMG or standalone QCOW2 image.");
        var info = new FileInfo(path);
        if (!info.Exists || info.Length == 0 || info.Length > 64L * 1024 * 1024 * 1024 ||
            (info.Attributes & FileAttributes.ReparsePoint) != 0)
            throw new InvalidDataException("Image must be a regular, nonempty file no larger than 64 GiB.");
        var length = info.Length;
        var modified = info.LastWriteTimeUtc;
        await using var stream = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read,
            128 * 1024, FileOptions.Asynchronous | FileOptions.SequentialScan);
        var header = new byte[(int)Math.Min(length, 104)];
        await stream.ReadExactlyAsync(header, ct);
        bool qcow = header.Length >= 4 && BinaryPrimitives.ReadUInt32BigEndian(header) == 0x514649fb;
        if (qcow && ext == ".iso" || !qcow && ext == ".qcow2")
            throw new InvalidDataException("Image format does not match the file extension.");
        if (qcow)
        {
            if (header.Length < 72) throw new InvalidDataException("Truncated QCOW2 header.");
            var version = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(4));
            var backing = BinaryPrimitives.ReadUInt64BigEndian(header.AsSpan(8));
            var backingLength = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(16));
            var clusterBits = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(20));
            var encryption = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(32));
            if (version is not (2 or 3) || backing != 0 || backingLength != 0 || encryption != 0 ||
                clusterBits is < 9 or > 21 || length < (1L << (int)clusterBits))
                throw new InvalidDataException("Only unencrypted standalone QCOW2 images are supported.");
            uint start = 72;
            if (version == 3)
            {
                if (header.Length < 104 || BinaryPrimitives.ReadUInt64BigEndian(header.AsSpan(72)) != 0)
                    throw new InvalidDataException("Unsupported QCOW2 incompatible features (including external data files).");
                start = BinaryPrimitives.ReadUInt32BigEndian(header.AsSpan(100));
            }
            var clusterSize = 1L << (int)clusterBits;
            if (start < (version == 3 ? 104 : 72) || start > clusterSize - 8 || start % 8 != 0)
                throw new InvalidDataException("Invalid QCOW2 header extension boundary.");
            stream.Position = start;
            var extensionHeader = new byte[8];
            bool terminated = false;
            while (stream.Position <= clusterSize - 8)
            {
                await stream.ReadExactlyAsync(extensionHeader, ct);
                var type = BinaryPrimitives.ReadUInt32BigEndian(extensionHeader);
                var size = BinaryPrimitives.ReadUInt32BigEndian(extensionHeader.AsSpan(4));
                if (type == 0 && size == 0) { terminated = true; break; }
                // Refuse extension types that can name an external file, even if an
                // inconsistent image omitted the required incompatible feature bit.
                if (type is 0x44415441 or 0xe2792aca)
                    throw new InvalidDataException("QCOW2 references external storage.");
                var padded = ((long)size + 7) & ~7L;
                if (padded > clusterSize - stream.Position)
                    throw new InvalidDataException("Invalid QCOW2 extension length.");
                stream.Position += padded;
            }
            if (!terminated) throw new InvalidDataException("Unterminated QCOW2 extensions.");
        }
        stream.Position = 0;
        var digest = Convert.ToHexString(await SHA256.HashDataAsync(stream, ct)).ToLowerInvariant();
        info.Refresh();
        if (!info.Exists || info.Length != length || info.LastWriteTimeUtc != modified || stream.Length != length)
            throw new InvalidDataException("Image changed during verification.");
        return (digest, qcow ? "qcow2" : "raw");
    }
}
