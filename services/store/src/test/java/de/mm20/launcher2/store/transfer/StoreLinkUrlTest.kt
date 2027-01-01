package de.mm20.launcher2.store.transfer

import de.mm20.launcher2.store.parser.StoreUrlParser
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class StoreLinkUrlTest {
    @Test fun onlyHttpsWithHostAndNoCredentials() {
        assertTrue(StoreUrlParser.isHttpsSource("https://example.org/app.apk"))
        assertTrue(StoreUrlParser.isHttpsSource("HTTPS://example.org/project"))
        assertFalse(StoreUrlParser.isHttpsSource(java.net.URI("http", "example.org", "/app.apk", null).toString()))
        assertFalse(StoreUrlParser.isHttpsSource("https://example.org@wrong.example/app.apk"))
        assertFalse(StoreUrlParser.isHttpsSource("https:///app.apk"))
        assertFalse(StoreUrlParser.isHttpsSource("file:///app.apk"))
        assertFalse(StoreUrlParser.isHttpsSource("https://example.org/%ZZ"))
    }

    @Test fun validatesProspectivePayloadWithoutRepositoryOrNetwork() {
        val good = JSONObject().put("url", "https://github.com/example/app").put("id", "org.example.app")
        val bad = JSONObject().put("url", java.net.URI("http", "example.org", "/app.apk", null).toString())
        val preview = StoreLinkImport.preview(JSONArray().put(good).put(bad).toString(), true)!!
        assertEquals(1, preview.apps.size)
        assertEquals(1, preview.unsupported)
        assertEquals("org.example.app", preview.apps.single().packageName)
        assertEquals(false, preview.apps.single().options.autoUpdate)
        assertNull(StoreLinkImport.preview(bad.toString(), false))
        assertNull(StoreLinkImport.preview("not-json", false))
        assertNull(StoreLinkImport.preview("x".repeat(65 * 1024), false))
        assertNull(StoreLinkImport.preview(JSONArray(List(101) { good }).toString(), true))
    }

    @Test fun repositoryPathsCannotSmuggleExtraSegments() {
        val good = StoreUrlParser.parse("https://github.com/example/app/releases")!!
        assertEquals("https://github.com/example/app", StoreUrlParser.toUrl(good.source))
        assertNull(StoreUrlParser.parse("https://github.com/example%2Fother/app"))
        assertNull(StoreUrlParser.parse("https://github.com/example/%2e%2e"))
    }
}
