package de.mm20.launcher2.data.store.fetcher

import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseAsset
import de.mm20.launcher2.store.model.ReleaseHistoryError
import de.mm20.launcher2.store.model.ReleaseHistoryResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GitHubHistoryFetcherTest {
    private val source = AppSource.GitHub("owner", "repo", "arm64")
    private val digest = "sha256:" + "a".repeat(64)

    private fun asset(name: String, url: String = "https://github.com/owner/repo/releases/download/v1/$name",
                      state: String = "uploaded", size: Long = 123L) = JSONObject()
        .put("name", name).put("browser_download_url", url).put("state", state)
        .put("size", size).put("digest", digest)

    private fun release(
        id: Long,
        tag: String = "v$id",
        draft: Boolean = false,
        prerelease: Boolean = false,
        url: String = "https://github.com/owner/repo/releases/tag/$tag",
        assets: JSONArray = JSONArray(listOf(asset("app-arm64.apk", "https://github.com/owner/repo/releases/download/$tag/app-arm64.apk"))),
    ) = JSONObject()
        .put("id", id).put("tag_name", tag).put("html_url", url)
        .put("draft", draft).put("prerelease", prerelease)
        .put("published_at", "2026-01-01T00:00:00Z")
        .put("body", "Actual release notes").put("assets", assets)

    // The production path uses ApkPicker. The injected seam keeps these source/API
    // fixtures independent from android.os.Build and its separately tested ABI policy.
    private fun pick(assets: List<ReleaseAsset>, filter: String?): ReleaseAsset? =
        assets.firstOrNull { filter.isNullOrBlank() || Regex(filter).containsMatchIn(it.name) }

    @Test fun filtersDraftsPrereleasesAndKeepsRealRawTagAndNoAssetEntries() {
        val page = JSONArray(listOf(
            release(1, tag = "release/1.2"),
            release(2, draft = true),
            release(3, prerelease = true),
            release(4, assets = JSONArray(listOf(asset("app-x86.apk", "https://github.com/owner/repo/releases/download/v4/app-x86.apk")))),
        ))
        val entries = parseHistoryPage(page, source, ::pick)
        assertEquals(listOf(1L, 4L), entries.map { it.id })
        assertEquals("release/1.2", entries.first().tag)
        assertEquals("https://github.com/owner/repo/releases/tag/release/1.2", entries.first().releaseUrl)
        assertEquals("actual release notes", entries.first().changelog?.lowercase())
        assertEquals(1767225600000L, entries.first().publishedAt)
        assertEquals("app-arm64.apk", entries.first().matchingAsset?.name)
        assertEquals(123L, entries.first().matchingAsset?.size)
        assertEquals(digest, entries.first().matchingAsset?.reportedSha256)
        assertNull(entries[1].matchingAsset)
        assertEquals(listOf(1L, 3L, 4L),
            parseHistoryPage(page, source.copy(includePrereleases = true), ::pick).map { it.id })
    }

    @Test fun encodedTagsMustMatchTheOriginalReleaseAndAssetIdentity() {
        val raw = "release/v2+test%2F"
        val encoded = "release%2Fv2%2Btest%252F"
        val page = JSONArray(listOf(
            release(7, tag = raw, url = "https://github.com/owner/repo/releases/tag/$encoded",
                assets = JSONArray(listOf(
                    asset("app-arm64.apk", "https://github.com/owner/repo/releases/download/$encoded/app-arm64.apk")
                ))),
            release(8, tag = "v8", url = "https://github.com/owner/repo/releases/tag/v9"),
            release(9, assets = JSONArray(listOf(
                asset("app-arm64.apk", "https://github.com/owner/repo/releases/download/v8/app-arm64.apk")
            ))),
        ))
        val entries = parseHistoryPage(page, source, ::pick)
        assertEquals(listOf(7L, 9L), entries.map { it.id })
        assertEquals(raw, entries.first().tag)
        assertNotNull(entries.first().matchingAsset)
        assertNull(entries.last().matchingAsset)
    }

    @Test fun rejectsForeignLinksAndNonUploadedOrEmptyAssets() {
        val page = JSONArray(listOf(
            release(1, url = "https://evil.example/owner/repo/releases/tag/v1"),
            // Deliberately insecure input: the parser must reject a non-HTTPS release URL.
            release(2, url = java.net.URI("http", "github.com", "/owner/repo/releases/tag/v2", null).toASCIIString()),
            release(3, url = "https://github.com/other/repo/releases/tag/v3"),
            release(4, assets = JSONArray(listOf(
                asset("malicious-arm64.apk", url = "https://github.com.evil.example/owner/repo/releases/download/v1/a.apk"),
                asset("foreign-arm64.apk", url = "https://github.com/other/repo/releases/download/v1/a.apk"),
                asset("new-arm64.apk", state = "new"),
                asset("empty-arm64.apk", size = 0),
                asset("notes-arm64.zip"),
            ))),
        ))
        val entries = parseHistoryPage(page, source, ::pick)
        assertEquals(listOf(4L), entries.map { it.id })
        assertNull(entries.first().matchingAsset)
    }

    @Test fun readsAtMostTwoPagesAndDeduplicatesStableIdsAndTags() = runBlocking {
        val calls = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            val page = request.url.parameters["page"]!!
            calls += page
            assertEquals("15", request.url.parameters["per_page"])
            val releases = when (page) {
                "1" -> (1L..15L).map { release(it) }
                else -> (15L..29L).map { release(it) }
            }
            respond(JSONArray(releases).toString())
        })
        try {
            val result = GitHubHistoryFetcher(client, { "" }, picker = ::pick).load(source, false)
            assertTrue(result is ReleaseHistoryResult.Loaded)
            val history = (result as ReleaseHistoryResult.Loaded).history
            assertEquals(listOf("1", "2"), calls)
            assertEquals((1L..29L).toList(), history.entries.map { it.id })
            assertTrue(history.mayHaveMore)
        } finally { client.close() }
    }

    @Test fun cachesBySourceFilterAndCredentialsAndKeepsStaleDataOnRefreshFailure() = runBlocking {
        var calls = 0
        var token = "first"
        var time = 10_000L
        var rateLimited = false
        val client = HttpClient(MockEngine { request ->
            assertFalse(request.url.toString().contains(token))
            assertEquals("Bearer $token", request.headers["Authorization"])
            calls++
            if (rateLimited) respond("{}", HttpStatusCode.TooManyRequests)
            else respond(JSONArray(listOf(release(calls.toLong()))).toString())
        })
        try {
            val fetcher = GitHubHistoryFetcher(client, { token }, { time }, ::pick)
            val first = fetcher.load(source, false) as ReleaseHistoryResult.Loaded
            assertFalse(first.cached)
            val reused = fetcher.load(source, false) as ReleaseHistoryResult.Loaded
            assertTrue(reused.cached)
            assertEquals(first.history, reused.history)
            assertEquals(1, calls)
            val filtered = fetcher.load(source.copy(assetNameRegex = "x86"), false) as ReleaseHistoryResult.Loaded
            assertNull(filtered.history.entries.single().matchingAsset)
            assertEquals(2, calls)
            time += 5 * 60 * 1000L
            val fresh = fetcher.load(source, false) as ReleaseHistoryResult.Loaded
            assertFalse(fresh.cached)
            assertEquals(3, calls)
            rateLimited = true
            val failed = fetcher.load(source, true) as ReleaseHistoryResult.Failed
            assertEquals(ReleaseHistoryError.AccessOrRateLimit, failed.error)
            assertEquals(fresh.history, failed.previous)
            token = "second"
            val newCredential = fetcher.load(source, false) as ReleaseHistoryResult.Failed
            assertNull(newCredential.previous)
            assertEquals(5, calls)
        } finally { client.close() }
    }

    @Test fun badFiltersAndRepositorySegmentsNeverFetch() = runBlocking {
        val client = HttpClient(MockEngine { error("Unexpected network request") })
        try {
            val fetcher = GitHubHistoryFetcher(client, { "" }, picker = ::pick)
            assertEquals(ReleaseHistoryError.InvalidFilter,
                (fetcher.load(source.copy(assetNameRegex = "["), false) as ReleaseHistoryResult.Failed).error)
            assertEquals(ReleaseHistoryError.NotAccessible,
                (fetcher.load(source.copy(owner = "../evil"), false) as ReleaseHistoryResult.Failed).error)
        } finally { client.close() }
    }

    @Test fun emptyResponseIsRealEmptyHistoryAndNotSyntheticVersion() = runBlocking {
        val client = HttpClient(MockEngine { respond("[]") })
        try {
            val result = GitHubHistoryFetcher(client, { "" }, picker = ::pick).load(source, false) as ReleaseHistoryResult.Loaded
            assertTrue(result.history.entries.isEmpty())
            assertFalse(result.history.mayHaveMore)
        } finally { client.close() }
    }

    @Test fun cancellationIsNeverConvertedToStaleOrFailedResult() = runBlocking {
        val client = HttpClient(MockEngine { throw CancellationException("cancelled fixture") })
        try {
            val fetcher = GitHubHistoryFetcher(client, { "" }, picker = ::pick)
            try {
                fetcher.load(source, false)
                fail("Expected cancellation")
            } catch (_: CancellationException) {
                // cancellation must leave the coroutine, not be swallowed as a UI error
            }
        } finally { client.close() }
    }
}
