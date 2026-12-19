package de.mm20.launcher2.ui.webapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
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
}
