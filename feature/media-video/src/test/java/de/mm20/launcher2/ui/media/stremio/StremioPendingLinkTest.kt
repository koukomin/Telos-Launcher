package de.mm20.launcher2.ui.media.stremio

import de.mm20.launcher2.comms.stremio.StremioDeepLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StremioPendingLinkTest {
    @Test fun requestsWaitForTheNotice() {
        assertNull(stremioPendingLink(false, "stremio:///detail/movie/tt123", null, null))
        assertNull(stremioPendingLink(false, "https://example.test/manifest.json", null, null))
        assertNull(stremioPendingLink(false, null, "movie", "tt123"))
    }

    @Test fun acceptedRequestsRetainTheirOriginalTargetAndPrecedence() {
        assertEquals(StremioDeepLink.Detail("movie", "tt123"),
            stremioPendingLink(true, "stremio:///detail/movie/tt123", null, null))
        assertEquals(StremioDeepLink.Detail("series", "tt456"),
            stremioPendingLink(true, "https://example.test/manifest.json", " series ", " tt456 "))
        assertEquals(StremioDeepLink.AddonInstall("https://example.test/manifest.json"),
            stremioPendingLink(true, "https://example.test/manifest.json", null, null))
        assertEquals(StremioDeepLink.AddonInstall("invalid-input"),
            stremioPendingLink(true, " invalid-input ", null, null))
        assertNull(stremioPendingLink(true, null, null, null))
    }
}
