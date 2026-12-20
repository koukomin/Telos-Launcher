package de.mm20.launcher2.ui.webapp

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Protocol
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebAppPageWatchTest {
    @Test fun onlyHttpsWithoutCredentialsIsAccepted() {
        assertEquals("https://example.com/news", WebAppPageWatch.target("https://example.com/news#top").toString())
        assertNull(WebAppPageWatch.target("ftp://example.com/news"))
        assertNull(WebAppPageWatch.target("https://user:pass@example.com/news"))
        assertNull(WebAppPageWatch.target("file:///etc/hosts"))
        assertNull(WebAppPageWatch.target("https://example.com/" + "x".repeat(2048)))
    }
    @Test fun baselineIgnoresOversizedEmptyAndNonPageResponses() {
        fun digest(content: String, type: String = "text/html") =
            content.toResponseBody(type.toMediaType()).use(::pageWatchDigest)
        val first = requireNotNull(digest("<h1>News</h1>"))
        assertEquals(first, digest("<h1>News</h1>"))
        assertNotEquals(first, digest("<h1>New story</h1>"))
        assertNull(digest(""))
        assertNull(digest("x".repeat(512 * 1024 + 1)))
        assertNull(digest("data", "application/octet-stream"))
    }

    @Test fun watchesUseOnlyTheBestAvailableValidator() {
        val url = "https://example.com/news".toHttpUrl()
        val modified = "Wed, 16 Dec 2026 12:00:00 GMT"
        assertNull(pageWatchRequest(url, null).header("If-None-Match"))
        assertNull(pageWatchRequest(url, PageWatchBaseline("old-digest")).header("If-Modified-Since"))

        val request = pageWatchRequest(url, PageWatchBaseline("digest", "W/\"v1\"", modified))
        assertEquals("W/\"v1\"", request.header("If-None-Match"))
        assertNull(request.header("If-Modified-Since"))

        val dateRequest = pageWatchRequest(url, PageWatchBaseline("digest", "*", modified))
        assertNull(dateRequest.header("If-None-Match"))
        assertEquals(modified, dateRequest.header("If-Modified-Since"))
    }

    @Test fun onlyAFullPageResponseReplacesTheBaseline() {
        val request = pageWatchRequest("https://example.com/news".toHttpUrl(), PageWatchBaseline("old"))
        fun response(code: Int, text: String, etag: String? = null) = Response.Builder()
            .request(request).protocol(Protocol.HTTP_1_1).message("Test").code(code)
            .body(text.toResponseBody("text/html".toMediaType()))
            .apply { etag?.let { header("ETag", it) } }
            .build()
            .use(Response::pageWatchBaseline)

        val first = requireNotNull(response(200, "page", "\"v1\""))
        assertEquals("\"v1\"", first.etag)
        assertNull(response(304, ""))
        assertNull(response(206, "incomplete"))
        val next = requireNotNull(response(200, "page"))
        assertEquals(first.digest, next.digest)
        assertNull(next.etag)
    }
}
