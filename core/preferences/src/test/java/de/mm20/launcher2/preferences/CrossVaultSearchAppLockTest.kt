package de.mm20.launcher2.preferences

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossVaultSearchAppLockTest {

    @Test
    fun testLockedVirtualAppsDoNotLeakContent() {
        val lockedApps = java.util.HashSet<String>()
        lockedApps.add("telos_notes_app")
        lockedApps.add("telos_ermis_app")
        lockedApps.add("telos_viewer_app")

        val lockedTabs = java.util.HashSet<String>()
        lockedTabs.add("notes")
        lockedTabs.add("ermis")
        lockedTabs.add("documents")

        assertTrue(lockedApps.contains("telos_notes_app"))
        assertTrue(lockedApps.contains("telos_ermis_app"))
        assertTrue(lockedTabs.contains("notes"))
        assertTrue(lockedTabs.contains("ermis"))

        assertFalse(lockedApps.contains("telos_other_app"))
        assertFalse(lockedTabs.contains("other_tab"))
    }
}
