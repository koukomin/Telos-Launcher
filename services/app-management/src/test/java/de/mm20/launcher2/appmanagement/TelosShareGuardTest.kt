package de.mm20.launcher2.appmanagement

import org.junit.Assert.assertEquals
import org.junit.Test

class TelosShareGuardTest {

    @Test
    fun testUrlSanitizerStripsTrackingParams() {
        val expected = "https://example.com/item?id=123"
        val result = TelosUrlSanitizer.sanitizeUrl("https://example.com/item?id=123&utm_source=twitter&fbclid=XYZ987")
        assertEquals(expected, result)
    }

    @Test
    fun testUrlSanitizerPreservesCleanUrl() {
        val input = "https://example.com/article/100"
        val result = TelosUrlSanitizer.sanitizeUrl(input)
        assertEquals(input, result)
    }
}
