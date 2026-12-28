package de.mm20.launcher2.ui.camera

import org.junit.Assert.*
import org.junit.Test

class CameraProPolicyTest {
    @Test fun hidesIncompleteOrFixedControls() {
        assertFalse(usableProRanges(null, 800, 100, 1000))
        assertFalse(usableProRanges(100, 100, 100, 1000))
        assertFalse(usableProRanges(100, 800, 0, 1000))
        assertFalse(usableProRanges(100, 800, 30_000_000_000L, 60_000_000_000L))
        assertTrue(usableProRanges(100, 800, 100, 60_000_000_000L))
    }

    @Test fun excludesOffAndUnknownModes() {
        assertEquals(listOf(1, 4, 7), balancePresets(listOf(0, 1, 4, 7, 7, 99)).map { it.first })
        assertEquals(1, balancePresets(listOf(0, 1)).size)
    }
}
