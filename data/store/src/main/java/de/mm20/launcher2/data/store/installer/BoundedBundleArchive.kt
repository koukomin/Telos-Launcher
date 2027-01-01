package de.mm20.launcher2.data.store.installer

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.zip.CRC32

internal enum class BundleArchiveFailure { Limit, Unsafe, Invalid, Encrypted }
internal class BundleArchiveException(val failure: BundleArchiveFailure) : IOException(failure.name)

internal data class BundleArchiveLimits(
    val maxEntries: Int = 4_096,
    val maxSourceBytes: Long = 4L * 1024 * 1024 * 1024,
    val maxFileBytes: Long = 2L * 1024 * 1024 * 1024,
    val maxExtractedBytes: Long = 4L * 1024 * 1024 * 1024,
    val maxMetadataBytes: Long = 1024 * 1024,
    val maxCentralDirectoryBytes: Long = 16L * 1024 * 1024,
)

internal val SAFE_BUNDLE_LIMITS = BundleArchiveLimits()

/** Bounded even when the provider or ZIP header lies about the size. */
internal fun copyBundleBytes(
    input: InputStream,
    output: OutputStream,
    maxBytes: Long,
    checkCancelled: () -> Unit = {},
    onBytes: (Int) -> Unit = {},
): Long {
    var count = 0L
    val buffer = ByteArray(64 * 1024)
    while (true) {
        checkCancelled()
        var read = input.read(buffer)
        if (read == -1) return count
        if (read == 0) {
            val one = input.read()
            if (one == -1) return count
            buffer[0] = one.toByte()
            read = 1
        }
        if (read.toLong() > maxBytes - count) throw BundleArchiveException(BundleArchiveFailure.Limit)
        onBytes(read)
        output.write(buffer, 0, read)
        count += read
    }
}

/** Check the ordinary ZIP EOCD before opening a library which indexes the central directory.
 * ZIP64 or multi-disk containers are not supported by this bounded preview. */
internal fun checkBundleCentralDirectory(file: File, limits: BundleArchiveLimits): Int {
    val length = file.length()
    if (length > limits.maxSourceBytes) throw BundleArchiveException(BundleArchiveFailure.Limit)
    if (length < 22) throw BundleArchiveException(BundleArchiveFailure.Invalid)
    RandomAccessFile(file, "r").use { input ->
        val tail = ByteArray(minOf(length, 65_557L).toInt())
        input.seek(length - tail.size)
        input.readFully(tail)
        fun u16(i: Int) = (tail[i].toInt() and 255) or ((tail[i + 1].toInt() and 255) shl 8)
        fun u32(i: Int): Long = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
        for (i in tail.size - 22 downTo 0) {
            if (u32(i) != 0x06054b50L || i + 22 + u16(i + 20) != tail.size) continue
            val disk = u16(i + 4)
            val centralDisk = u16(i + 6)
            val diskCount = u16(i + 8)
            val count = u16(i + 10)
            val centralSize = u32(i + 12)
            val centralOffset = u32(i + 16)
            if (disk != 0 || centralDisk != 0 || diskCount != count ||
                count == 0xffff || centralSize == 0xffffffffL || centralOffset == 0xffffffffL)
                throw BundleArchiveException(BundleArchiveFailure.Invalid)
            if (count > limits.maxEntries || centralSize > limits.maxCentralDirectoryBytes)
                throw BundleArchiveException(BundleArchiveFailure.Limit)
            val eocdOffset = length - tail.size + i
            if (count == 0 || centralSize < count * 46L || centralOffset + centralSize != eocdOffset)
                throw BundleArchiveException(BundleArchiveFailure.Invalid)
            // EOCD count may lie. Walk central records using fixed-size headers before
            // Commons Compress allocates its index; every variable field stays in bounds.
            input.seek(centralOffset)
            val header = ByteArray(46)
            fun headerU16(offset: Int) = (header[offset].toInt() and 255) or
                ((header[offset + 1].toInt() and 255) shl 8)
            fun headerU32(offset: Int) = headerU16(offset).toLong() or (headerU16(offset + 2).toLong() shl 16)
            val occupied = mutableListOf<Pair<Long, Long>>()
            repeat(count) {
                if (input.filePointer + header.size > eocdOffset)
                    throw BundleArchiveException(BundleArchiveFailure.Invalid)
                input.readFully(header)
                if (header[0] != 0x50.toByte() || header[1] != 0x4b.toByte() ||
                    header[2] != 0x01.toByte() || header[3] != 0x02.toByte())
                    throw BundleArchiveException(BundleArchiveFailure.Invalid)
                val nameLength = headerU16(28)
                val extraLength = headerU16(30)
                val commentLength = headerU16(32)
                if (nameLength !in 1..1024 || input.filePointer + nameLength + extraLength + commentLength > eocdOffset)
                    throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                val rawName = ByteArray(nameLength)
                input.readFully(rawName)
                // FAT ZIP names may be normalized by a reader (notably backslash ->
                // slash). Check the original bytes before any such repair or decoding.
                val rawPath = String(rawName, Charsets.ISO_8859_1)
                if (rawPath.startsWith('/') || '\\' in rawPath || ':' in rawPath ||
                    rawName.any { (it.toInt() and 255) < 32 || (it.toInt() and 255) == 127 } ||
                    rawPath.removeSuffix("/").split('/').any { it.isEmpty() || it == "." || it == ".." })
                    throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                val nextCentral = input.filePointer + extraLength + commentLength

                val flags = headerU16(8)
                val method = headerU16(10)
                val compressed = headerU32(20)
                val uncompressed = headerU32(24)
                val localOffset = headerU32(42)
                if ((flags and 1) != 0) throw BundleArchiveException(BundleArchiveFailure.Encrypted)
                if (method !in setOf(0, 8) || compressed == 0xffffffffL || uncompressed == 0xffffffffL ||
                    localOffset == 0xffffffffL || localOffset + 30 > centralOffset)
                    throw BundleArchiveException(BundleArchiveFailure.Invalid)

                // Do not accept conflicting local names or overlapping file payload locations.
                input.seek(localOffset)
                val local = ByteArray(30)
                input.readFully(local)
                fun localU16(offset: Int) = (local[offset].toInt() and 255) or
                    ((local[offset + 1].toInt() and 255) shl 8)
                val localNameLength = localU16(26)
                val localExtraLength = localU16(28)
                val dataStart = localOffset + local.size + localNameLength + localExtraLength
                if (local[0] != 0x50.toByte() || local[1] != 0x4b.toByte() ||
                    local[2] != 0x03.toByte() || local[3] != 0x04.toByte() ||
                    localU16(6) != flags || localU16(8) != method ||
                    localNameLength != nameLength || dataStart + compressed > centralOffset)
                    throw BundleArchiveException(BundleArchiveFailure.Invalid)
                val localName = ByteArray(localNameLength)
                input.readFully(localName)
                if (!rawName.contentEquals(localName)) throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                occupied.add(localOffset to dataStart + compressed)
                input.seek(nextCentral)
            }
            val sortedRanges = occupied.sortedBy { it.first }
            if (sortedRanges.zipWithNext().any { (left, right) -> left.second > right.first })
                throw BundleArchiveException(BundleArchiveFailure.Invalid)
            if (input.filePointer != eocdOffset) throw BundleArchiveException(BundleArchiveFailure.Invalid)
            return count
        }
    }
    throw BundleArchiveException(BundleArchiveFailure.Invalid)
}

internal fun safeBundleEntryName(name: String, directory: Boolean): String {
    // Do not repair a malicious name ("../", backslash, absolute path, drive prefix) into an
    // apparently safe one. Even ignored data entries must have well-formed relative paths.
    if (name.length !in 1..1024 || name.startsWith('/') || '\\' in name || ':' in name ||
        name.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() })
        throw BundleArchiveException(BundleArchiveFailure.Unsafe)
    val clean = if (directory) name.removeSuffix("/") else name
    if (clean.split('/').any { it.isBlank() || it == "." || it == ".." || it.length > 255 || it != it.trim() })
        throw BundleArchiveException(BundleArchiveFailure.Unsafe)
    if (!directory && name.endsWith('/')) throw BundleArchiveException(BundleArchiveFailure.Unsafe)
    return clean
}

internal fun safeBundlePackageName(packageName: String): Boolean =
    packageName.length in 3..255 && packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+"))

/** XAPK expansion files: only Android's exact main/patch.<version>.<package>.obb format. */
internal fun safeObbName(entryPath: String, packageName: String): String? {
    if (!safeBundlePackageName(packageName)) return null
    val clean = try { safeBundleEntryName(entryPath, false) } catch (_: BundleArchiveException) { return null }
    val parts = clean.split('/')
    val name = parts.last()
    if (parts.size != 1 && parts != listOf("Android", "obb", packageName, name)) return null
    val pattern = Regex("(?:main|patch)\\.[0-9]{1,20}\\." + Regex.escape(packageName) + "\\.obb")
    return name.takeIf { pattern.matches(it) }
}

internal data class BundleApkIdentity(val packageName: String, val versionCode: Long, val currentSigners: Set<String>)
internal enum class BundleSplitEvidence { Match, Unknown, Mismatch }

/** No standalone split metadata is not proof of a match. Only Android's final installer
 * can validate the complete selected split set when archive inspection cannot read it. */
internal fun compareBundleSplit(base: BundleApkIdentity, split: BundleApkIdentity?): BundleSplitEvidence = when {
    split == null -> BundleSplitEvidence.Unknown
    split.packageName != base.packageName || split.versionCode != base.versionCode -> BundleSplitEvidence.Mismatch
    split.currentSigners.isEmpty() -> BundleSplitEvidence.Unknown
    split.currentSigners != base.currentSigners -> BundleSplitEvidence.Mismatch
    else -> BundleSplitEvidence.Match
}

/** Extract only known APK/OBB files or bounded metadata; all outputs use private new names.
 * No archive attributes, including Unix types or permissions, are ever applied to outputs. */
internal class BoundedBundleArchive private constructor(
    private val zip: ZipFile,
    val entries: List<ZipArchiveEntry>,
    private val limits: BundleArchiveLimits,
) : Closeable {
    private var extractedBytes = 0L

    private fun copyEntry(entry: ZipArchiveEntry, output: OutputStream, max: Long, checkCancelled: () -> Unit): Long {
        if (entry.isDirectory || !zip.canReadEntryData(entry) || entry.size < 0 || entry.crc < 0)
            throw BundleArchiveException(BundleArchiveFailure.Invalid)
        if (entry.size > max || entry.size > limits.maxExtractedBytes - extractedBytes)
            throw BundleArchiveException(BundleArchiveFailure.Limit)
        val crc = CRC32()
        val checkedOutput = object : OutputStream() {
            override fun write(b: Int) { crc.update(b); output.write(b) }
            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                crc.update(buffer, offset, length)
                output.write(buffer, offset, length)
            }
        }
        val count = zip.getInputStream(entry).use { input ->
            copyBundleBytes(input, checkedOutput, max, checkCancelled) { length ->
                if (length.toLong() > limits.maxExtractedBytes - extractedBytes)
                    throw BundleArchiveException(BundleArchiveFailure.Limit)
                extractedBytes += length
            }
        }
        if (count != entry.size || crc.value != entry.crc)
            throw BundleArchiveException(BundleArchiveFailure.Invalid)
        return count
    }

    fun metadata(entry: ZipArchiveEntry, checkCancelled: () -> Unit): String {
        if (entry.name != "info.json" && entry.name != "manifest.json")
            throw BundleArchiveException(BundleArchiveFailure.Unsafe)
        val output = ByteArrayOutputStream()
        copyEntry(entry, output, limits.maxMetadataBytes, checkCancelled)
        return output.toString(Charsets.UTF_8.name())
    }

    fun extract(entry: ZipArchiveEntry, directory: File, outputName: String, checkCancelled: () -> Unit): File {
        val ext = entry.name.substringAfterLast('.').lowercase(Locale.ROOT)
        if (ext !in setOf("apk", "obb") || !outputName.matches(Regex("(?:split|obb)_[0-9]+\\.(?:apk|obb)")) ||
            outputName.substringAfterLast('.') != ext)
            throw BundleArchiveException(BundleArchiveFailure.Unsafe)
        val parent = directory.canonicalFile
        val destination = File(parent, outputName)
        if (Files.isSymbolicLink(directory.toPath()) || !parent.isDirectory || destination.canonicalFile.parentFile != parent)
            throw BundleArchiveException(BundleArchiveFailure.Unsafe)
        var created = false
        try {
            Files.newOutputStream(destination.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { output ->
                created = true
                copyEntry(entry, output, limits.maxFileBytes, checkCancelled)
            }
            return destination
        } catch (error: Exception) {
            if (created) destination.delete()
            throw error
        }
    }

    override fun close() { zip.close() }

    companion object {
        fun open(file: File, limits: BundleArchiveLimits = SAFE_BUNDLE_LIMITS, checkCancelled: () -> Unit = {}): BoundedBundleArchive {
            val announcedCount = checkBundleCentralDirectory(file, limits)
            checkCancelled()
            val zip = ZipFile.builder().setFile(file).get()
            try {
                val entries = mutableListOf<ZipArchiveEntry>()
                val seen = linkedMapOf<String, Boolean>()
                val enumeration = zip.entries
                while (enumeration.hasMoreElements()) {
                    checkCancelled()
                    if (entries.size >= limits.maxEntries) throw BundleArchiveException(BundleArchiveFailure.Limit)
                    val entry = enumeration.nextElement()
                    val safe = java.text.Normalizer.normalize(safeBundleEntryName(entry.name, entry.isDirectory), java.text.Normalizer.Form.NFC).lowercase(Locale.ROOT)
                    if (seen.put(safe, entry.isDirectory) != null)
                        throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                    val type = entry.unixMode and 0xf000
                    if (entry.isUnixSymlink || (type != 0 && type != (if (entry.isDirectory) 0x4000 else 0x8000)))
                        throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                    if (entry.generalPurposeBit.usesEncryption())
                        throw BundleArchiveException(BundleArchiveFailure.Encrypted)
                    if (!entry.isDirectory && (entry.method !in setOf(0, 8) || !zip.canReadEntryData(entry)))
                        throw BundleArchiveException(BundleArchiveFailure.Invalid)
                    entries.add(entry)
                }
                if (entries.size != announcedCount) throw BundleArchiveException(BundleArchiveFailure.Invalid)
                for (path in seen.keys) {
                    var prefix = path.substringBeforeLast('/', "")
                    while (prefix.isNotEmpty()) {
                        if (seen[prefix] == false) throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                        prefix = prefix.substringBeforeLast('/', "")
                    }
                }
                return BoundedBundleArchive(zip, entries, limits)
            } catch (error: Exception) {
                zip.close()
                throw error
            }
        }
    }
}
