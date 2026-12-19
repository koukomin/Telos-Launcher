package de.mm20.launcher2.ui.webapp

import de.mm20.launcher2.search.WebReader
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAppEmbeddedPolicyTest {
    @Test fun protectedReadersNeverKeepEmbeddedViewsEvenWhenTheShortcutIsUnlocked() {
        for (reader in WebReader.entries) {
            assertFalse(canKeepEmbeddedWebApp(reader.id, true, true, false, true))
            assertFalse(canKeepEmbeddedWebApp(reader.id, false, true, false, false))
        }
        assertFalse(canKeepEmbeddedWebApp("telos-reader:other", true, true, false, true))
    }

    @Test fun onlyTheOriginalAuthenticatedShortcutCanKeepALockedView() {
        assertTrue(canKeepEmbeddedWebApp(null, true, false, true, true))
        assertFalse(canKeepEmbeddedWebApp(null, true, false, true, false))
        assertFalse(canKeepEmbeddedWebApp(null, false, true, true, true))
    }

    @Test fun swipedShortcutsMustStillBeVisibleAndEmbedded() {
        assertTrue(canKeepEmbeddedWebApp(null, false, true, false, false))
        assertFalse(canKeepEmbeddedWebApp(null, false, false, false, false))
        assertFalse(canKeepEmbeddedWebApp("org.browser", false, true, false, false))
        // A normal browser shortcut can still use its documented initial WebView fallback.
        assertTrue(canKeepEmbeddedWebApp("org.browser", true, false, false, false))
    }
}
