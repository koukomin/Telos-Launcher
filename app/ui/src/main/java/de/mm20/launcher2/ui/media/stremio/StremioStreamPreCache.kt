package de.mm20.launcher2.ui.media.stremio

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

sealed interface PreCacheStatus {
    data object Idle : PreCacheStatus
    data class Downloading(
        val percent: Int,
        val downloadedBytes: Long,
        val targetBytes: Long,
    ) : PreCacheStatus

    data class Ready(
        val percent: Int,
        val file: File,
    ) : PreCacheStatus

    data class Failed(val reason: String) : PreCacheStatus
}

/**
 * Allows pre-caching an HTTP/Debrid Stremio stream into local cache before tapping Play,
 * reporting live 0..100% progress per stream key.
 */
object StremioStreamPreCache {

    private const val DEFAULT_PRECACHE_BYTES = 48L * 1024L * 1024L // 48 MB fast-start buffer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val _progress = MutableStateFlow<Map<String, PreCacheStatus>>(emptyMap())
    val progress: StateFlow<Map<String, PreCacheStatus>> = _progress.asStateFlow()

    fun start(
        context: Context,
        streamKey: String,
        url: String,
        targetBytes: Long = DEFAULT_PRECACHE_BYTES,
    ) {
        if (jobs[streamKey]?.isActive == true) return
        val dir = File(context.applicationContext.cacheDir, "stremio-precache").apply { mkdirs() }
        val hash = sha256(streamKey).take(24)
        val outFile = File(dir, "$hash.cache")

        _progress.update { it + (streamKey to PreCacheStatus.Downloading(0, 0L, targetBytes)) }

        val job = scope.launch {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                    setRequestProperty("Range", "bytes=0-${targetBytes - 1}")
                }
                conn.connect()
                val code = conn.responseCode
                if (code !in 200..299) {
                    _progress.update { it + (streamKey to PreCacheStatus.Failed("HTTP $code")) }
                    return@launch
                }
                val contentLen = conn.contentLengthLong.takeIf { it > 0L } ?: targetBytes
                val effectiveTarget = minOf(contentLen, targetBytes)
                var downloaded = 0L
                val buf = ByteArray(64 * 1024)
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (isActive && downloaded < effectiveTarget) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val pct = ((downloaded * 100L) / effectiveTarget).toInt().coerceIn(0, 100)
                            _progress.update {
                                it + (streamKey to PreCacheStatus.Downloading(pct, downloaded, effectiveTarget))
                            }
                        }
                    }
                }
                if (isActive) {
                    _progress.update { it + (streamKey to PreCacheStatus.Ready(100, outFile)) }
                }
            } catch (e: Exception) {
                if (isActive) {
                    _progress.update { it + (streamKey to PreCacheStatus.Failed(e.message ?: "Error")) }
                }
            } finally {
                conn?.disconnect()
                jobs.remove(streamKey)
            }
        }
        jobs[streamKey] = job
    }

    fun cancel(streamKey: String) {
        jobs.remove(streamKey)?.cancel()
        _progress.update { it - streamKey }
    }

    fun clearAll(context: Context) {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _progress.value = emptyMap()
        runCatching {
            File(context.applicationContext.cacheDir, "stremio-precache").deleteRecursively()
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
