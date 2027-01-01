package de.mm20.launcher2.data.store.fetcher

import android.os.Build
import android.util.JsonReader
import android.util.JsonToken
import de.mm20.launcher2.store.fetcher.SourceFetcher
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseArtifact
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves APKs only from F-Droid's signed v2 index chain. The per-app API is
 * documented as display-only; neither it nor unsigned index-v1 JSON supplies
 * install authorization, even over HTTPS.
 */
class FDroidFetcher(
    httpClient: HttpClient = HttpClient(),
    private val deviceAbis: () -> List<String> = { Build.SUPPORTED_ABIS.toList() },
    private val deviceSdk: () -> Int = { Build.VERSION.SDK_INT },
) : SourceFetcher<AppSource.FDroid> {
    // No implicit redirects (including HTTP downgrades or mirror changes).
    private val scopedClient = httpClient.config {
        followRedirects = false
        expectSuccess = false
    }
    private val cacheLock = Mutex()
    private data class Cached(
        val entry: FDroidEntry,
        val loadedAtNanos: Long,
        val releases: Map<String, ReleaseArtifact>,
    )
    private val cache = LinkedHashMap<FDroidRepository, Cached>(4, 0.75f, true)

    override suspend fun fetchLatestRelease(source: AppSource.FDroid): ReleaseArtifact? =
        try { fetch(source) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    suspend fun fetch(source: AppSource.FDroid): ReleaseArtifact {
        val repo = FDroidRepository.parse(source.repoUrl)
        require(PACKAGE_NAME.matches(source.packageName) && source.packageName.length <= 255) {
            "Invalid F-Droid package name"
        }
        // A refresh of many tracked apps downloads and verifies the index once,
        // never once per package. Only small selected metadata is retained.
        val entries = cacheLock.withLock {
            val previous = cache[repo]
            val now = System.nanoTime()
            if (previous != null && now - previous.loadedAtNanos in 0..CACHE_TTL_NANOS) {
                previous.releases
            } else {
                val fresh = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(FETCH_TIMEOUT_MILLIS) { load(repo, previous) }
                        ?: throw StoreFetchException("F-Droid repository refresh timed out")
                }
                cache[repo] = fresh
                while (cache.size > MAX_CACHED_REPOS) {
                    cache.remove(cache.keys.first())
                }
                fresh.releases
            }
        }
        return entries[source.packageName]
            ?: throw StoreFetchException("No verified compatible stable APK for ${source.packageName}")
    }

    private suspend fun load(repo: FDroidRepository, previous: Cached?): Cached {
        val archive = File.createTempFile("telos-fdroid-entry-", ".jar")
        try {
            download(repo.fileUrl("entry.jar"), archive, FDroidIndexSecurity.MAX_ENTRY_JAR_BYTES)
            val entry = FDroidIndexSecurity.verifyEntry(archive, repo.certificateSha256, System.currentTimeMillis())
            if (previous != null) {
                require(entry.timestamp >= previous.entry.timestamp &&
                    (entry.timestamp != previous.entry.timestamp || entry == previous.entry)) {
                    "F-Droid repository index timestamp went backwards or changed without a new timestamp"
                }
                // The freshly verified signed descriptor authenticates the same exact
                // index. Retain the compact metadata without downloading 80+ MB again.
                if (entry == previous.entry) return previous.copy(loadedAtNanos = System.nanoTime())
            }
            // No unsigned or v1 fallback on any signature, time, size or digest error.
            val index = File.createTempFile("telos-fdroid-index-", ".json")
            try {
                download(repo.fileUrl("index-v2.json"), index, entry.size, entry.indexSha256)
                currentCoroutineContext().ensureActive()
                val releases = index.inputStream().buffered().reader(Charsets.UTF_8).use { input ->
                    JsonReader(input).use { reader ->
                        readIndex(reader, repo, deviceAbis(), deviceSdk())
                    }
                }
                return Cached(entry, System.nanoTime(), releases)
            } finally { index.delete() }
        } finally { archive.delete() }
    }

    private suspend fun download(url: String, destination: File, maxBytes: Long, expectedSha256: String? = null) {
        scopedClient.prepareGet(url) {
            header("Accept-Encoding", "identity")
            header("User-Agent", "Telos Store")
        }.execute { response ->
            require(response.status.value == 200 && response.call.request.url.toString() == url) {
                "F-Droid repository request failed or redirected"
            }
            require((response.headers["Content-Length"]?.toLongOrNull() ?: 0) <= maxBytes) {
                "F-Droid response exceeds its size limit"
            }
            val channel = response.bodyAsChannel()
            try {
                destination.outputStream().buffered().use { output ->
                    val bytes = ByteArray(64 * 1024)
                    var total = 0L
                    val digest = expectedSha256?.let { MessageDigest.getInstance("SHA-256") }
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = channel.readAvailable(bytes, 0, bytes.size)
                        if (count < 0) break
                        if (count == 0) continue
                        total += count
                        require(total <= maxBytes) { "F-Droid response exceeds its size limit" }
                        output.write(bytes, 0, count)
                        digest?.update(bytes, 0, count)
                    }
                    require(total > 0) { "Empty F-Droid response" }
                    if (expectedSha256 != null) {
                        require(total == maxBytes && FDroidIndexSecurity.digest(requireNotNull(digest).digest()) == expectedSha256) {
                            "F-Droid index size or SHA-256 mismatch"
                        }
                    }
                }
            } finally { channel.cancel(null) }
        }
    }

    private suspend fun readIndex(reader: JsonReader, repo: FDroidRepository, abis: List<String>, sdk: Int):
        Map<String, ReleaseArtifact> {
        val releases = LinkedHashMap<String, ReleaseArtifact>()
        var found = false
        fields(reader) { field ->
            if (field != "packages") reader.skipValue()
            else {
                found = true
                reader.beginObject()
                val names = mutableSetOf<String>()
                while (reader.hasNext()) {
                    currentCoroutineContext().ensureActive()
                    val packageName = reader.nextName()
                    require(names.size < MAX_PACKAGES && names.add(packageName)) { "Too many or duplicate F-Droid packages" }
                    if (!PACKAGE_NAME.matches(packageName) || packageName.length > 255) {
                        reader.skipValue()
                        continue
                    }
                    readPackage(reader, repo, abis, sdk)?.let { chosen ->
                        releases[packageName] = ReleaseArtifact(
                            version = chosen.versionName.ifBlank { chosen.versionCode.toString() },
                            versionCode = chosen.versionCode,
                            size = chosen.size,
                            downloadUrl = repo.fileUrl(chosen.name),
                            publishedAt = chosen.added,
                            sha256 = FDroidRepository.sha256(chosen.sha256),
                        )
                    }
                }
                reader.endObject()
            }
        }
        require(found && reader.peek() == JsonToken.END_DOCUMENT) { "Invalid F-Droid index" }
        return releases
    }

    private fun readPackage(reader: JsonReader, repo: FDroidRepository, abis: List<String>, sdk: Int): FDroidApk? {
        var preferredSigner: String? = null
        var suggested: Long? = null
        val versions = ArrayList<FDroidApk>()
        fields(reader) { field ->
            when (field) {
                "metadata" -> fields(reader) { k ->
                    when (k) {
                        "preferredSigner" -> preferredSigner = nullableString(reader, 128)
                        "suggestedVersionCode" -> suggested = nullableLong(reader)
                        else -> reader.skipValue()
                    }
                }
                "versions" -> {
                    reader.beginObject()
                    val hashes = mutableSetOf<String>()
                    while (reader.hasNext()) {
                        val key = reader.nextName()
                        require(hashes.size < MAX_VERSIONS_PER_PACKAGE && hashes.add(key)) {
                            "Too many or duplicate F-Droid APK versions"
                        }
                        if (FDroidRepository.sha256(key) == null) reader.skipValue()
                        else versions.add(readVersion(reader, key))
                    }
                    reader.endObject()
                }
                else -> reader.skipValue()
            }
        }
        return FDroidApkSelection.choose(versions, repo, preferredSigner, suggested, abis, sdk)
    }

    private fun readVersion(reader: JsonReader, key: String): FDroidApk {
        var name = ""
        var hash = ""
        var size = 0L
        var code = 0L
        var version = ""
        var added: Long? = null
        var minSdk: Int? = null
        var maxSdk: Int? = null
        var abis = emptyList<String>()
        var signers = emptyList<String>()
        var channels = emptyList<String>()
        fields(reader) { k ->
            when (k) {
                "added" -> added = nullableLong(reader)?.takeIf { it > 0 }
                "releaseChannels" -> channels = strings(reader)
                "file" -> fields(reader) { f ->
                    when (f) {
                        "name" -> name = nullableString(reader, 255).orEmpty()
                        "sha256" -> hash = nullableString(reader, 128).orEmpty()
                        "size" -> size = nullableLong(reader) ?: 0L
                        else -> reader.skipValue()
                    }
                }
                "manifest" -> fields(reader) { m ->
                    when (m) {
                        "versionCode" -> code = nullableLong(reader) ?: 0L
                        "versionName" -> version = nullableString(reader, 512).orEmpty()
                        "nativecode" -> abis = strings(reader)
                        "usesSdk" -> fields(reader) { s ->
                            when (s) {
                                "minSdkVersion" -> minSdk = nullableLong(reader)?.let { it.toInt().also { n -> require(n.toLong() == it && n >= 0) } }
                                "maxSdkVersion" -> maxSdk = nullableLong(reader)?.let { it.toInt().also { n -> require(n.toLong() == it && n >= 0) } }
                                else -> reader.skipValue()
                            }
                        }
                        "signer" -> fields(reader) { s ->
                            if (s == "sha256") signers = strings(reader) else reader.skipValue()
                        }
                        else -> reader.skipValue()
                    }
                }
                else -> reader.skipValue()
            }
        }
        return FDroidApk(key, name, hash, size, code, version, added, abis, minSdk, maxSdk, signers, channels)
    }

    /** Reject duplicate security-relevant object fields, while skipping unrelated index metadata. */
    private inline fun fields(reader: JsonReader, action: (String) -> Unit) {
        reader.beginObject()
        val seen = mutableSetOf<String>()
        while (reader.hasNext()) {
            val name = reader.nextName()
            require(seen.size < 256 && seen.add(name)) { "Duplicate F-Droid index field" }
            action(name)
        }
        reader.endObject()
    }

    private fun nullableLong(reader: JsonReader): Long? =
        if (reader.peek() == JsonToken.NULL) { reader.nextNull(); null } else reader.nextLong()

    private fun nullableString(reader: JsonReader, maxLength: Int): String? =
        if (reader.peek() == JsonToken.NULL) { reader.nextNull(); null }
        else reader.nextString().also { require(it.length <= maxLength) { "Oversized F-Droid field" } }

    private fun strings(reader: JsonReader): List<String> {
        val result = ArrayList<String>()
        reader.beginArray()
        while (reader.hasNext()) {
            require(result.size < 32) { "Oversized F-Droid field list" }
            result.add(nullableString(reader, 128) ?: error("Unexpected null F-Droid field"))
        }
        reader.endArray()
        return result
    }

    private companion object {
        const val MAX_PACKAGES = 20_000
        const val MAX_VERSIONS_PER_PACKAGE = 1000
        const val MAX_CACHED_REPOS = 2
        const val CACHE_TTL_NANOS = 10L * 60 * 1_000_000_000
        const val FETCH_TIMEOUT_MILLIS = 5L * 60 * 1000
        val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
    }
}
