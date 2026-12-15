package de.mm20.launcher2.applock

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import java.io.InputStream

/** Private, non-backed-up records. Missing or unreadable records never establish ownership. */
internal class IntruderPhotoOwnership(private val directory: File) {
    data class Capture(val root: String, val folder: String, val uri: String, val capturedAt: Long, val size: Long, val sha256: String)

    @Synchronized
    fun folder(root: String): String? = read("folder", root)?.let {
        if (it.getProperty("root") == root) it.getProperty("folder")?.takeIf(String::isNotBlank) else null
    }

    @Synchronized
    fun recordFolder(root: String, folder: String, name: String) = write("folder", root, mapOf("root" to root, "folder" to folder, "name" to name))

    @Synchronized
    fun folderName(root: String): String? = read("folder", root)?.let {
        if (it.getProperty("root") == root) it.getProperty("name")?.takeIf(String::isNotBlank) else null
    }

    @Synchronized
    fun capture(uri: String): Capture? = read("photo", uri)?.let {
        val root = it.getProperty("root") ?: return null
        val folder = it.getProperty("folder") ?: return null
        val storedUri = it.getProperty("uri") ?: return null
        val time = it.getProperty("capturedAt")?.toLongOrNull() ?: return null
        val size = it.getProperty("size")?.toLongOrNull() ?: return null
        val sha256 = it.getProperty("sha256") ?: return null
        if (storedUri != uri || time <= 0L || size <= 0L || !sha256.matches(Regex("[0-9a-f]{64}"))) null
        else Capture(root, folder, storedUri, time, size, sha256)
    }

    @Synchronized
    fun recordCapture(capture: Capture) = write("photo", capture.uri, mapOf(
        "root" to capture.root, "folder" to capture.folder, "uri" to capture.uri,
        "capturedAt" to capture.capturedAt.toString(), "size" to capture.size.toString(), "sha256" to capture.sha256,
    ))

    @Synchronized
    fun marker(folder: String): String? = read("marker", folder)?.let {
        if (it.getProperty("folder") == folder) it.getProperty("uri")?.takeIf(String::isNotBlank) else null
    }

    @Synchronized
    fun recordMarker(folder: String, uri: String) = write("marker", folder, mapOf("folder" to folder, "uri" to uri))

    @Synchronized
    fun removeCapture(uri: String) { recordFile("photo", uri).delete() }

    @Synchronized
    fun removeMarker(folder: String) { recordFile("marker", folder).delete() }

    private fun recordFile(kind: String, key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory, "$kind-$hash")
    }

    private fun read(kind: String, key: String): Properties? = try {
        val file = recordFile(kind, key)
        if (!file.isFile || file.length() > MAX_RECORD_BYTES) null
        else Properties().apply { FileInputStream(file).use { load(it) } }
    } catch (_: Exception) { null }

    private fun write(kind: String, key: String, values: Map<String, String>) {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw java.io.IOException("Cannot create photo ownership directory")
        }
        val temporary = File.createTempFile("record-", ".tmp", directory)
        try {
            val properties = Properties().apply { putAll(values) }
            FileOutputStream(temporary).use { stream ->
                properties.store(stream, null)
                stream.fd.sync()
            }
            if (temporary.length() > MAX_RECORD_BYTES) throw java.io.IOException("Photo ownership record is too large")
            Files.move(temporary.toPath(), recordFile(kind, key).toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }

    private companion object { const val MAX_RECORD_BYTES = 64 * 1024L }
}

internal fun intruderPhotoDigest(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

/** An unrecorded, moved or modified file is not an automatically managed capture. */
internal fun verifiedIntruderPhoto(
    ownership: IntruderPhotoOwnership, root: String, folder: String, uri: String,
    contentMatches: (IntruderPhotoOwnership.Capture) -> Boolean,
): IntruderPhotoOwnership.Capture? {
    val record = ownership.capture(uri) ?: return null
    return if (record.root == root && record.folder == folder && contentMatches(record)) record else null
}

/** A replaced or unreadable document is not eligible for automatic or bulk deletion. */
internal fun matchesIntruderPhoto(stream: InputStream?, capture: IntruderPhotoOwnership.Capture): Boolean {
    if (stream == null) return false
    return try {
        stream.use {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                if (count == 0) return false
                total += count
                if (total > capture.size) return false
                digest.update(buffer, 0, count)
            }
            total == capture.size && digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) } == capture.sha256
        }
    } catch (_: Exception) { false }
}
