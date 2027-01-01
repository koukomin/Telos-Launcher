package de.mm20.launcher2.downloads.logic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Cookie file mutations are versioned at the user action, not at the end of asynchronous
 * document reads. A later clear or browser import must win over an earlier picked file.
 * Writes stage privately beside the destination and atomically replace it only on success.
 */
internal class CookieFileStore(private val file: File) {
    private val lock = Any()
    private var revision = 0L

    val hasCookies: Boolean get() = file.isFile && file.length() > 0

    fun beginMutation(): Long = synchronized(lock) { ++revision }

    fun cancelMutation(request: Long): Boolean = synchronized(lock) {
        if (revision != request) false else {
            revision++
            true
        }
    }

    /** Null denotes a superseded request, rather than an invalid cookie document. */
    fun importText(text: String, request: Long): Int? {
        val n = if (text.length <= CookieFiles.MAX_BYTES) CookieFiles.countCookies(text) else 0
        return synchronized(lock) {
            if (request != revision) null
            else if (n > 0 && saveLocked(text)) n else 0
        }
    }

    fun addHeader(url: String, header: String, request: Long): Int? {
        val fresh = if (header.length <= CookieFiles.MAX_BYTES) CookieFiles.fromHeader(url, header) else CookieFiles.HEADER
        val n = CookieFiles.countCookies(fresh)
        return synchronized(lock) {
            if (request != revision) return@synchronized null
            if (n == 0) return@synchronized 0
            // A corrupted or oversized existing file must not be truncated or overwritten
            // just to add browser cookies; the user can explicitly clear it.
            val old = readSavedLocked() ?: return@synchronized 0
            val newRows = fresh.lineSequence().drop(1).filter { it.isNotBlank() }.toList()
            val domain = newRows.first().substringBefore('\t')
            val keep = old.lineSequence().filter { it.isNotBlank() && !it.startsWith("# Netscape") }
                .filterNot { line ->
                    // Keep deliberately imported domain-scoped cookies and other hosts.
                    // Replace only host-specific rows for this exact selected page host.
                    val fields = line.removePrefix("#HttpOnly_").split('\t', limit = 3)
                    fields.size == 3 && fields[0].equals(domain, ignoreCase = true) &&
                        fields[1].equals("FALSE", ignoreCase = true)
                }.toList()
            val result = (listOf(CookieFiles.HEADER) + keep + newRows).joinToString("\n", postfix = "\n")
            if (saveLocked(result)) n else 0
        }
    }

    /** Deletion supersedes every import begun earlier, even if its provider is still reading. */
    fun clear(): Boolean = synchronized(lock) {
        revision++
        !file.exists() || file.delete()
    }

    /**
     * yt-dlp reads AND writes its --cookies file. It receives a bounded, per-run private
     * copy, never the authoritative file that a later user action can clear or replace.
     */
    fun snapshot(directory: File): File? = synchronized(lock) {
        if (!hasCookies) return@synchronized null
        if (file.length() > CookieFiles.MAX_BYTES) throw java.io.IOException("Cookie file exceeds the size limit")
        val bytes = file.inputStream().use { CookieFiles.readBoundedBytes(it, CookieFiles.MAX_BYTES + 1) }
        var copy: File? = null
        try {
            if (bytes.size > CookieFiles.MAX_BYTES) throw java.io.IOException("Cookie file exceeds the size limit")
            if (!directory.isDirectory && !directory.mkdirs()) throw java.io.IOException("Cannot create cookie session folder")
            val target = File.createTempFile(SNAPSHOT_PREFIX, ".txt", directory)
            copy = target
            target.outputStream().use { it.write(bytes) }
            target
        } catch (error: Exception) {
            copy?.delete()
            throw error
        } finally { bytes.fill(0) }
    }

    /**
     * The backend block must not return until the process has exited. Capture the jar
     * inside the IO dispatcher: if cancellation discards withContext's return value,
     * finally still owns the file and removes it.
     */
    suspend fun <T> withSnapshot(
        directory: () -> File, useCookies: Boolean, block: suspend (File?) -> T,
    ): T {
        var owned: File? = null
        try {
            if (useCookies) withContext(Dispatchers.IO) { owned = snapshot(directory()) }
            return block(owned)
        } finally {
            owned?.let { jar -> withContext(NonCancellable + Dispatchers.IO) { jar.delete() } }
        }
    }

    private fun readSavedLocked(): String? {
        if (!file.exists()) return ""
        if (!file.isFile || file.length() > CookieFiles.MAX_BYTES) return null
        val bytes = file.inputStream().use { CookieFiles.readBoundedBytes(it, CookieFiles.MAX_BYTES + 1) }
        return try {
            if (bytes.size > CookieFiles.MAX_BYTES) null else
                runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
        } finally { bytes.fill(0) }
    }

    private fun saveLocked(text: String): Boolean {
        val bytes = text.toByteArray(Charsets.UTF_8)
        var pending: File? = null
        try {
            if (bytes.size > CookieFiles.MAX_BYTES) return false
            val parent = requireNotNull(file.parentFile)
            if (!parent.isDirectory && !parent.mkdirs()) return false
            val stage = File.createTempFile(".cookies-", ".tmp", parent)
            pending = stage
            stage.outputStream().use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            // Same-directory atomic replacement. If unavailable, fail rather than risk
            // removing the user's current credentials or exposing a partial cookie file.
            Files.move(stage.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return true
        } finally {
            bytes.fill(0)
            pending?.delete()
        }
    }

    companion object {
        const val SNAPSHOT_PREFIX = ".cookies-session-"
    }
}
