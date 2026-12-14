package de.mm20.launcher2.comms.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Private copies of audio that may need recovery after an interrupted tag edit. */
object MusicTagRecovery {
    internal val lock = Any()
    private const val SUFFIX = ".telos-recovery"

    private fun directory(context: Context): File = File(context.noBackupFilesDir, "music-tag-recovery")

    internal fun create(context: Context, uri: Uri): File? = runCatching {
        val dir = directory(context)
        check(dir.isDirectory || dir.mkdirs())
        val rawName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty().map { if (it.isLetterOrDigit() || it in " ._-") it else '_' }
            .joinToString("").trim(' ', '.').ifEmpty { "audio" }
        val extension = rawName.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 12 }
        val displayName = if (extension == null) rawName.take(40)
            else rawName.dropLast(extension.length + 1).take(35) + "." + extension
        val backup = File(dir, "${UUID.randomUUID()}_$displayName$SUFFIX")
        val partial = File(dir, "${UUID.randomUUID()}.partial")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                FileOutputStream(partial).use { out -> source.copyTo(out); out.fd.sync() }
            }
            check(partial.renameTo(backup))
            backup
        } finally {
            partial.delete()
        }
    }.getOrNull()

    internal fun matches(context: Context, uri: Uri, backup: File): Boolean = runCatching {
        fun digest(input: java.io.InputStream): ByteArray = input.use { stream ->
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
            hash.digest()
        }
        val current = context.contentResolver.openInputStream(uri) ?: return false
        digest(current).contentEquals(digest(backup.inputStream()))
    }.getOrDefault(false)

    /** Names only; the copies stay private until the user chooses an export destination. */
    fun list(context: Context): List<String> = synchronized(lock) {
        val files = directory(context).listFiles().orEmpty()
        // A partial copy was never used to edit the original and is safe to discard after interruption.
        files.filter { it.name.endsWith(".partial") }.forEach { it.delete() }
        files.asSequence()
            .filter { it.isFile && it.name.endsWith(SUFFIX) }
            .sortedBy { it.lastModified() }
            .map { it.name }
            .toList()
    }

    fun suggestedName(backup: String): String = backup.substringAfter('_', "audio").removeSuffix(SUFFIX)

    /** Delete the private copy only after the selected destination is fully written. */
    fun export(context: Context, name: String, destination: Uri): Boolean = synchronized(lock) {
        runCatching {
            require(name == File(name).name && name.endsWith(SUFFIX))
            val backup = File(directory(context), name)
            require(backup.isFile)
            val out = context.contentResolver.openOutputStream(destination, "wt") ?: return false
            out.use { target -> backup.inputStream().use { it.copyTo(target) } }
            if (!matches(context, destination, backup)) return false
            backup.delete()
        }.getOrDefault(false)
    }
}
