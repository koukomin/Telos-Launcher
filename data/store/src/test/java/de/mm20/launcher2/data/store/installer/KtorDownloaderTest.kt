package de.mm20.launcher2.data.store.installer

import de.mm20.launcher2.store.installer.*
import io.ktor.client.HttpClient
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

class KtorDownloaderTest {
    private class Fixture(val size: Long, val failFirst: Boolean = false, val ignoreRange: Boolean = false, val slow: Boolean = false) : AutoCloseable {
        val dir = Files.createTempDirectory("telos-apk-test").toFile()
        val requests = CopyOnWriteArrayList<Long>()
        val breakConnection = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val client = HttpClient(MockEngine { request ->
            val requested = request.headers["Range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toLong() ?: 0
            requests += requested
            val start = if (ignoreRange) 0 else requested
            val first = requests.size == 1
            val body = ByteChannel()
            scope.launch {
                try {
                    val buffer = ByteArray(64 * 1024) { 42 }
                    var position = start
                    while (position < size) {
                        if (slow || failFirst && first) delay(120)
                        if (failFirst && first && position >= 384 * 1024) {
                            breakConnection.await()
                            throw IOException("Connection lost")
                        }
                        val count = minOf(buffer.size.toLong(), size - position).toInt()
                        body.writeFully(buffer, 0, count)
                        body.flush()
                        position += count
                    }
                    body.close()
                } catch (e: Exception) { body.cancel(e) }
            }
            respond(body, if (start > 0) HttpStatusCode.PartialContent else HttpStatusCode.OK,
                headersOf(*listOf(
                    "Content-Length" to listOf((size - start).toString()),
                    "ETag" to listOf("\"test-v1\""),
                ).let { headers -> if (start > 0) headers + ("Content-Range" to listOf("bytes $start-${size - 1}/$size")) else headers }.toTypedArray()))
        })
        val downloader = KtorDownloader(dir, client)
        override fun close() { scope.cancel(); client.close(); dir.deleteRecursively() }
    }

    @Test fun streamsAnApkLargerThanTheTestHeap() = runBlocking {
        // The test JVM has a 128 MiB heap. Saving this response as one byte array would fail.
        Fixture(166_283_744).use { f ->
            val result = withTimeout(60_000) { f.downloader.download("https://example.test/app.apk", "large.apk", "large") }
            assertTrue(result is DownloadResult.Success)
            assertEquals(f.size, (result as DownloadResult.Success).file.length())
            assertEquals(StoreDownloadStatus.Complete, f.downloader.progress.value["large"]?.status)
        }
    }

    @Test fun pauseClosesTheTransferAndResumeUsesThePartialFile() = runBlocking {
        Fixture(1024L * 1024, slow = true).use { f ->
            val job = async { f.downloader.download("https://example.test/app.apk", "pause.apk", "pause") }
            withTimeout(10_000) { f.downloader.progress.first { (it["pause"]?.bytes ?: 0) > 0 } }
            f.downloader.pause("pause")
            withTimeout(10_000) { f.downloader.progress.first { it["pause"]?.status == StoreDownloadStatus.Paused } }
            delay(300)
            assertFalse(job.isCompleted)
            f.downloader.resume("pause")
            val result = withTimeout(10_000) { job.await() } as DownloadResult.Success
            assertEquals(f.size, result.file.length())
            assertTrue("Expected a Range request; requests=${f.requests}", f.requests.any { it > 0 })
            assertTrue("Unexpected bytes in resumed APK", result.file.readBytes().all { it == 42.toByte() })
        }
    }

    @Test fun pauseBeforeStartingDoesNotOpenAnyNetworkRequestUntilResume() = runBlocking {
        Fixture(128L * 1024).use { f ->
            f.downloader.pause("prepaused")
            val job = async { f.downloader.download("https://example.test/paused.apk", "paused.apk", "prepaused") }
            withTimeout(10_000) { f.downloader.progress.first { it["prepaused"]?.status == StoreDownloadStatus.Paused } }
            assertTrue(f.requests.isEmpty())
            f.downloader.resume("prepaused")
            val result = withTimeout(10_000) { job.await() } as DownloadResult.Success
            assertEquals(f.size, result.file.length())
        }
    }

    @Test fun interruptedNetworkAutomaticallyResumesWithoutDuplicatingBytes() = runBlocking {
        Fixture(1024L * 1024, failFirst = true).use { f ->
            val job = async { f.downloader.download("https://example.test/app.apk", "retry.apk", "retry") }
            withTimeout(10_000) { f.downloader.progress.first { (it["retry"]?.bytes ?: 0) > 0 } }
            f.breakConnection.complete(Unit)
            val result = withTimeout(15_000) { job.await() } as DownloadResult.Success
            assertEquals(f.size, result.file.length())
            assertTrue("Expected a Range request; requests=${f.requests}", f.requests.any { it > 0 })
            assertTrue("Unexpected bytes in resumed APK", result.file.readBytes().all { it == 42.toByte() })
        }
    }

    @Test fun aServerWithoutRangeSupportRestartsSafely() = runBlocking {
        Fixture(1024L * 1024, failFirst = true, ignoreRange = true).use { f ->
            val job = async { f.downloader.download("https://example.test/app.apk", "restart.apk", "restart") }
            withTimeout(10_000) { f.downloader.progress.first { (it["restart"]?.bytes ?: 0) > 0 } }
            f.breakConnection.complete(Unit)
            val result = withTimeout(15_000) { job.await() } as DownloadResult.Success
            assertEquals(f.size, result.file.length())
            assertTrue("Expected a Range request; requests=${f.requests}", f.requests.any { it > 0 })
            assertTrue("Unexpected bytes in resumed APK", result.file.readBytes().all { it == 42.toByte() })
        }
    }

    @Test fun simultaneousItemsWithTheSameUrlKeepIndependentFiles() = runBlocking {
        Fixture(512L * 1024, slow = true).use { f ->
            val url = "https://example.test/shared.apk"
            val first = async { f.downloader.download(url, "same.apk", "item-a") }
            withTimeout(10_000) { f.downloader.progress.first { (it["item-a"]?.bytes ?: 0) > 0 } }
            val second = async { f.downloader.download(url, "same.apk", "item-b") }
            val results = withTimeout(15_000) { awaitAll(first, second) }.map { it as DownloadResult.Success }
            assertNotEquals(results[0].file, results[1].file)
            assertEquals(listOf(0L, 0L), f.requests.take(2))
            results.forEach { result ->
                assertEquals(f.size, result.file.length())
                assertTrue(result.file.readBytes().all { it == 42.toByte() })
            }
        }
    }

    @Test fun repeatedTransfersDoNotReplaceAnApkStillInUse() = runBlocking {
        Fixture(128L * 1024).use { f ->
            val url = "https://example.test/shared.apk"
            val first = f.downloader.download(url, "same.apk", "same-item") as DownloadResult.Success
            val second = f.downloader.download(url, "same.apk", "same-item") as DownloadResult.Success
            assertNotEquals(first.file, second.file)
            assertEquals(f.size, first.file.length())
            assertEquals(f.size, second.file.length())
        }
    }

    @Test fun legacyPartialResumesAfterAnInterruptedMetadataMigration() = runBlocking {
        Fixture(256L * 1024).use { f ->
            val url = "https://example.test/legacy.apk"
            val key = "item"
            fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
            val urlHash = hash(url)
            val prefix = ByteArray(32 * 1024) { 42 }
            File(f.dir, "$urlHash.part").writeBytes(prefix)
            val legacyMetadata = JSONObject().put("validator", "\"test-v1\"").toString()
            File(f.dir, "$urlHash.json").writeText(legacyMetadata)
            // A previous migration may have copied metadata before the process stopped.
            File(f.dir, "$urlHash-${hash(key)}.json").writeText(legacyMetadata)
            val result = f.downloader.download(url, "legacy.apk", key) as DownloadResult.Success
            assertEquals(prefix.size.toLong(), f.requests.first())
            assertEquals(f.size, result.file.length())
            assertTrue(result.file.readBytes().all { it == 42.toByte() })
            assertFalse(File(f.dir, "$urlHash.part").exists())
        }
    }

    @Test fun readdedEntryCanResumeAnInactivePartialFromTheSameUrl() = runBlocking {
        Fixture(1024L * 1024, slow = true).use { f ->
            val url = "https://example.test/shared.apk"
            val original = async { f.downloader.download(url, "same.apk", "old-item") }
            withTimeout(10_000) { f.downloader.progress.first { (it["old-item"]?.bytes ?: 0) > 0 } }
            original.cancelAndJoin()
            val requestsBeforeRetry = f.requests.size
            val result = withTimeout(15_000) { f.downloader.download(url, "same.apk", "new-item") } as DownloadResult.Success
            assertTrue(f.requests.drop(requestsBeforeRetry).first() > 0L)
            assertEquals(f.size, result.file.length())
            assertTrue(result.file.readBytes().all { it == 42.toByte() })
            assertTrue(f.dir.listFiles().orEmpty().any { it.name.endsWith(".part") })
        }
    }

    @Test fun longUnicodeSuggestionsStillProduceAUsableApkFile() = runBlocking {
        Fixture(1024).use { f ->
            val result = f.downloader.download("https://example.test/app.apk", "α".repeat(400) + ".apk", "item") as DownloadResult.Success
            assertTrue(result.file.name.endsWith(".apk"))
            assertEquals(f.size, result.file.length())
        }
    }

    private suspend fun assertUnsafePartialRestarts(contentRange: String, etag: String) {
        val dir = Files.createTempDirectory("telos-apk-range").toFile()
        val url = "https://example.test/changing.apk"
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        File(dir, "$hash.part").writeBytes(ByteArray(128) { 1 })
        File(dir, "$hash.json").writeText(JSONObject().put("validator", "\"v1\"").toString())
        val requests = mutableListOf<String?>()
        val client = HttpClient(MockEngine { request ->
            val range = request.headers["Range"]
            requests += range
            if (range != null) {
                respond(io.ktor.utils.io.ByteReadChannel(ByteArray(1920) { 2 }), HttpStatusCode.PartialContent,
                    headersOf("Content-Range" to listOf(contentRange), "ETag" to listOf(etag)))
            } else {
                respond(io.ktor.utils.io.ByteReadChannel(ByteArray(2048) { 2 }), HttpStatusCode.OK,
                    headersOf("Content-Length" to listOf("2048"), "ETag" to listOf("\"v2\"")))
            }
        })
        try {
            val result = withTimeout(10_000) { KtorDownloader(dir, client).download(url, "app.apk", "item") } as DownloadResult.Success
            assertEquals(listOf("bytes=128-", null), requests)
            assertEquals(2048L, result.file.length())
            assertTrue(result.file.readBytes().all { it == 2.toByte() })
        } finally {
            client.close()
            dir.deleteRecursively()
        }
    }

    @Test fun changedValidatorRestartsBeforeAppending() = runBlocking {
        assertUnsafePartialRestarts("bytes 128-2047/2048", "\"v2\"")
    }

    @Test fun incorrectRangeRestartsBeforeAppending() = runBlocking {
        assertUnsafePartialRestarts("bytes 0-1919/2048", "\"v1\"")
    }

    @Test fun unknownRangeTotalRestartsBeforeAppending() = runBlocking {
        assertUnsafePartialRestarts("bytes 128-2047/*", "\"v1\"")
    }

    @Test fun overlongRangeBodyDoesNotCompleteAConflictingFile() = runBlocking {
        assertUnsafePartialRestarts("bytes 128-1023/2048", "\"v1\"")
    }

    @Test fun overlongInitialPartialFailsWithoutRetryingForever() = runBlocking {
        val dir = Files.createTempDirectory("telos-apk-overlong").toFile()
        var requests = 0
        val client = HttpClient(MockEngine {
            requests++
            respond(io.ktor.utils.io.ByteReadChannel(ByteArray(8) { 2 }), HttpStatusCode.PartialContent,
                headersOf("Content-Range" to listOf("bytes 0-3/8"), "ETag" to listOf("\"v1\"")))
        })
        try {
            val result = withTimeout(10_000) { KtorDownloader(dir, client).download("https://example.test/app.apk", "app.apk", "item") }
            assertTrue(result is DownloadResult.Failed)
            assertEquals(1, requests)
            assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".part") })
        } finally { client.close(); dir.deleteRecursively() }
    }

    @Test fun fullResponseTruncatesOldBytesBeforeWritingMetadata() {
        val dir = Files.createTempDirectory("telos-apk-output").toFile()
        try {
            val partial = File(dir, "download.part").apply { writeBytes(ByteArray(128) { 1 }) }
            val invalidMetadata = File(dir, "metadata-directory").apply { mkdir() }
            assertThrows(IOException::class.java) { openDownloadOutput(partial, invalidMetadata, false, "\"v2\"") }
            assertEquals(0L, partial.length())
        } finally { dir.deleteRecursively() }
    }
    @Test fun onlyHttpsRedirectsAndNoMetadataCredentialsReachCdn() = runBlocking {
        val dir = Files.createTempDirectory("telos-apk-redirect").toFile()
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            requests += request.url.host
            assertNull(request.headers[HttpHeaders.Authorization])
            assertNull(request.headers[HttpHeaders.Cookie])
            if (request.url.host == "example.test") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://cdn.example.test/app.apk"))
            } else respond("apk", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "3"))
        }) {
            defaultRequest {
                header(HttpHeaders.Authorization, "Bearer fixture")
                header(HttpHeaders.Cookie, "session=fixture")
            }
        }
        try {
            val result = withTimeout(10_000) { KtorDownloader(dir, client).download("https://example.test/app.apk", "app.apk") }
            assertTrue(result is DownloadResult.Success)
            assertEquals(listOf("example.test", "cdn.example.test"), requests)
        } finally { client.close(); dir.deleteRecursively() }
    }

    @Test fun rejectsDowngradeBeforeConnectingAndSignedRepositoryRedirects() = runBlocking {
        val dir = Files.createTempDirectory("telos-apk-redirect-block").toFile()
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            requests += request.url.toString()
            val location = if (request.url.encodedPath == "/downgrade.apk") {
                // Assemble the negative fixture without advertising a production cleartext endpoint.
                java.net.URI("http", "example.test", "/app.apk", null).toString()
            } else "https://cdn.example.test/app.apk"
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, location))
        })
        try {
            val downloader = KtorDownloader(dir, client)
            val downgrade = withTimeout(10_000) { downloader.download("https://example.test/downgrade.apk", "app.apk") }
            assertTrue(downgrade is DownloadResult.Failed)
            val signed = withTimeout(10_000) {
                downloader.download("https://example.test/signed.apk", "app.apk", redirectPolicy = StoreDownloadRedirectPolicy.NO_REDIRECTS)
            }
            assertTrue(signed is DownloadResult.Failed)
            assertEquals(listOf("https://example.test/downgrade.apk", "https://example.test/signed.apk"), requests)
        } finally { client.close(); dir.deleteRecursively() }
    }
}
