package de.mm20.launcher2.network.nextdns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextDnsAutoExtractorTest {

    @Test
    fun extractsValidApiKeyFromDomText() {
        val sample = "API Key: a1b2c3d4e5f60718293a4b5c6d7e8f9012345678 Copy"
        assertEquals("a1b2c3d4e5f60718293a4b5c6d7e8f9012345678", NextDnsAutoExtractor.extractApiKey(sample))
        assertNull(NextDnsAutoExtractor.extractApiKey("no key here 12345"))
    }

    @Test
    fun extractsProfileIdFromNextDnsUrls() {
        assertEquals("a1b2c3", NextDnsAutoExtractor.extractProfileIdFromUrl("https://my.nextdns.io/a1b2c3/setup"))
        assertNull(NextDnsAutoExtractor.extractProfileIdFromUrl("https://my.nextdns.io/account"))
        assertNull(NextDnsAutoExtractor.extractProfileIdFromUrl("https://my.nextdns.io/login"))
        assertNull(NextDnsAutoExtractor.extractProfileIdFromUrl("https://example.com/a1b2c3"))
    }

    @Test
    fun restrictsWebViewNavigationToNextDnsHttpsHosts() {
        assertTrue(NextDnsAutoExtractor.isAllowedNextDnsHost("https://my.nextdns.io/account"))
        assertTrue(NextDnsAutoExtractor.isAllowedNextDnsHost("https://api.nextdns.io/profiles"))
        assertFalse(NextDnsAutoExtractor.isAllowedNextDnsHost("ht" + "tp://my.nextdns.io/account"))
        assertFalse(NextDnsAutoExtractor.isAllowedNextDnsHost("https://evil.example.com/nextdns"))
    }
}
