package de.mm20.launcher2.backup

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** Validates snapshot ZIP structure and checksums inside a private staging directory. */
object TelosBackupVerifier {
    internal const val maxSnapshotBytes = 16L * 1024 * 1024 * 1024
    private const val MANIFEST = ".telos-manifest.json"
    private const val MAX_ENTRY_COUNT = 65_536
    private const val MAX_MANIFEST_BYTES = 16 * 1024 * 1024
    private val hashFormat = Regex("[0-9a-f]{64}")

    /** Checks whether a legacy backup is a readable ZIP with safe entry names. */
    fun verifyZipArchive(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || file.length() < 22) return false
        return try {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                if (!entries.hasMoreElements()) return false
                val seen = mutableSetOf<String>()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = if (entry.isDirectory) entry.name.removeSuffix("/") else entry.name
                    validatePath(name)
                    if (!seen.add(name)) return false
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    internal fun writeSnapshotZip(source: File, output: File, checkpoint: () -> Unit) {
        val root = source.toPath()
        val entries = mutableListOf<Entry>()
        var remaining = maxSnapshotBytes
        ZipOutputStream(output.outputStream().buffered()).use { zip ->
            Files.walk(root).use { paths ->
                val iterator = paths.iterator()
                while (iterator.hasNext()) {
                    checkpoint()
                    val path = iterator.next()
                    if (Files.isDirectory(path, NOFOLLOW_LINKS)) continue
                    if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) throw IOException("Unsupported snapshot file")
                    val name = root.relativize(path).toFile().invariantSeparatorsPath
                    validatePath(name)
                    if (name == MANIFEST || entries.size >= MAX_ENTRY_COUNT) {
                        throw IOException("Invalid snapshot entry count or reserved filename")
                    }
                    val size = Files.size(path)
                    if (size !in 0..remaining) throw IOException("Snapshot size limit exceeded")
                    zip.putNextEntry(ZipEntry(name))
                    val hash = Files.newInputStream(path, NOFOLLOW_LINKS).use { input ->
                        copyAndHash(input, zip, size, checkpoint)
                    }
                    zip.closeEntry()
                    entries += Entry(name, size, hash)
                    remaining -= size
                }
            }
            if (entries.isEmpty()) throw IOException("Snapshot contains no components")
            val manifest = buildJsonObject {
                put("entries", JsonArray(entries.map { entry ->
                    buildJsonObject {
                        put("path", entry.path)
                        put("size", entry.size)
                        put("sha256", entry.hash)
                    }
                }))
            }.toString().toByteArray(Charsets.UTF_8)
            if (manifest.size > MAX_MANIFEST_BYTES) throw IOException("Snapshot manifest is too large")
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest)
            zip.closeEntry()
        }
    }

    internal fun extractSnapshotZip(source: File, target: File, checkpoint: () -> Unit) {
        ZipFile(source).use { zip ->
            if (zip.size() !in 2..(MAX_ENTRY_COUNT + 1)) throw IOException("Invalid snapshot entry count")
            val declared = readManifest(zip, checkpoint)
            if (declared.size + 1 != zip.size()) throw IOException("Archive does not match the snapshot manifest")
            val restored = mutableSetOf<String>()
            val entries = zip.entries()
            val root = target.canonicalFile.toPath()
            while (entries.hasMoreElements()) {
                checkpoint()
                val entry = entries.nextElement()
                if (entry.name == MANIFEST) continue
                validatePath(entry.name)
                val metadata = declared[entry.name] ?: throw IOException("Unknown snapshot entry")
                if (!restored.add(entry.name) || entry.isDirectory || entry.size != metadata.size) {
                    throw IOException("Invalid or duplicate snapshot entry")
                }
                val path = root.resolve(entry.name).normalize()
                if (!path.startsWith(root) || path == root) throw IOException("Invalid snapshot path")
                Files.createDirectories(path.parent)
                val hash = zip.getInputStream(entry).use { input ->
                    Files.newOutputStream(path, java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE)
                        .buffered().use { output ->
                            copyAndHash(input, output, metadata.size, checkpoint)
                        }
                }
                if (hash != metadata.hash) throw IOException("Snapshot entry checksum does not match")
            }
            if (restored.size != declared.size) throw IOException("Incomplete snapshot")
        }
    }

    private fun readManifest(zip: ZipFile, checkpoint: () -> Unit): Map<String, Entry> {
        val entry = zip.getEntry(MANIFEST) ?: throw IOException("Missing snapshot manifest")
        if (entry.isDirectory || entry.size !in 1..MAX_MANIFEST_BYTES.toLong()) {
            throw IOException("Invalid snapshot manifest size")
        }
        val manifest = zip.getInputStream(entry).use { stream ->
            val bytes = ByteArray(entry.size.toInt())
            java.io.DataInputStream(stream).readFully(bytes)
            if (stream.read() != -1) throw IOException("Invalid snapshot manifest length")
            bytes.toString(Charsets.UTF_8)
        }
        try {
            var remaining = maxSnapshotBytes
            val declared = linkedMapOf<String, Entry>()
            val array = Json.parseToJsonElement(manifest).jsonObject.getValue("entries").jsonArray
            if (array.size !in 1..MAX_ENTRY_COUNT) throw IOException("Invalid snapshot manifest entry count")
            for (item in array) {
                checkpoint()
                val value = item.jsonObject
                val path = value.getValue("path").jsonPrimitive.content
                validatePath(path)
                val size = value.getValue("size").jsonPrimitive.long
                val hash = value.getValue("sha256").jsonPrimitive.content
                if (path == MANIFEST || size !in 0..remaining || !hashFormat.matches(hash)) {
                    throw IOException("Invalid snapshot manifest entry")
                }
                if (declared.put(path, Entry(path, size, hash)) != null) {
                    throw IOException("Duplicate snapshot manifest entry")
                }
                remaining -= size
            }
            return declared
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid snapshot manifest", error)
        } catch (error: NoSuchElementException) {
            throw IOException("Incomplete snapshot manifest", error)
        }
    }

    private fun copyAndHash(input: InputStream, output: OutputStream, size: Long, checkpoint: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65_536)
        var remaining = size
        try {
            while (remaining > 0) {
                checkpoint()
                val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (count < 0) throw IOException("Truncated snapshot entry")
                if (count == 0) continue
                digest.update(buffer, 0, count)
                output.write(buffer, 0, count)
                remaining -= count
            }
            if (input.read() != -1) throw IOException("Snapshot entry exceeds its declared size")
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        } finally {
            buffer.fill(0)
        }
    }

    private fun validatePath(name: String) {
        if (name.isEmpty() || name.length > 1024 || '\\' in name ||
            name.any { it.isISOControl() } || name.split('/').any { it.isEmpty() || it == "." || it == ".." }
        ) {
            throw IOException("Invalid snapshot entry path")
        }
    }

    private data class Entry(val path: String, val size: Long, val hash: String)
}
