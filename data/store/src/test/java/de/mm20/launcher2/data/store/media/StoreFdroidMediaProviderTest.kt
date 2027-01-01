package de.mm20.launcher2.data.store.media

import de.mm20.launcher2.store.model.AppSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Base64

class StoreFdroidMediaProviderTest {
    private val source = AppSource.FDroid("org.fdroid.fdroid")
    private val screenshot = "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/01-latest.png"
    private val html = """<li class="js_slide screenshot"><img src="$screenshot" /></li>"""
    private val png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRioAAAAASUVORK5CYII=")

    @Test fun metadataAndImagesAreCachedAndOfflineDoesNotStartNetwork() = runBlocking {
        var requests = 0
        var online = true
        var clock = 0L
        val client = HttpClient(MockEngine { request ->
            requests++
            assertNull(request.headers["Authorization"])
            assertNull(request.headers["Cookie"])
            if (request.url.toString() == screenshot) {
                respond(ByteReadChannel(png), HttpStatusCode.OK, headersOf("Content-Type", "image/png"))
            } else {
                assertEquals("https://f-droid.org/en/packages/org.fdroid.fdroid/", request.url.toString())
                respond(html, HttpStatusCode.OK, headersOf("Content-Type", "text/html"))
            }
        }) { followRedirects = false }
        try {
            val provider = StoreFdroidMediaProviderImpl(client, { online }, { clock })
            assertEquals(listOf(screenshot), provider.media(source, "en-US").screenshots)
            assertArrayEquals(png, provider.screenshot(source, screenshot))
            assertEquals(2, requests)
            assertArrayEquals(png, provider.screenshot(source, screenshot))
            assertEquals(2, requests)
            online = false
            clock += 24 * 60 * 60_000L
            assertEquals(listOf(screenshot), provider.media(source, "en-US").screenshots)
            assertArrayEquals(png, provider.screenshot(source, screenshot))
            assertTrue(provider.media(AppSource.FDroid("org.other.app"), "en-US").screenshots.isEmpty())
            assertNull(provider.screenshot(AppSource.FDroid("org.other.app"), screenshot))
            assertEquals(2, requests)
        } finally { client.close() }
    }

    @Test fun transientFailureKeepsStaleCacheAndDoesNotRetryImmediately() = runBlocking {
        var fail = false
        var requests = 0
        var clock = 0L
        val client = HttpClient(MockEngine {
            requests++
            if (fail) respond("", HttpStatusCode.ServiceUnavailable) else respond(html, HttpStatusCode.OK)
        }) { followRedirects = false }
        try {
            val provider = StoreFdroidMediaProviderImpl(client, { true }, { clock })
            assertEquals(listOf(screenshot), provider.media(source, "en").screenshots)
            fail = true
            clock += 24 * 60 * 60_000L
            assertEquals(listOf(screenshot), provider.media(source, "en").screenshots)
            assertEquals(listOf(screenshot), provider.media(source, "en").screenshots)
            assertEquals(2, requests)
        } finally { client.close() }
    }

    @Test fun redirectsAndExcessiveImagesDoNotBecomePreviews() = runBlocking {
        var requests = 0
        val client = HttpClient(MockEngine { request ->
            requests++
            when (request.url.toString()) {
                screenshot -> respond("", HttpStatusCode.Found, headersOf("Location", "https://unrelated.example.com/1.png"))
                screenshot.replace("01-latest", "oversize") -> respond(
                    ByteReadChannel(png), HttpStatusCode.OK,
                    headersOf("Content-Length" to listOf((IMAGE_LIMIT + 1).toString()), "Content-Type" to listOf("image/png")),
                )
                else -> error("Unexpected follow-up request")
            }
        }) { followRedirects = false }
        try {
            val provider = StoreFdroidMediaProviderImpl(client, { true })
            assertNull(provider.screenshot(source, screenshot))
            assertNull(provider.screenshot(source, screenshot.replace("01-latest", "oversize")))
            assertNull(provider.screenshot(source, "https://unrelated.example.com/a.png"))
            assertEquals(2, requests)
        } finally { client.close() }
    }

    @Test fun customRepositoryIndexAndFallbackAreSourceScoped() = runBlocking {
        val custom = AppSource.FDroid("org.app", "https://repo.example.com/repo")
        val url = "https://repo.example.com/repo/org.app/en-US/phoneScreenshots/1.png"
        val client = HttpClient(MockEngine { request ->
            assertEquals("https://repo.example.com/repo/index-v1.json", request.url.toString())
            respond("""{"apps":[{"packageName":"org.app","localized":{"en-US":{"phoneScreenshots":["1.png"]}}}]}""",
                HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
        }) { followRedirects = false }
        try {
            val provider = StoreFdroidMediaProviderImpl(client, { true })
            assertEquals(listOf(url), provider.media(custom, "en").screenshots)
            assertEquals(listOf(url), provider.fallbackScreenshots(custom, listOf(url, url, screenshot)))
        } finally { client.close() }
    }

    @Test fun metadataStreamRejectsMoreThanByteCap() {
        val stream = BoundedMediaInput(ByteArrayInputStream(ByteArray(12)), 8)
        val buffer = ByteArray(12)
        assertThrows(IOException::class.java) { stream.read(buffer) }
    }
}
