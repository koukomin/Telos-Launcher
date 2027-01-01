package de.mm20.launcher2.store.installer

import java.io.File
import kotlinx.coroutines.flow.StateFlow

sealed interface DownloadResult {
    data class Success(val file: File) : DownloadResult
    data class Failed(val reason: String, val cause: Throwable? = null) : DownloadResult
}

enum class StoreDownloadStatus { Downloading, Paused, WaitingForNetwork, Complete, Failed }
data class StoreDownloadProgress(
    val bytes: Long = 0,
    val total: Long? = null,
    val bytesPerSecond: Long = 0,
    val status: StoreDownloadStatus = StoreDownloadStatus.Downloading,
)

/** Verified repository APKs must remain at their authenticated exact URL. */
enum class StoreDownloadRedirectPolicy { HTTPS_ONLY, NO_REDIRECTS }

/** Persistent partial APKs, with one controllable transfer per Store item. */
interface Downloader {
    val progress: StateFlow<Map<String, StoreDownloadProgress>>
    fun pause(key: String)
    fun resume(key: String)
    suspend fun download(
        url: String,
        suggestedFileName: String,
        key: String = suggestedFileName,
        redirectPolicy: StoreDownloadRedirectPolicy = StoreDownloadRedirectPolicy.HTTPS_ONLY,
    ): DownloadResult
}

/** Append only a validated partial response that starts at the byte requested. */
object StoreDownloadRange {
    private data class Range(val start: Long, val end: Long, val total: Long)
    private val pattern = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)")

    private fun parse(contentRange: String?): Range? {
        val match = pattern.matchEntire(contentRange.orEmpty()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].toLongOrNull() ?: return null
        return Range(start, end, total).takeIf { end >= start && end < total }
    }

    fun appendOffset(code: Int, contentRange: String?, offset: Long): Long? {
        if (code == 200) return 0
        if (code != 206) return null
        return parse(contentRange)?.start?.takeIf { it == offset }
    }

    fun expectedBytes(contentRange: String?): Long? = parse(contentRange)?.let { it.end - it.start + 1 }

    /** A server may omit validators on a partial response, but must not contradict one it sends. */
    fun validatorMatches(previous: String, etag: String?, lastModified: String?): Boolean {
        val observed = if (previous.startsWith('"')) etag else lastModified
        return observed.isNullOrBlank() || observed == previous
    }
}
