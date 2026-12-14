package de.mm20.launcher2.ui.media.docs

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerLockAccessTest {
    @Test
    fun `app and selected tab use one authentication`() {
        val locks = setOf("view_photos", "view_documents")
        val apps = setOf("view")
        val initial = ViewerUnlocks()
        assertTrue(viewerNeedsUnlock(apps, locks, "view_photos", initial))
        val photos = initial.authorize("view_photos")
        assertFalse(viewerNeedsUnlock(apps, locks, "view_photos", photos))
        assertTrue(viewerNeedsUnlock(apps, locks, "view_documents", photos))
        assertFalse(viewerNeedsUnlock(apps, locks, "view_documents", photos.authorize("view_documents")))
    }

    @Test
    fun `unlocked apps still require their protected tabs`() {
        val tabs = setOf("view_documents")
        assertFalse(viewerNeedsUnlock(emptySet(), tabs, "view_photos", ViewerUnlocks()))
        assertTrue(viewerNeedsUnlock(emptySet(), tabs, "view_documents", ViewerUnlocks()))
    }

    @Test
    fun `a new session requires authentication again`() {
        val apps = setOf("view")
        val previous = ViewerUnlocks().authorize("view_photos")
        assertFalse(viewerNeedsUnlock(apps, emptySet(), "view_photos", previous))
        assertTrue(viewerNeedsUnlock(apps, emptySet(), "view_photos", ViewerUnlocks()))
    }
}
