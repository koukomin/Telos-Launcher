package de.mm20.launcher2.ui.component

import org.junit.Assert.*
import org.junit.Test

class CompactActionsTest {
    @Test fun reserveTitleAndKeepButtonsReachable() {
        assertTrue(needsCompactActions(320, 1f, 6))
        assertTrue(needsCompactActions(520, 2f, 6))
        assertFalse(needsCompactActions(520, 1f, 6))
        assertFalse(needsCompactActions(840, 2f, 6))
    }
}
