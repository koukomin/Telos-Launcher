package de.mm20.launcher2.comms.radio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Finds out what a station URL really is. Many stations are published as .pls or .m3u playlists,
 * which the player cannot play directly: the playlist has to be read and the real stream used.
 */
object StreamResolver {
    data class Result(
        val urls: List<String>,
        val mimeType: String,
        val playlistName: String = "",
    )

    private val playlistMimeTypes = setOf(
        "audio/x-scpls",
        "application/pls+xml",
        "audio/x-mpegurl",
        "audio/mpegurl",
    )

    sealed class ProbeOutcome {
        data class Alive(val resolvedUrl: String, val mimeType: String = "") : ProbeOutcome()
        data class Dead(val reason: String) : ProbeOutcome()
        data class Unknown(val reason: String) : ProbeOutcome()
    }

    suspend fun resolve(url: String): Result = withContext(Dispatchers.IO) {
        val fallback = Result(listOf(url), "")
        runCatching {
            val path = URL(url).path.lowercase()
            if (path.endsWith(".m3u8")) return@runCatching Result(listOf(url), "application/vnd.apple.mpegurl")
            val connection = open(url)
            try {
                val finalUrl = connection.url?.toString()?.takeIf { it.isNotBlank() } ?: url
                val finalPath = runCatching { URL(finalUrl).path.lowercase() }.getOrDefault(path)
                val mime = connection.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
                val isPlaylist = mime in playlistMimeTypes ||
                    path.endsWith(".pls") || path.endsWith(".m3u") ||
                    finalPath.endsWith(".pls") || finalPath.endsWith(".m3u")
                if (!isPlaylist) {
                    val urls = listOf(finalUrl, url).distinct()
                    return@runCatching Result(urls, mime)
                }
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(MAX_PLAYLIST_CHARS)
                    val read = reader.read(buffer)
                    if (read > 0) String(buffer, 0, read) else ""
                }
                val entries = RadioPlaylists.parse(text)
                val urls = entries.flatMap { it.urls }.distinct()
                if (urls.isEmpty()) fallback
                else Result(urls, mime, entries.firstOrNull()?.name.orEmpty())
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(fallback)
    }

    /**
     * Lightweight reachability probe for Radio and TV streams.
     * Follows up to [MAX_REDIRECTS] hops (including cross-protocol redirects), treats HTTP 4xx/5xx,
     * HTML error/parking pages, and connection/DNS/timeout errors as [ProbeOutcome.Dead], and
     * preserves Shoutcast v1 streams whose raw "ICY 200 OK" header fails HttpURLConnection parsing.
     */
    suspend fun probe(
        url: String,
        userAgent: String = "Telos Radio",
        referrer: String = "",
        depth: Int = 0,
    ): ProbeOutcome = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext ProbeOutcome.Dead("Unsupported scheme")
        }
        var connection: HttpURLConnection? = null
        try {
            connection = open(trimmed, userAgent = userAgent, referrer = referrer, timeoutMs = PROBE_TIMEOUT_MS)
            val code = connection.responseCode
            val finalUrl = connection.url?.toString()?.takeIf { it.isNotBlank() } ?: trimmed
            if (code !in 200..299) {
                return@withContext ProbeOutcome.Dead("HTTP $code")
            }
            val mime = connection.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            if (mime == "text/html" || mime == "application/xhtml+xml") {
                return@withContext ProbeOutcome.Dead("HTML page")
            }
            val path = runCatching { URL(finalUrl).path.lowercase() }.getOrDefault("")
            val isPlaylist = mime in playlistMimeTypes || path.endsWith(".pls") || path.endsWith(".m3u")
            if (isPlaylist && depth == 0) {
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(MAX_PLAYLIST_CHARS)
                    val read = reader.read(buffer)
                    if (read > 0) String(buffer, 0, read) else ""
                }
                val entryUrl = RadioPlaylists.parse(text).flatMap { it.urls }.firstOrNull()
                    ?: return@withContext ProbeOutcome.Dead("Empty playlist")
                connection.disconnect()
                connection = null
                return@withContext probe(entryUrl, userAgent = userAgent, referrer = referrer, depth = 1)
            }
            ProbeOutcome.Alive(finalUrl, mime)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: java.net.ProtocolException) {
            // Shoutcast v1 responds with "ICY 200 OK" which HttpURLConnection rejects as a protocol error
            if (e.message?.contains("ICY", ignoreCase = true) == true ||
                e.message?.contains("Unexpected status line", ignoreCase = true) == true
            ) {
                ProbeOutcome.Alive(trimmed, "audio/mpeg")
            } else {
                ProbeOutcome.Dead(e.message ?: "Protocol error")
            }
        } catch (e: java.net.UnknownHostException) {
            ProbeOutcome.Dead("DNS failed")
        } catch (e: java.net.ConnectException) {
            ProbeOutcome.Dead("Connection refused")
        } catch (e: java.net.SocketTimeoutException) {
            ProbeOutcome.Dead("Timeout")
        } catch (e: javax.net.ssl.SSLException) {
            ProbeOutcome.Dead("TLS error")
        } catch (e: java.io.FileNotFoundException) {
            ProbeOutcome.Dead("HTTP 404")
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("ICY", ignoreCase = true)) {
                ProbeOutcome.Alive(trimmed, "audio/mpeg")
            } else {
                ProbeOutcome.Unknown(msg.ifBlank { e.javaClass.simpleName })
            }
        } finally {
            connection?.disconnect()
        }
    }

    internal fun open(
        startUrl: String,
        userAgent: String = "Telos Radio",
        referrer: String = "",
        timeoutMs: Int = 8000,
    ): HttpURLConnection {
        var current = startUrl
        for (attempt in 0 until MAX_REDIRECTS) {
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Icy-MetaData", "0")
            connection.setRequestProperty("Connection", "close")
            if (referrer.isNotBlank()) connection.setRequestProperty("Referer", referrer)
            // a stream that answers with something HttpURLConnection does not parse ("ICY 200 OK") throws here
            val code = try { connection.responseCode } catch (e: Exception) { connection.disconnect(); throw e }
            if (code in 300..399) {
                val location = connection.getHeaderField("Location") ?: return connection
                current = URL(URL(current), location).toString()
                connection.disconnect()
                continue
            }
            return connection
        }
        throw IOException("Too many redirects")
    }

    private const val MAX_REDIRECTS = 6
    private const val MAX_PLAYLIST_CHARS = 65536
    private const val PROBE_TIMEOUT_MS = 6000
}
