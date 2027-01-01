package de.mm20.launcher2.data.store.fetcher

import de.mm20.launcher2.store.model.ApkPicker
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseAsset
import de.mm20.launcher2.store.model.ReleaseHistory
import de.mm20.launcher2.store.model.ReleaseHistoryAsset
import de.mm20.launcher2.store.model.ReleaseHistoryEntry
import de.mm20.launcher2.store.model.ReleaseHistoryError
import de.mm20.launcher2.store.model.ReleaseHistoryResult
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.net.URI
import java.security.MessageDigest
import java.time.Instant

/**
 * Deliberately bounded GitHub release history, independent of the latest-release updater.
 * Never exposes a historical APK as an authorized install; versions and digests here are
 * source metadata, not Android archive metadata or a verified signature.
 */
internal class GitHubHistoryFetcher(
    private val httpClient: HttpClient,
    private val token: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val picker: (List<ReleaseAsset>, String?) -> ReleaseAsset? = ApkPicker::pick,
) {
    private val mutex = Mutex()
    // Access-ordered bounded in-memory cache: nothing private is persisted.
    private val cache = LinkedHashMap<AppSource.GitHub, ReleaseHistory>(16, 0.75f, true)
    private var credentialDigest: ByteArray? = null

    suspend fun load(source: AppSource.GitHub, forceRefresh: Boolean): ReleaseHistoryResult = mutex.withLock {
        val filter = source.assetNameRegex
        if (!filter.isNullOrBlank() && runCatching { Regex(filter) }.isFailure) {
            return@withLock ReleaseHistoryResult.Failed(ReleaseHistoryError.InvalidFilter)
        }
        if (!validPathSegment(source.owner) || !validPathSegment(source.repo)) {
            return@withLock ReleaseHistoryResult.Failed(ReleaseHistoryError.NotAccessible)
        }
        val credential = token()
        val digest = MessageDigest.getInstance("SHA-256").digest(credential.toByteArray(Charsets.UTF_8))
        if (credentialDigest?.contentEquals(digest) != true) {
            cache.clear()
            credentialDigest = digest
        }
        val previous = cache[source]
        if (!forceRefresh && previous != null && (clock() - previous.fetchedAt) in 0L until CACHE_MS) {
            return@withLock ReleaseHistoryResult.Loaded(previous, cached = true)
        }
        try {
            val history = withTimeoutOrNull(REQUEST_TIMEOUT_MS) { fetch(source, credential) }
                ?: throw HistoryFailure(ReleaseHistoryError.Unavailable)
            cache[source] = history
            if (cache.size > CACHE_ENTRIES) cache.remove(cache.keys.first())
            ReleaseHistoryResult.Loaded(history, cached = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: HistoryFailure) {
            ReleaseHistoryResult.Failed(failure.error, previous)
        } catch (_: Exception) {
            // Don't expose authentication details, server bodies or arbitrary exception text.
            ReleaseHistoryResult.Failed(ReleaseHistoryError.Unavailable, previous)
        }
    }

    private suspend fun fetch(source: AppSource.GitHub, credential: String): ReleaseHistory {
        val entries = LinkedHashMap<Long, ReleaseHistoryEntry>()
        val tags = HashSet<String>()
        var mayHaveMore = false
        for (page in 1..MAX_PAGES) {
            val response = httpClient.getText(
                "https://api.github.com/repos/${source.owner}/${source.repo}/releases?per_page=$PAGE_SIZE&page=$page",
                accept = "application/vnd.github+json",
                bearer = credential,
            )
            when (response.code) {
                401, 403, 429 -> throw HistoryFailure(ReleaseHistoryError.AccessOrRateLimit)
                404 -> throw HistoryFailure(ReleaseHistoryError.NotAccessible)
            }
            if (!response.ok) throw HistoryFailure(ReleaseHistoryError.Unavailable)
            val releases = JSONArray(response.body)
            if (releases.length() > PAGE_SIZE) throw HistoryFailure(ReleaseHistoryError.Unavailable)
            for (entry in parseHistoryPage(releases, source, picker)) {
                if (entry.id !in entries && tags.add(entry.tag)) entries[entry.id] = entry
            }
            if (releases.length() < PAGE_SIZE) break
            if (page == MAX_PAGES) mayHaveMore = true
        }
        return ReleaseHistory(entries.values.toList(), clock(), mayHaveMore)
    }

    private class HistoryFailure(val error: ReleaseHistoryError) : Exception()

    private companion object {
        const val PAGE_SIZE = 15
        const val MAX_PAGES = 2
        const val CACHE_ENTRIES = 16
        const val CACHE_MS = 5 * 60 * 1000L
        const val REQUEST_TIMEOUT_MS = 40_000L
    }
}

private fun validPathSegment(value: String): Boolean =
    value != "." && value != ".." && value.matches(Regex("[A-Za-z0-9_.-]{1,100}"))

/** Only links to the official release on this repository, not arbitrary supplied URLs. */
private fun githubReleaseLink(url: String, source: AppSource.GitHub, kind: String, suffix: String): Boolean =
    runCatching {
        val uri = URI(url)
        val expected = "/${source.owner}/${source.repo}/releases/$kind/"
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("github.com", ignoreCase = true) &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
            uri.rawQuery == null && uri.rawFragment == null &&
            uri.normalize().rawPath == uri.rawPath &&
            uri.path.startsWith(expected, ignoreCase = true) && uri.path.substring(expected.length) == suffix
    }.getOrDefault(false)

internal fun parseHistoryPage(
    releases: JSONArray,
    source: AppSource.GitHub,
    picker: (List<ReleaseAsset>, String?) -> ReleaseAsset?,
): List<ReleaseHistoryEntry> = buildList {
    for (i in 0 until releases.length()) {
        val release = releases.optJSONObject(i) ?: continue
        if (release.optBoolean("draft", true) || !release.has("prerelease")) continue
        val prerelease = release.optBoolean("prerelease")
        if (prerelease && !source.includePrereleases) continue
        val id = release.optLong("id")
        val tag = release.optString("tag_name")
        val releaseUrl = release.optString("html_url")
        if (id <= 0L || tag.isBlank() || tag.length > 512 || !githubReleaseLink(releaseUrl, source, "tag", tag)) continue
        val candidates = ArrayList<ReleaseAsset>()
        val metadata = HashMap<Pair<String, String>, ReleaseHistoryAsset>()
        release.optJSONArray("assets")?.let { assets ->
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                val size = asset.optLong("size").takeIf { it > 0L }
                if (asset.optString("state") != "uploaded" || size == null ||
                    name.length > 255 || !name.endsWith(".apk", ignoreCase = true) ||
                    !githubReleaseLink(url, source, "download", "$tag/$name")
                ) continue
                val digest = asset.optString("digest")
                    .takeIf { it.matches(Regex("sha256:[0-9a-fA-F]{64}")) }?.lowercase()
                val candidate = ReleaseAsset(name, url, size)
                candidates += candidate
                metadata[name to url] = ReleaseHistoryAsset(name, size, digest)
            }
        }
        val matching = picker(candidates, source.assetNameRegex)?.let { metadata[it.name to it.url] }
        add(
            ReleaseHistoryEntry(
                id = id,
                tag = tag,
                releaseUrl = releaseUrl,
                publishedAt = release.optString("published_at").takeIf { it.isNotBlank() }
                    ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                prerelease = prerelease,
                changelog = release.optString("body").takeIf { !release.isNull("body") && it.isNotBlank() }?.take(4000),
                matchingAsset = matching,
            )
        )
    }
}
