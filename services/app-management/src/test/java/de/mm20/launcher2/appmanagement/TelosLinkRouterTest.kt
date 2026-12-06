package de.mm20.launcher2.appmanagement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosLinkRouterTest {

    @Test
    fun testUrlSanitizationStripsTrackingParams() {
        val input = "https://example.com/product?id=42&utm_source=newsletter&utm_medium=email&fbclid=abcdef12345"
        val expected = "https://example.com/product?id=42"
        val result = TelosUrlSanitizer.sanitizeUrl(input)
        assertEquals(expected, result)
    }

    @Test
    fun testUrlSanitizationPreservesQueryParams() {
        val input = "https://example.com/search?q=telos+launcher&sort=newest"
        val result = TelosUrlSanitizer.sanitizeUrl(input)
        assertEquals(input, result)
    }

    @Test
    fun testKnownBrowserSetDeduplication() {
        val initial = setOf("com.android.chrome", "org.mozilla.firefox")
        val discovered = setOf("com.android.chrome", "org.torproject.torbrowser")
        val combined = initial + discovered
        assertEquals(3, combined.size)
        assertTrue(combined.contains("com.android.chrome"))
        assertTrue(combined.contains("org.mozilla.firefox"))
        assertTrue(combined.contains("org.torproject.torbrowser"))
    }
}
