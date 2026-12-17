package de.mm20.launcher2.ui.comms

import org.junit.Assert.*
import org.junit.Test

class HistoryPagingPolicyTest {
    @Test fun eitherMessageStoreCanHaveOlderEntries() {
        assertFalse(hasOlderMessages(0, 0, 0))
        assertFalse(hasOlderMessages(499, 199, 1))
        assertTrue(hasOlderMessages(500, 0, 1))
        assertTrue(hasOlderMessages(0, 200, 1))
        assertFalse(hasOlderMessages(999, 399, 2))
        assertTrue(hasOlderMessages(1000, 0, 2))
    }

    @Test fun largePageCountsNeverOverflow() {
        assertEquals(Int.MAX_VALUE, historyPageLimit(500, Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, nextHistoryPage(Int.MAX_VALUE))
    }

    @Test fun matchNavigationWrapsAndHandlesMissingSelection() {
        assertEquals(2, nextMatchIndex(0, 3, -1))
        assertEquals(0, nextMatchIndex(2, 3, 1))
        assertEquals(0, nextMatchIndex(-1, 3, 1))
        assertEquals(2, nextMatchIndex(-1, 3, -1))
    }
}
