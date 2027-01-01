package de.mm20.launcher2.data.store.installer

import android.content.Context
import de.mm20.launcher2.store.installer.*
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.HttpResponse
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Stream APKs with validated HTTP Range resumption; partial files survive cancellation/restart. */
class KtorDownloader internal constructor(
    private val directory: File,
    private val httpClient: HttpClient,
    private val failureMessage: () -> String = { "The APK could not be downloaded" },
) : Downloader {
    constructor(context: Context, httpClient: HttpClient = HttpClient()) : this(
        File(context.filesDir, "store_downloads").also {
            StoreApkCleanup.sweep(context)
        }, httpClient,
        { context.getString(de.mm20.launcher2.i18n.R.string.telos_store_download_failed) },
    )
    // Disable implicit redirect handling (including an injected test client). Every
    // request hop is checked before it is sent, not just the final response.
    // Use only the shared engine, not its client's metadata-auth/default-header plugins.
    // The APK requests below send Range/If-Range and no credentials, even across a CDN hop.
    private val checkedClient = HttpClient(httpClient.engine) {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 20_000
            socketTimeoutMillis = 60_000
        }
    }
    private val states = MutableStateFlow<Map<String, StoreDownloadProgress>>(emptyMap())
    override val progress: StateFlow<Map<String, StoreDownloadProgress>> = states
    private val paused = ConcurrentHashMap.newKeySet<String>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val legacyLocks = ConcurrentHashMap<String, Mutex>()
    private val activePartials = ConcurrentHashMap.newKeySet<String>()
    override fun pause(key: String) {
        paused.add(key)
        states.update { all -> all[key]?.let { all + (key to it.copy(status = StoreDownloadStatus.Paused, bytesPerSecond = 0)) } ?: all }
    }
    override fun resume(key: String) { paused.remove(key) }
    private fun publish(key: String, value: StoreDownloadProgress) { states.update { it + (key to value) } }

    override suspend fun download(
        url: String,
        suggestedFileName: String,
        key: String,
        redirectPolicy: StoreDownloadRedirectPolicy,
    ): DownloadResult =
        locks.getOrPut(key) { Mutex() }.withLock {
            withContext(Dispatchers.IO) {
                val dir = directory.apply { mkdirs() }
                val hash = fileKey(url)
                val itemHash = fileKey(key)
                val partial = File(dir, "$hash-$itemHash.part")
                val metadata = File(dir, "$hash-$itemHash.json")
                try {
                    preparePartial(dir, hash, partial, metadata)
                    val filename = File(suggestedFileName).name.ifBlank { "download.apk" }
                    val safeName = if (filename.endsWith(".apk", ignoreCase = true)) filename.dropLast(4).take(26) + ".apk" else filename.take(30)
                    val destination = File(dir, "$hash-${UUID.randomUUID()}-$safeName")
                    var retry = 0
                    var total: Long? = null
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        while (key in paused) {
                            publish(key, StoreDownloadProgress(partial.length(), total, status = StoreDownloadStatus.Paused))
                            delay(200)
                        }
                        val meta = runCatching { JSONObject(metadata.readText()) }.getOrDefault(JSONObject())
                        val validator = meta.optString("validator")
                        // An unvalidated object may have changed since the interrupted request.
                        if (partial.length() > 0 && validator.isEmpty() && !partial.delete()) {
                            publish(key, StoreDownloadProgress(partial.length(), total, status = StoreDownloadStatus.Failed))
                            return@withContext DownloadResult.Failed(failureMessage())
                        }
                        var offset = partial.length()
                        publish(key, StoreDownloadProgress(offset, total))
                        try {
                            val result = withCheckedResponse(url, redirectPolicy, offset, validator) response@{ response ->
                                val code = response.status.value
                                if (code == 416) {
                                    if (offset == 0L || (partial.exists() && !partial.delete())) return@response DownloadResult.Failed(failureMessage())
                                    metadata.delete()
                                    throw RestartTransfer()
                                }
                                if (code == 408 || code == 429 || code >= 500) throw IOException("Server temporarily unavailable")
                                val append = StoreDownloadRange.appendOffset(code, response.headers["Content-Range"], offset)
                                if (append == null || (append > 0 && !StoreDownloadRange.validatorMatches(validator, response.headers["ETag"], response.headers["Last-Modified"]))) {
                                    if (offset > 0 && code == 206 && (!partial.exists() || partial.delete())) {
                                        metadata.delete()
                                        throw RestartTransfer()
                                    }
                                    return@response DownloadResult.Failed(failureMessage())
                                }
                                offset = append
                                val expectedBytes = if (code == 206) StoreDownloadRange.expectedBytes(response.headers["Content-Range"]) else null
                                total = response.headers["Content-Range"]?.substringAfterLast('/')?.toLongOrNull()
                                    ?: response.headers["Content-Length"]?.toLongOrNull()?.let { offset + it }
                                val etag = response.headers["ETag"]?.takeUnless { it.startsWith("W/") }
                                val nextValidator = if (offset > 0) validator else etag ?: response.headers["Last-Modified"].orEmpty()
                                var bytes = offset
                                var sampledBytes = bytes
                                var sampledAt = (System.nanoTime() / 1_000_000)
                                val channel = response.bodyAsChannel()
                                try {
                                    openDownloadOutput(partial, metadata, offset > 0, nextValidator).use { out ->
                                        val buffer = ByteArray(64 * 1024)
                                        while (true) {
                                            currentCoroutineContext().ensureActive()
                                            if (key in paused) throw PauseTransfer()
                                            val read = withTimeout(30_000) { channel.readAvailable(buffer, 0, buffer.size) }
                                            if (read < 0) break
                                            if (read == 0) continue
                                            if (expectedBytes != null && read.toLong() > expectedBytes - (bytes - offset)) {
                                                throw OverlongTransfer(offset > 0)
                                            }
                                            out.write(buffer, 0, read)
                                            bytes += read
                                            val now = (System.nanoTime() / 1_000_000)
                                            if (now - sampledAt >= 500) {
                                                publish(key, StoreDownloadProgress(bytes, total, (bytes - sampledBytes) * 1000 / (now - sampledAt)))
                                                sampledBytes = bytes; sampledAt = now; retry = 0
                                            }
                                        }
                                    }
                                } finally { channel.cancel(null) }
                                if (expectedBytes != null && bytes - offset < expectedBytes) throw IOException("Download interrupted")
                                if (total != null && bytes != total) throw IOException("Download interrupted")
                                if (bytes == 0L) return@response DownloadResult.Failed(failureMessage())
                                if (!partial.renameTo(destination)) throw IOException("Could not save the APK")
                                metadata.delete()
                                DownloadResult.Success(destination)
                            }
                            publish(key, StoreDownloadProgress(destination.length().takeIf { result is DownloadResult.Success } ?: partial.length(), total,
                                status = if (result is DownloadResult.Success) StoreDownloadStatus.Complete else StoreDownloadStatus.Failed))
                            return@withContext result
                        } catch (_: PauseTransfer) {
                            // Close the network request while paused; next request resumes from disk.
                        } catch (_: RestartTransfer) {
                            retry = 0
                        } catch (e: OverlongTransfer) {
                            val discarded = !partial.exists() || partial.delete()
                            metadata.delete()
                            if (!discarded || !e.canRestart) {
                                publish(key, StoreDownloadProgress(status = StoreDownloadStatus.Failed))
                                return@withContext DownloadResult.Failed(failureMessage())
                            }
                            retry = 0
                        } catch (e: TimeoutCancellationException) {
                            currentCoroutineContext().ensureActive()
                            publish(key, StoreDownloadProgress(partial.length(), total, status = StoreDownloadStatus.WaitingForNetwork))
                            delay(2000)
                        } catch (e: CancellationException) {
                            publish(key, StoreDownloadProgress(partial.length(), total, status = StoreDownloadStatus.Paused))
                            throw e
                        } catch (e: IOException) {
                            publish(key, StoreDownloadProgress(partial.length(), total, status = StoreDownloadStatus.WaitingForNetwork))
                            delay((2000L shl retry.coerceAtMost(4)).coerceAtMost(30_000))
                            retry++
                        } catch (e: Exception) {
                            publish(key, StoreDownloadProgress(partial.length(), total, status = StoreDownloadStatus.Failed))
                            return@withContext DownloadResult.Failed(failureMessage(), e)
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    DownloadResult.Failed("Download stopped")
                } finally {
                    activePartials.remove(partial.absolutePath)
                }
            }
        }

    private suspend fun <T : Any> withCheckedResponse(
        url: String,
        policy: StoreDownloadRedirectPolicy,
        offset: Long,
        validator: String,
        block: suspend (HttpResponse) -> T,
    ): T {
        fun checked(uri: URI): URI {
            require(uri.scheme.equals("https", ignoreCase = true) && uri.host != null &&
                uri.rawUserInfo == null && uri.rawFragment == null && !uri.isOpaque) {
                "APK download URL is not safe HTTPS"
            }
            return uri
        }
        var target = checked(URI(url))
        repeat(6) { hop ->
            var redirect: URI? = null
            val result = checkedClient.prepareGet(target.toASCIIString()) {
                header("Accept-Encoding", "identity")
                if (offset > 0) {
                    header("Range", "bytes=$offset-")
                    header("If-Range", validator)
                }
            }.execute { response ->
                if (response.status.value in setOf(301, 302, 303, 307, 308)) {
                    require(policy != StoreDownloadRedirectPolicy.NO_REDIRECTS && hop < 5) { "APK redirect not allowed" }
                    val location = response.headers["Location"] ?: error("APK redirect has no destination")
                    redirect = checked(target.resolve(location))
                    response.bodyAsChannel().cancel(null)
                    null
                } else block(response)
            }
            if (result != null) return result
            target = redirect ?: error("APK redirect has no destination")
        }
        error("Too many APK redirects")
    }

    private suspend fun preparePartial(dir: File, hash: String, partial: File, metadata: File) {
        legacyLocks.getOrPut(hash) { Mutex() }.withLock {
            activePartials.add(partial.absolutePath)
            if (partial.exists()) return@withLock
            val legacyPartial = File(dir, "$hash.part")
            val legacyMetadata = File(dir, "$hash.json")
            if (legacyPartial.isFile && legacyMetadata.isFile) try {
                // Copy the tiny metadata first, so an interruption cannot orphan the old partial.
                legacyMetadata.copyTo(metadata, overwrite = true)
                if (legacyPartial.renameTo(partial)) legacyMetadata.delete() else metadata.delete()
            } catch (_: IOException) {
                if (!partial.exists()) metadata.delete()
            }
            if (partial.exists()) return@withLock

            // A removed and re-added entry can reuse an inactive partial for the same release.
            // Never copy a file while another item is writing it.
            val candidate = dir.listFiles()?.asSequence()
                ?.filter { it.isFile && it.name.startsWith("$hash-") && it.name.endsWith(".part") }
                ?.filter { it.absolutePath !in activePartials }
                ?.filter { source ->
                    val sidecar = File(dir, source.name.removeSuffix(".part") + ".json")
                    sidecar.isFile && runCatching { JSONObject(sidecar.readText()).optString("validator").isNotEmpty() }.getOrDefault(false)
                }
                ?.maxByOrNull { it.length() } ?: return@withLock
            val temp = File(dir, partial.name + ".copying")
            try {
                File(dir, candidate.name.removeSuffix(".part") + ".json").copyTo(metadata, overwrite = true)
                FileInputStream(candidate).use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (!temp.renameTo(partial)) metadata.delete()
            } catch (e: CancellationException) {
                metadata.delete()
                throw e
            } catch (_: IOException) {
                metadata.delete()
            } finally {
                temp.delete()
            }
        }
    }

    private fun fileKey(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private class PauseTransfer : IOException()
    private class RestartTransfer : IOException()
    private class OverlongTransfer(val canRestart: Boolean) : IOException()
}
