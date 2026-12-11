package de.mm20.launcher2.network.speedtest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.random.Random

data class LibreSpeedServer(
    val name: String,
    val pingUrl: HttpUrl,
    val downloadUrl: HttpUrl,
    val uploadUrl: HttpUrl,
)

data class NetworkSpeedTestResult(
    val serverName: String,
    val pingMs: Long,
    val jitterMs: Long,
    val downloadMbps: Double,
    val uploadMbps: Double,
)

enum class NetworkSpeedTestPhase {
    PING,
    DOWNLOAD,
    UPLOAD,
}

data class SpeedTestProgress(
    val phase: NetworkSpeedTestPhase,
    val fraction: Float = 0f,
    val pingMs: Long? = null,
    val jitterMs: Long? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
)

class LibreSpeedTestClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private suspend fun <T> execute(request: Request, block: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val result = block(it)
                            if (continuation.isActive) continuation.resumeWith(Result.success(result))
                        } catch (error: Throwable) {
                            if (continuation.isActive) continuation.resumeWithException(error)
                        }
                    }
                }
            })
        }

    suspend fun loadPublicServers(): List<LibreSpeedServer> {
        val request = Request.Builder()
            .url(SERVER_LIST_URL)
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        return execute(request) { response ->
            require(response.isSuccessful) { "Server list request failed (${response.code})" }
            val body = response.body
            val source = body.source()
            val buffer = Buffer()
            var total = 0L
            while (total < MAX_SERVER_LIST_BYTES) {
                val read = source.read(buffer, minOf(8_192L, MAX_SERVER_LIST_BYTES - total))
                if (read == -1L) break
                total += read
            }
            require(total < MAX_SERVER_LIST_BYTES || source.exhausted()) { "Server list is too large" }
            parsePublicServers(buffer.readUtf8())
        }
    }

    /** Probe a bounded set of public servers after the user starts an automatic test. */
    suspend fun selectAutomaticServer(): LibreSpeedServer = coroutineScope {
        val candidates = loadPublicServers().shuffled().take(AUTO_CANDIDATES)
        candidates.map { server ->
            async {
                try {
                    withTimeoutOrNull(AUTO_PING_TIMEOUT_MS) { server to ping(server) }
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }.awaitAll().filterNotNull().minByOrNull { it.second }?.first
            ?: throw IOException("No reachable LibreSpeed server")
    }

    private suspend fun ping(server: LibreSpeedServer): Long {
        val url = server.pingUrl.newBuilder()
            .addQueryParameter("cors", "true")
            .addQueryParameter("r", Random.nextLong().toString())
            .build()
        val started = System.nanoTime()
        return execute(Request.Builder().url(url).get().build()) { response ->
            require(response.isSuccessful) { "Ping request failed (${response.code})" }
            elapsedMillis(started)
        }
    }

    suspend fun run(
        server: LibreSpeedServer,
        onProgress: (SpeedTestProgress) -> Unit,
    ): NetworkSpeedTestResult {
        var progress = SpeedTestProgress(NetworkSpeedTestPhase.PING)
        onProgress(progress)
        val pings = LongArray(PING_SAMPLES)
        repeat(PING_SAMPLES) { index ->
            pings[index] = ping(server)
            progress = progress.copy(fraction = (index + 1f) / PING_SAMPLES)
            onProgress(progress)
        }
        val medianPing = pings.sorted()[pings.size / 2]
        val jitter = pings.asList().zipWithNext { first, second -> kotlin.math.abs(second - first) }
            .average()
            .toLong()

        progress = SpeedTestProgress(NetworkSpeedTestPhase.DOWNLOAD, pingMs = medianPing, jitterMs = jitter)
        onProgress(progress)
        var downloaded = 0L
        var downloadTime = 0L
        repeat(DOWNLOAD_SAMPLES) { index ->
            val url = server.downloadUrl.newBuilder()
                .addQueryParameter("ckSize", DOWNLOAD_MEGABYTES.toString())
                .addQueryParameter("cors", "true")
                .addQueryParameter("r", Random.nextLong().toString())
                .build()
            val started = System.nanoTime()
            val request = Request.Builder().url(url).get().build()
            val bytes = execute(request) { response ->
                require(response.isSuccessful) { "Download request failed (${response.code})" }
                val source = response.body.source()
                readBoundedBytes(source, MAX_DOWNLOAD_BYTES_PER_SAMPLE)
            }
            downloaded += bytes
            downloadTime += elapsedMillis(started)
            progress = progress.copy(
                fraction = (index + 1f) / DOWNLOAD_SAMPLES,
                downloadMbps = megabitsPerSecond(downloaded, downloadTime),
            )
            onProgress(progress)
        }
        require(downloaded > 0L) { "Download returned no data" }

        progress = progress.copy(phase = NetworkSpeedTestPhase.UPLOAD, fraction = 0f)
        onProgress(progress)
        val uploadPayload = withContext(Dispatchers.Default) {
            ByteArray(UPLOAD_BYTES).also(Random::nextBytes)
        }
        var uploaded = 0L
        var uploadTime = 0L
        repeat(UPLOAD_SAMPLES) { index ->
            val url = server.uploadUrl.newBuilder()
                .addQueryParameter("cors", "true")
                .addQueryParameter("r", Random.nextLong().toString())
                .build()
            val started = System.nanoTime()
            val request = Request.Builder()
                .url(url)
                .post(uploadPayload.toRequestBody(OCTET_STREAM))
                .build()
            execute(request) { response ->
                require(response.isSuccessful) { "Upload request failed (${response.code})" }
            }
            uploaded += uploadPayload.size
            uploadTime += elapsedMillis(started)
            progress = progress.copy(
                fraction = (index + 1f) / UPLOAD_SAMPLES,
                uploadMbps = megabitsPerSecond(uploaded, uploadTime),
            )
            onProgress(progress)
        }

        return NetworkSpeedTestResult(
            serverName = server.name,
            pingMs = medianPing,
            jitterMs = jitter,
            downloadMbps = megabitsPerSecond(downloaded, downloadTime),
            uploadMbps = megabitsPerSecond(uploaded, uploadTime),
        )
    }

    companion object {
        private const val AUTO_CANDIDATES = 6
        private const val AUTO_PING_TIMEOUT_MS = 3_000L
        private const val SERVER_LIST_URL = "https://librespeed.org/backend-servers/servers.php"
        private const val MAX_SERVER_LIST_BYTES = 512L * 1024L
        private const val PING_SAMPLES = 5
        private const val DOWNLOAD_SAMPLES = 3
        private const val DOWNLOAD_MEGABYTES = 2
        private const val UPLOAD_SAMPLES = 2
        private const val UPLOAD_BYTES = 1_048_576
        private const val TRANSFER_BUFFER_BYTES = 8_192L
        private const val MAX_DOWNLOAD_BYTES_PER_SAMPLE = 8L * 1024 * 1024
        private const val MAX_SERVER_NAME_LENGTH = 120
        private const val MAX_URL_LENGTH = 2_048
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private val json = de.mm20.launcher2.serialization.Json.Lenient

        internal fun parsePublicServers(payload: String): List<LibreSpeedServer> {
            val root = json.parseToJsonElement(payload)
            val items = when (root) {
                is JsonArray -> root
                is JsonObject -> root["servers"] as? JsonArray ?: return emptyList()
                else -> return emptyList()
            }
            return items.mapNotNull { element ->
                runCatching {
                    val dto = json.decodeFromJsonElement<ServerDto>(element)
                    val base = dto.server?.let { secureUrl(it) ?: return@runCatching null }
                        ?.takeIf { it.query == null && it.fragment == null }
                        ?.let { it.newBuilder().encodedPath(it.encodedPath.trimEnd('/') + "/").build() }
                    if (dto.server != null && base == null) return@runCatching null
                    val ping = serverEndpoint(base, dto.pingUrl)
                    val download = serverEndpoint(base, dto.downloadUrl)
                    val upload = serverEndpoint(base, dto.uploadUrl)
                    if (ping != null && listOfNotNull(download, upload).any {
                        it.host != ping.host || it.port != ping.port
                    }) return@runCatching null
                    if (ping == null || download == null || upload == null) return@runCatching null
                    val name = dto.name?.trim()?.takeIf(String::isNotBlank)?.take(MAX_SERVER_NAME_LENGTH)
                        ?: dto.sponsor?.trim()?.takeIf(String::isNotBlank)?.take(MAX_SERVER_NAME_LENGTH)
                        ?: base?.host
                        ?: return@runCatching null
                    LibreSpeedServer(name, ping, download, upload)
                }.getOrNull()
            }.distinctBy { it.pingUrl.host }.take(MAX_PUBLIC_SERVERS)
        }

        private fun serverEndpoint(base: HttpUrl?, raw: String?): HttpUrl? {
            if (raw.isNullOrBlank() || raw.length > MAX_URL_LENGTH) return null
            val url = secureUrl(raw) ?: base?.resolve(raw)?.let { secureUrl(it.toString()) } ?: return null
            if (url.fragment != null || (base != null && (url.host != base.host || url.port != base.port))) return null
            return url
        }

        fun customServer(rawUrl: String): LibreSpeedServer? {
            val base = secureUrl(rawUrl.trim()) ?: return null
            if (base.query != null || base.fragment != null) return null
            fun endpoint(name: String): HttpUrl = base.newBuilder()
                    .encodedPath(base.encodedPath.trimEnd('/') + "/")
                    .addPathSegment(name)
                    .build()
            return LibreSpeedServer(
                name = base.host,
                pingUrl = endpoint("empty.php"),
                downloadUrl = endpoint("garbage.php"),
                uploadUrl = endpoint("empty.php"),
            )
        }

        internal fun megabitsPerSecond(bytes: Long, elapsedMillis: Long): Double {
            if (bytes <= 0L || elapsedMillis <= 0L) return 0.0
            return bytes * 8.0 / elapsedMillis / 1_000.0
        }

        internal fun readBoundedBytes(source: BufferedSource, maxBytes: Long): Long {
            require(maxBytes >= 0L)
            val buffer = Buffer()
            var count = 0L
            while (true) {
                val read = source.read(buffer, minOf(TRANSFER_BUFFER_BYTES, maxBytes - count + 1))
                if (read == -1L) return count
                count += read
                require(count <= maxBytes) { "Download response exceeded the size limit" }
                buffer.clear()
            }
        }

        private fun secureUrl(raw: String?): HttpUrl? {
            if (raw.isNullOrBlank() || raw.length > MAX_URL_LENGTH) return null
            val url = raw.toHttpUrlOrNull() ?: return null
            return url.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
        }

        private fun elapsedMillis(startedNanos: Long): Long =
            ((System.nanoTime() - startedNanos) / 1_000_000L).coerceAtLeast(1L)
    }
}

@Serializable
private data class ServerDto(
    val name: String? = null,
    val sponsor: String? = null,
    val server: String? = null,
    @SerialName("pingURL") val pingUrl: String? = null,
    @SerialName("dlURL") val downloadUrl: String? = null,
    @SerialName("ulURL") val uploadUrl: String? = null,
)

private const val MAX_PUBLIC_SERVERS = 100
