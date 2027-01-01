using System.Buffers.Binary;
using System.IO.Compression;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;

namespace Telos.AndroidVm;

/// <summary>
/// Offline verification of the signed Android guest artifact. This validates the
/// actual v2 and v3 signed content, not merely a certificate copied into an APK.
/// Format: https://source.android.com/docs/security/features/apksigning/v2
/// and https://source.android.com/docs/security/features/apksigning/v3 .
/// The pin is the public release signing certificate SHA-256, independently
/// verified on the official signed Telos v1.46.526 APK (apksigner in release CI).
/// </summary>
internal static class TelosApkVerifier
{
    internal const string PackageName = "com.dimitris.telos.release";
    internal const string ReleaseSignerSha256 = "7bb1f24adb5bb7758245b896bb337051e7c6939d32cd105aa532a853d0d4ccca";
    internal const long MaxApkBytes = 512L * 1024 * 1024;
    private const int ChunkBytes = 1024 * 1024;
    private const long MaxSigningBlockBytes = 32L * 1024 * 1024;
    private const uint V2 = 0x7109871a;
    private const uint V3 = 0xf05368c0;
    private const uint V31 = 0x1b93ad61;
    private const uint ProofOfRotation = 0x3ba06f8c;

    internal sealed record Identity(string Version, long VersionCode, int MinSdk, int? MaxSdk,
        string Abi, string Sha256, long SizeBytes);

    internal static Identity VerifyOfficial(string path, string version, string abi, string? expectedSha256,
        CancellationToken ct = default) =>
        Verify(path, version, abi, expectedSha256, ReleaseSignerSha256, ct);

    // Independent fixture tests use an ephemeral certificate pin. Production
    // always calls VerifyOfficial with the immutable release pin above.
    internal static Identity Verify(string path, string version, string abi, string? expectedSha256,
        string signerSha256, CancellationToken ct = default)
    {
        if (abi is not ("arm64-v8a" or "x86_64")) throw Invalid("Unsupported guest ABI.");
        if (!TelosReleaseVersion.TryParseVersion(version, out _)) throw Invalid("Invalid expected release version.");
        var pin = Convert.FromHexString(signerSha256);
        if (pin.Length != 32) throw Invalid("Invalid certificate pin.");
        using var file = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
        if (file.Length is < 128 or > MaxApkBytes) throw Invalid("APK file size is outside bounds.");
        var digest = HashWholeFile(file, ct);
        if (expectedSha256 != null &&
            (!TelosReleaseVersion.IsSha256(expectedSha256) ||
             !CryptographicOperations.FixedTimeEquals(digest, Convert.FromHexString(expectedSha256))))
            throw Invalid("APK SHA-256 does not match the release metadata.");
        var sections = FindSections(file);
        var signed = ReadSigningBlock(file, sections);
        if (!signed.TryGetValue(V2, out var v2) || !signed.TryGetValue(V3, out var v3))
            throw Invalid("Official release must contain APK Signature Scheme v2 and v3.");
        // Rotation/pin changes require a deliberately reviewed host update. Do
        // not install a different v3.1 signer which newer guests would prefer.
        if (signed.ContainsKey(V31)) throw Invalid("Unsupported v3.1 signer; release pin must be reviewed.");
        var contentDigests = new Dictionary<HashAlgorithmName, byte[]>();
        VerifySigner(file, sections, v2, false, pin, contentDigests, ct);
        var v3Range = VerifySigner(file, sections, v3, true, pin, contentDigests, ct);
        file.Position = 0;
        using var archive = new ZipArchive(file, ZipArchiveMode.Read, leaveOpen: true);
        var entries = archive.Entries;
        var manifests = entries.Where(e => e.FullName == "AndroidManifest.xml").ToList();
        if (manifests.Count != 1 || manifests[0].Length is <= 0 or > 2 * 1024 * 1024)
            throw Invalid("APK has no unique bounded Android manifest.");
        var abis = new HashSet<string>(StringComparer.Ordinal);
        foreach (var e in entries)
        {
            var name = e.FullName.Split('/');
            if (name.Length >= 3 && name[0] == "lib" && name[2].Length > 0) abis.Add(name[1]);
        }
        if (!abis.SetEquals(new[] { abi })) throw Invalid("APK native ABI does not match the selected guest.");
        using var manifestStream = manifests[0].Open();
        var manifestBytes = new byte[checked((int)manifests[0].Length)];
        manifestStream.ReadExactly(manifestBytes);
        if (manifestStream.ReadByte() != -1) throw Invalid("APK manifest exceeded declared size.");
        var manifest = BinaryApkManifest.Parse(manifestBytes);
        if (manifest.Package != PackageName) throw Invalid("APK package does not match the official Telos release.");
        if (manifest.Version != version) throw Invalid("APK versionName does not match the release tag.");
        if (manifest.VersionCode <= 0) throw Invalid("Invalid APK versionCode.");
        // The guest uses v3 from API 28 onward; ensure the single pinned
        // v3 signer covers the supported SDK range (v2 is also pinned).
        if (v3Range.Min > Math.Max(28, manifest.MinSdk) ||
            v3Range.Max < (manifest.MaxSdk ?? int.MaxValue))
            throw Invalid("The release signer does not cover the manifest SDK range.");
        return new Identity(manifest.Version, manifest.VersionCode, manifest.MinSdk, manifest.MaxSdk,
            abi, Convert.ToHexString(digest).ToLowerInvariant(), file.Length);
    }

    private sealed record Sections(long BlockStart, long CentralDirectoryStart, long EocdStart, byte[] Eocd);

    private static Sections FindSections(FileStream file)
    {
        int length = (int)Math.Min(file.Length, 22 + 65535);
        file.Position = file.Length - length;
        byte[] tail = new byte[length]; file.ReadExactly(tail);
        int eocd = -1;
        for (int i = length - 22; i >= 0; i--)
            if (U32(tail, i) == 0x06054b50 && i + 22 + U16(tail, i + 20) == length)
            { eocd = i; break; }
        if (eocd < 0) throw Invalid("APK ZIP end record not found.");
        long eocdOffset = file.Length - length + eocd;
        if (U16(tail, eocd + 4) != 0 || U16(tail, eocd + 6) != 0 ||
            U16(tail, eocd + 8) != U16(tail, eocd + 10) ||
            U16(tail, eocd + 10) == ushort.MaxValue)
            throw Invalid("Multi-disk or ZIP64 APK is not supported.");
        long central = U32(tail, eocd + 16), size = U32(tail, eocd + 12);
        if (central < 32 || size == uint.MaxValue || central + size != eocdOffset)
            throw Invalid("APK ZIP central directory is invalid.");
        var footer = new byte[24]; file.Position = central - footer.Length; file.ReadExactly(footer);
        if (!footer.AsSpan(8).SequenceEqual("APK Sig Block 42"u8))
            throw Invalid("APK signing block magic is missing.");
        ulong blockSize = BinaryPrimitives.ReadUInt64LittleEndian(footer);
        if (blockSize < 24 || blockSize > (ulong)MaxSigningBlockBytes || blockSize > (ulong)(central - 8))
            throw Invalid("APK signing block size is invalid.");
        long start = central - checked((long)blockSize) - 8;
        var header = new byte[8]; file.Position = start; file.ReadExactly(header);
        if (BinaryPrimitives.ReadUInt64LittleEndian(header) != blockSize)
            throw Invalid("APK signing block size fields differ.");
        return new Sections(start, central, eocdOffset, tail[eocd..]);
    }

    private static Dictionary<uint, byte[]> ReadSigningBlock(FileStream file, Sections s)
    {
        var result = new Dictionary<uint, byte[]>();
        long end = s.CentralDirectoryStart - 24;
        file.Position = s.BlockStart + 8;
        var sizeBytes = new byte[8]; var idBytes = new byte[4];
        while (file.Position < end)
        {
            if (end - file.Position < 12) throw Invalid("Truncated APK signing block.");
            file.ReadExactly(sizeBytes);
            ulong size = BinaryPrimitives.ReadUInt64LittleEndian(sizeBytes);
            if (size < 4 || size > (ulong)(end - file.Position))
                throw Invalid("Invalid APK signing block pair.");
            file.ReadExactly(idBytes);
            uint id = BinaryPrimitives.ReadUInt32LittleEndian(idBytes);
            var pair = new byte[checked((int)size - 4)];
            file.ReadExactly(pair);
            if (!result.TryAdd(id, pair)) throw Invalid("Duplicate APK signing block identifier.");
        }
        if (file.Position != end) throw Invalid("APK signing block has trailing bytes.");
        return result;
    }

    private static (int Min, int Max) VerifySigner(FileStream file, Sections sections, byte[] block,
        bool v3, byte[] pin, Dictionary<HashAlgorithmName, byte[]> contentDigests, CancellationToken ct)
    {
        var outer = new Bytes(block);
        var signers = new Bytes(outer.Part()); outer.End();
        var signer = new Bytes(signers.Part());
        // The approved Telos release uses one signer, never a signer set or rotation.
        signers.End();
        byte[] signedData = signer.Part();
        uint min = 0, max = int.MaxValue;
        if (v3) { min = signer.UInt(); max = signer.UInt(); }
        var signatures = Records(signer.Part());
        byte[] publicKey = signer.Part(); signer.End();
        var data = new Bytes(signedData);
        var digests = Records(data.Part());
        var certificates = new Bytes(data.Part());
        byte[] certificate = certificates.Part();
        while (certificates.Remaining > 0) _ = certificates.Part();
        if (!CryptographicOperations.FixedTimeEquals(SHA256.HashData(certificate), pin))
            throw Invalid("APK signer SHA-256 does not match the approved Telos release certificate.");
        if (v3 && (data.UInt() != min || data.UInt() != max || min > max || max > int.MaxValue))
            throw Invalid("APK v3 signer SDK ranges differ or are invalid.");
        var attrs = new Bytes(data.Part());
        while (attrs.Remaining != 0)
        {
            var attr = new Bytes(attrs.Part());
            uint id = attr.UInt();
            if (id == ProofOfRotation)
                throw Invalid("APK signer rotation is not approved by the host certificate pin.");
            // Other attributes are authenticated by the signedData signature.
        }
        // Current apksig emits an empty, length-prefixed extension after v2
        // attributes. Accept exactly this signed empty extension, not arbitrary trailing data.
        if (!v3 && data.Remaining == 4 && data.UInt() != 0)
            throw Invalid("Unsupported v2 signedData extension.");
        data.End();
        if (signatures.Count == 0 ||
            !signatures.Select(r => r.Algorithm).SequenceEqual(digests.Select(r => r.Algorithm)))
            throw Invalid("APK signature/digest algorithm lists disagree.");
        using var cert = new X509Certificate2(certificate);
        for (int i = 0; i < signatures.Count; i++)
        {
            ct.ThrowIfCancellationRequested();
            uint alg = signatures[i].Algorithm;
            var hash = alg switch
            {
                0x0101 or 0x0103 or 0x0201 => HashAlgorithmName.SHA256,
                0x0102 or 0x0104 or 0x0202 => HashAlgorithmName.SHA512,
                _ => throw Invalid("APK uses an unsupported signature algorithm."),
            };
            bool verified;
            if (alg is 0x0101 or 0x0102 or 0x0103 or 0x0104)
            {
                using var rsa = cert.GetRSAPublicKey() ?? throw Invalid("APK signer key is not RSA.");
                if (!rsa.ExportSubjectPublicKeyInfo().AsSpan().SequenceEqual(publicKey))
                    throw Invalid("APK signer public key differs from certificate.");
                var padding = alg is 0x0101 or 0x0102 ? RSASignaturePadding.Pss : RSASignaturePadding.Pkcs1;
                verified = rsa.VerifyData(signedData, signatures[i].Value, hash, padding);
            }
            else
            {
                using var ec = cert.GetECDsaPublicKey() ?? throw Invalid("APK signer key is not EC.");
                if (!ec.ExportSubjectPublicKeyInfo().AsSpan().SequenceEqual(publicKey))
                    throw Invalid("APK signer public key differs from certificate.");
                verified = ec.VerifyData(signedData, signatures[i].Value, hash, DSASignatureFormat.Rfc3279DerSequence);
            }
            if (!verified) throw Invalid("APK signer cryptographic signature is invalid.");
            if (!contentDigests.TryGetValue(hash, out var digest))
                contentDigests[hash] = digest = ContentDigest(file, sections, hash, ct);
            if (!CryptographicOperations.FixedTimeEquals(digest, digests[i].Value))
                throw Invalid("APK signed content digest is invalid.");
        }
        return ((int)min, (int)max);
    }

    private sealed record AlgorithmRecord(uint Algorithm, byte[] Value);
    private static List<AlgorithmRecord> Records(byte[] bytes)
    {
        var all = new Bytes(bytes); var result = new List<AlgorithmRecord>();
        var seen = new HashSet<uint>();
        while (all.Remaining > 0)
        {
            var row = new Bytes(all.Part()); uint alg = row.UInt(); var value = row.Part(); row.End();
            if (!seen.Add(alg) || value.Length == 0) throw Invalid("Invalid APK signer algorithm record.");
            result.Add(new AlgorithmRecord(alg, value));
        }
        return result;
    }

    private static byte[] ContentDigest(FileStream file, Sections s, HashAlgorithmName hash, CancellationToken ct)
    {
        // Per AOSP: split each section independently into 1 MiB chunks; not
        // a single streaming digest of the APK (the signing block is excluded).
        byte[] eocd = (byte[])s.Eocd.Clone();
        BinaryPrimitives.WriteUInt32LittleEndian(eocd.AsSpan(16, 4), checked((uint)s.BlockStart));
        long centralSize = s.EocdStart - s.CentralDirectoryStart;
        long Count(long n) => (n + ChunkBytes - 1) / ChunkBytes;
        uint chunks = checked((uint)(Count(s.BlockStart) + Count(centralSize) + Count(eocd.Length)));
        using var combined = IncrementalHash.CreateHash(hash);
        using var segment = IncrementalHash.CreateHash(hash);
        byte[] header = new byte[5]; header[0] = 0x5a;
        BinaryPrimitives.WriteUInt32LittleEndian(header.AsSpan(1), chunks);
        combined.AppendData(header);
        header[0] = 0xa5;
        void Append(ReadOnlySpan<byte> chunk)
        {
            ct.ThrowIfCancellationRequested();
            BinaryPrimitives.WriteUInt32LittleEndian(header.AsSpan(1), (uint)chunk.Length);
            segment.AppendData(header); segment.AppendData(chunk);
            combined.AppendData(segment.GetHashAndReset());
        }
        var buffer = new byte[ChunkBytes];
        void Section(long offset, long count)
        {
            file.Position = offset;
            while (count != 0)
            {
                int n = (int)Math.Min(buffer.Length, count);
                file.ReadExactly(buffer.AsSpan(0, n)); Append(buffer.AsSpan(0, n)); count -= n;
            }
        }
        Section(0, s.BlockStart); Section(s.CentralDirectoryStart, centralSize);
        for (int offset = 0; offset < eocd.Length; offset += ChunkBytes)
            Append(eocd.AsSpan(offset, Math.Min(ChunkBytes, eocd.Length - offset)));
        return combined.GetHashAndReset();
    }

    private static byte[] HashWholeFile(FileStream file, CancellationToken ct)
    {
        file.Position = 0; using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
        byte[] buf = new byte[128 * 1024]; int n;
        while ((n = file.Read(buf)) != 0) { ct.ThrowIfCancellationRequested(); hash.AppendData(buf, 0, n); }
        return hash.GetHashAndReset();
    }

    private static ushort U16(byte[] data, int offset)
    {
        if (offset < 0 || offset > data.Length - 2) throw Invalid("Truncated APK field.");
        return BinaryPrimitives.ReadUInt16LittleEndian(data.AsSpan(offset, 2));
    }

    private static uint U32(byte[] data, int offset)
    {
        if (offset < 0 || offset > data.Length - 4) throw Invalid("Truncated APK field.");
        return BinaryPrimitives.ReadUInt32LittleEndian(data.AsSpan(offset, 4));
    }

    private sealed class Bytes(byte[] data)
    {
        private int _offset;
        internal int Remaining => data.Length - _offset;
        internal uint UInt() { uint n = U32(data, _offset); _offset += 4; return n; }
        internal byte[] Part()
        {
            uint size = UInt();
            if (size > (uint)Remaining) throw Invalid("Truncated APK length-prefixed field.");
            int n = checked((int)size);
            var part = data.AsSpan(_offset, n).ToArray(); _offset += n; return part;
        }
        internal void End()
        {
            if (Remaining != 0) throw Invalid("Unexpected trailing APK signer data.");
        }
    }

    private static InvalidDataException Invalid(string message) => new(message);

    // Android AXML manifest: parse the authenticated package/version/minSdk,
    // not untrusted plain-text substring matches.
    private static class BinaryApkManifest
    {
        private const uint NoIndex = uint.MaxValue;
        private const uint Utf8Flag = 0x100;
        private const ushort StringPool = 0x0001, Xml = 0x0003, StartElement = 0x0102;
        private const byte TypeString = 0x03, TypeIntDec = 0x10, TypeIntHex = 0x11;
        private const string AndroidNamespace = "http://schemas.android.com/apk/res/android"; // XML namespace, never fetched.
        internal sealed record Manifest(string Package, string Version, long VersionCode, int MinSdk, int? MaxSdk);

        internal static Manifest Parse(byte[] xml)
        {
            if (xml.Length < 8 || U16(xml, 0) != Xml || U32(xml, 4) != xml.Length)
                throw Invalid("APK AndroidManifest is not binary Android XML.");
            int offset = U16(xml, 2);
            if (offset < 8 || offset > xml.Length) throw Invalid("Malformed XML header.");
            Pool? pool = null;
            string? package = null, version = null;
            uint? versionCode = null;
            uint versionMajor = 0;
            int minSdk = 1; int? maxSdk = null;
            bool seenManifest = false, seenUsesSdk = false;
            while (offset < xml.Length)
            {
                if (offset > xml.Length - 8) throw Invalid("Truncated XML chunk.");
                ushort type = U16(xml, offset), header = U16(xml, offset + 2);
                uint size = U32(xml, offset + 4);
                if (header < 8 || size < header || size > xml.Length - offset)
                    throw Invalid("Malformed XML chunk length.");
                int end = offset + checked((int)size);
                if (type == StringPool)
                {
                    if (pool != null) throw Invalid("Duplicate XML string pool.");
                    pool = new Pool(xml, offset, header, end);
                }
                else if (type == StartElement)
                {
                    if (pool == null || header < 16 || end - (offset + header) < 20)
                        throw Invalid("Invalid XML element.");
                    int ext = offset + header;
                    string element = pool.Get(U32(xml, ext + 4));
                    ushort attrStart = U16(xml, ext + 8), attrSize = U16(xml, ext + 10), count = U16(xml, ext + 12);
                    long attrsEnd = (long)ext + attrStart + (long)attrSize * count;
                    if (attrStart < 20 || attrSize < 20 || attrsEnd > end) throw Invalid("Invalid XML attributes.");
                    if (element is "manifest" or "uses-sdk")
                    {
                        if (element == "manifest")
                        {
                            if (seenManifest) throw Invalid("Duplicate manifest element.");
                            seenManifest = true;
                        }
                        else
                        {
                            if (seenUsesSdk) throw Invalid("Duplicate manifest uses-sdk element.");
                            seenUsesSdk = true;
                        }
                        var seen = new HashSet<string>(StringComparer.Ordinal);
                        for (int i = 0; i < count; i++)
                        {
                            int attr = ext + attrStart + i * attrSize;
                            uint ns = U32(xml, attr), name = U32(xml, attr + 4), raw = U32(xml, attr + 8);
                            if (U16(xml, attr + 12) < 8) throw Invalid("Invalid XML attribute value.");
                            byte valueType = xml[attr + 15]; uint value = U32(xml, attr + 16);
                            string key = pool.Get(name);
                            bool android = ns != NoIndex && pool.Get(ns) == AndroidNamespace;
                            string StringValue()
                            {
                                if (valueType != TypeString) throw Invalid("Expected string manifest attribute.");
                                string typed = pool.Get(value);
                                if (raw != NoIndex && pool.Get(raw) != typed)
                                    throw Invalid("Manifest string representations disagree.");
                                return typed;
                            }
                            uint IntValue() => valueType is TypeIntDec or TypeIntHex ? value
                                : throw Invalid("Expected integer manifest attribute.");
                            bool isWanted = element == "manifest" && ((ns == NoIndex && key == "package") ||
                                android && (key is "versionName" or "versionCode" or "versionCodeMajor")) ||
                                element == "uses-sdk" && android && (key is "minSdkVersion" or "maxSdkVersion");
                            if (!isWanted) continue;
                            if (!seen.Add(key)) throw Invalid("Duplicate manifest attribute.");
                            if (element == "manifest")
                            {
                                if (key == "package") package = StringValue();
                                else if (key == "versionName") version = StringValue();
                                else if (key == "versionCode") versionCode = IntValue();
                                else if (key == "versionCodeMajor") versionMajor = IntValue();
                            }
                            else
                            {
                                uint sdk = IntValue();
                                if (sdk == 0 || sdk > int.MaxValue) throw Invalid("Invalid manifest SDK.");
                                if (key == "minSdkVersion") minSdk = (int)sdk;
                                else maxSdk = (int)sdk;
                            }
                        }
                    }
                }
                offset = end;
            }
            if (string.IsNullOrEmpty(package) || string.IsNullOrEmpty(version) || versionCode == null ||
                versionMajor > int.MaxValue || (maxSdk != null && maxSdk < minSdk))
                throw Invalid("APK manifest is missing release identity or SDK metadata.");
            long code = ((long)versionMajor << 32) | versionCode.Value;
            return new Manifest(package, version, code, minSdk, maxSdk);
        }

        private sealed class Pool
        {
            private readonly byte[] _xml;
            private readonly int _offset, _header, _stringsStart, _stringsEnd, _count;
            private readonly bool _utf8;
            internal Pool(byte[] xml, int offset, int header, int end)
            {
                if (header < 28) throw Invalid("Invalid XML string pool.");
                _xml = xml; _offset = offset; _header = header;
                uint count = U32(xml, offset + 8), styles = U32(xml, offset + 12);
                uint flags = U32(xml, offset + 16), strings = U32(xml, offset + 20),
                    styleStart = U32(xml, offset + 24);
                if (count > 65536 || (ulong)header + ((ulong)count + styles) * 4 > strings ||
                    strings > end - offset || (styleStart != 0 && (styleStart < strings || styleStart > end - offset)))
                    throw Invalid("Malformed XML string pool bounds.");
                _count = (int)count; _utf8 = (flags & Utf8Flag) != 0;
                _stringsStart = offset + checked((int)strings);
                _stringsEnd = styleStart == 0 ? end : offset + checked((int)styleStart);
            }
            internal string Get(uint index)
            {
                if (index >= _count) throw Invalid("Invalid XML string index.");
                uint relative = U32(_xml, _offset + _header + checked((int)index * 4));
                if (relative >= _stringsEnd - _stringsStart) throw Invalid("Invalid XML string offset.");
                int p = _stringsStart + checked((int)relative);
                int ByteLength()
                {
                    if (p >= _stringsEnd) throw Invalid("Truncated UTF-8 string length.");
                    int first = _xml[p++];
                    if ((first & 0x80) == 0) return first;
                    if (p >= _stringsEnd) throw Invalid("Truncated UTF-8 string length.");
                    return ((first & 0x7f) << 8) | _xml[p++];
                }
                int CharLength()
                {
                    if (p > _stringsEnd - 2) throw Invalid("Truncated UTF-16 string length.");
                    int first = U16(_xml, p); p += 2;
                    if ((first & 0x8000) == 0) return first;
                    if (p > _stringsEnd - 2) throw Invalid("Truncated UTF-16 string length.");
                    int value = ((first & 0x7fff) << 16) | U16(_xml, p); p += 2; return value;
                }
                if (_utf8)
                {
                    _ = ByteLength(); int n = ByteLength();
                    if (n >= _stringsEnd - p || _xml[p + n] != 0) throw Invalid("Invalid UTF-8 XML string.");
                    return new UTF8Encoding(false, true).GetString(_xml, p, n);
                }
                else
                {
                    int chars = CharLength();
                    if (p > _stringsEnd - 2 || chars > (_stringsEnd - p - 2) / 2 || U16(_xml, p + chars * 2) != 0)
                        throw Invalid("Invalid UTF-16 XML string.");
                    return new UnicodeEncoding(false, false, true).GetString(_xml, p, chars * 2);
                }
            }
        }
    }
}
