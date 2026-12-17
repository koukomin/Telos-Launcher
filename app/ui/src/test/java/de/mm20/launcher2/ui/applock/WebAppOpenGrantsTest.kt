package de.mm20.launcher2.ui.applock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class WebAppOpenGrantsTest {
    @Test fun grantIsBoundToOneShortcutAndCanBeUsedOnlyOnce() {
        val token = WebAppOpenGrants.issue("webapp://one")
        assertFalse(WebAppOpenGrants.consume("webapp://other", token))
        assertFalse(WebAppOpenGrants.consume("webapp://one", "wrong"))
        assertTrue(WebAppOpenGrants.consume("webapp://one", token))
        assertFalse(WebAppOpenGrants.consume("webapp://one", token))
    }

    @Test fun lockedShortcutRequiresAuthenticationUntilGrantedOrRestored() {
        val key = "webapp://protected"
        val locked = setOf(key)
        assertEquals(WebAppAccess.NeedsAuthentication, WebAppOpenGrants.access(key, locked, null, null))
        assertEquals(WebAppAccess.NeedsAuthentication, WebAppOpenGrants.access(key, locked, "another", null))
        val token = WebAppOpenGrants.issue(key)
        assertEquals(WebAppAccess.Authenticated, WebAppOpenGrants.access(key, locked, null, token))
        assertEquals(WebAppAccess.NeedsAuthentication, WebAppOpenGrants.access(key, locked, null, token))
        assertEquals(WebAppAccess.Authenticated, WebAppOpenGrants.access(key, locked, key, null))
        assertEquals(WebAppAccess.Unlocked, WebAppOpenGrants.access(key, emptySet(), null, null))
        assertEquals(WebAppAccess.Unlocked, WebAppOpenGrants.access(null, locked, null, null))
    }
}
