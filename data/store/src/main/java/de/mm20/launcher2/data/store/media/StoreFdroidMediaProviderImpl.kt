package de.mm20.launcher2.data.store.media

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import de.mm20.launcher2.data.store.fetcher.getText
import de.mm20.launcher2.store.media.StoreFdroidMedia
import de.mm20.launcher2.store.media.StoreFdroidMediaProvider
import de.mm20.launcher2.store.model.AppSource
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.IOException
import java.util.Locale

/** Separate unauthenticated, no-redirect client; never reuse an APK or authenticated API request. */
internal fun fdroidMediaHttpClient() = HttpClient {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = 8_000
        socketTimeoutMillis = 10_000
        requestTimeoutMillis = 25_000
    }
}

internal fun isMediaOnline(context: Context): Boolean = try {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val caps = manager?.activeNetwork?.let { manager?.getNetworkCapabilities(it) }
    caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
} catch (_: RuntimeException) { false }

internal const val INDEX_LIMIT = 24 * 1024 * 1024
internal const val IMAGE_LIMIT = 4 * 1024 * 1024
private const val IMAGE_CACHE_LIMIT = 12 * 1024 * 1024
private const val PAGE_LIMIT = 512 * 1024
private const val MEDIA_TTL = 6 * 60 * 60_000L
private const val FAILURE_TTL = 2 * 60_000L

internal class BoundedMediaInput(input: InputStream, private val maxBytes: Int) : FilterInputStream(input) {
    private var readBytes = 0L
    private fun account(count: Int): Int {
        if (count > 0) readBytes += count
        if (readBytes > maxBytes) throw IOException("F-Droid display metadata exceeds limit")
        return count
    }
    override fun read(): Int {
        val value = super.read()
        if (value >= 0) account(1)
        return value
    }
    override fun skip(count: Long): Long {
        if (count <= 0) return 0
        val available = (maxBytes - readBytes + 1).coerceAtLeast(1)
        val skipped = super.skip(minOf(count, available))
        account(skipped.toInt())
        return skipped
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        account(super.read(buffer, offset, minOf(length, (maxBytes - readBytes + 1).coerceAtLeast(1L).toInt())))
}

class StoreFdroidMediaProviderImpl internal constructor(
    private val http: HttpClient,
    private val online: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) : StoreFdroidMediaProvider {
    constructor(context: Context) : this(fdroidMediaHttpClient(), { isMediaOnline(context.applicationContext) })

    private data class MetadataEntry(val expires: Long, val value: StoreFdroidMedia)
    private data class ImageEntry(val expires: Long, val value: ByteArray?)
    private val metadata = LinkedHashMap<String, MetadataEntry>(16, 0.75f, true)
    private val images = LinkedHashMap<String, ImageEntry>(16, 0.75f, true)
    private val metadataLock = Mutex()
    private val imageLock = Mutex()
    private val imageNetwork = Semaphore(2)
    private var totalImageBytes = 0L

    override suspend fun media(source: AppSource.FDroid, languageTag: String): StoreFdroidMedia {
        val scope = FDroidMediaScope.from(source) ?: return StoreFdroidMedia()
        val key = "${scope.cacheKey}:$languageTag"
        return metadataLock.withLock {
            val cached = metadata[key]
            if (cached != null && cached.expires > now()) return@withLock cached.value
            if (!online()) return@withLock cached?.value ?: StoreFdroidMedia()
            val fresh = try {
                if (scope.official) {
                    val primary = scope.officialPackagePage(languageTag)
                    val english = scope.officialPackagePage("en")
                    fun nonempty(media: StoreFdroidMedia) = media.screenshots.isNotEmpty() || media.videoUrl != null
                    val localized = officialPage(primary, scope)
                    if (primary != english && !nonempty(localized)) officialPage(english, scope) else localized
                } else indexPage(scope, source.packageName, languageTag)
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { null }
            val result = fresh ?: cached?.value ?: StoreFdroidMedia()
            metadata[key] = MetadataEntry(now() + if (fresh == null) FAILURE_TTL else MEDIA_TTL, result)
            while (metadata.size > 128) metadata.remove(metadata.keys.first())
            result
        }
    }

    private suspend fun officialPage(url: String, scope: FDroidMediaScope): StoreFdroidMedia {
        val answer = http.getText(url, accept = "text/html", maxBytes = PAGE_LIMIT)
        if (answer.code == 404) return StoreFdroidMedia()
        if (!answer.ok) throw IOException("F-Droid package metadata unavailable")
        return parseOfficialFdroidMedia(answer.body, scope)
    }

    private suspend fun indexPage(scope: FDroidMediaScope, packageName: String, languageTag: String): StoreFdroidMedia =
        withContext(Dispatchers.IO) {
            http.prepareGet(scope.indexUrl) {
                header("Accept", "application/json")
                header("User-Agent", "Telos Store")
            }.execute { response ->
                if (response.status.value !in 200..299) throw IOException("F-Droid metadata unavailable")
                if ((response.headers["Content-Length"]?.toLongOrNull() ?: 0) > INDEX_LIMIT)
                    throw IOException("F-Droid metadata exceeds limit")
                val channel = response.bodyAsChannel()
                try {
                    BoundedMediaInput(channel.toInputStream(), INDEX_LIMIT).use { input ->
                        parseFdroidIndexMedia(input, scope, packageName, languageTag)
                    }
                } finally { channel.cancel(null) }
            }
        }

    override fun fallbackScreenshots(source: AppSource.FDroid, candidates: List<String>): List<String> {
        val scope = FDroidMediaScope.from(source) ?: return emptyList()
        return candidates.asSequence().mapNotNull(scope::screenshotUrl).distinct().take(MAX_SCREENSHOTS).toList()
    }

    override suspend fun screenshot(source: AppSource.FDroid, url: String): ByteArray? {
        val scope = FDroidMediaScope.from(source) ?: return null
        val safe = scope.screenshotUrl(url) ?: return null
        fun copy(entry: ImageEntry?): ByteArray? = entry?.value?.copyOf()
        val cached = imageLock.withLock { images[safe] }
        if (cached != null && (cached.expires > now() || !online())) return copy(cached)
        if (!online()) return null
        return imageNetwork.withPermit {
            val existing = imageLock.withLock { images[safe] }
            if (existing != null && existing.expires > now()) return@withPermit copy(existing)
            if (!online()) return@withPermit copy(existing)
            val bytes = try { loadImage(safe) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
            val value = bytes ?: existing?.value
            imageLock.withLock {
                totalImageBytes -= images.remove(safe)?.value?.size ?: 0
                images[safe] = ImageEntry(now() + if (bytes == null) FAILURE_TTL else MEDIA_TTL, value)
                totalImageBytes += value?.size ?: 0
                while (images.size > 64 || totalImageBytes > IMAGE_CACHE_LIMIT) {
                    totalImageBytes -= images.remove(images.keys.first())?.value?.size ?: 0
                }
            }
            value?.copyOf()
        }
    }

    private suspend fun loadImage(url: String): ByteArray? =
        http.prepareGet(url) {
            header("Accept", "image/png,image/jpeg")
            header("User-Agent", "Telos Store")
        }.execute { response ->
            if (response.status.value !in 200..299) return@execute null
            val contentType = response.headers["Content-Type"]?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
            if (contentType !in setOf("image/png", "image/jpeg")) return@execute null
            if ((response.headers["Content-Length"]?.toLongOrNull() ?: 0) > IMAGE_LIMIT) return@execute null
            val channel = response.bodyAsChannel()
            try {
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    if (output.size() + read > IMAGE_LIMIT) return@execute null
                    output.write(buffer, 0, read)
                }
                val bytes = output.toByteArray()
                val png = bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(
                    byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
                val jpeg = bytes.size >= 3 && bytes[0].toInt() == -1 && bytes[1].toInt() == -40 && bytes[2].toInt() == -1
                bytes.takeIf { (contentType == "image/png" && png) || (contentType == "image/jpeg" && jpeg) }
            } finally { channel.cancel(null) }
        }
}
