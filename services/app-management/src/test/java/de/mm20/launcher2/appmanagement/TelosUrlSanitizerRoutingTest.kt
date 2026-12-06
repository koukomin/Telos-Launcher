package de.mm20.launcher2.appmanagement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelosUrlSanitizerRoutingTest {
    @Test
    fun rejectsNonWebAndCredentialBearingUrls() {
        assertNull(TelosUrlSanitizer.webUrl("intent://example.com"))
        assertNull(TelosUrlSanitizer.webUrl("https://user@example.com"))
        assertNull(TelosUrlSanitizer.webUrl("https:example.com"))
    }

    @Test
    fun preservesEscapedPathAndQueryWhenStrippingTrackers() {
        assertEquals(
            "https://example.com/a%2Fb?sig=a%2Bb%26c#part%20one",
            TelosUrlSanitizer.webUrl("HTTPS://example.com/a%2Fb?%75tm_source=x&sig=a%2Bb%26c#part%20one"),
        )
    }
}
