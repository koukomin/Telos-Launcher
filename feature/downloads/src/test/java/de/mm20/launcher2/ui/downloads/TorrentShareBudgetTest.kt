package de.mm20.launcher2.ui.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TorrentShareBudgetTest {
    @Test
    fun rejectedCopiesStillConsumeTheSharedBudget() {
        val budget = TorrentShareBudget(12)
        budget.consume(8)
        assertEquals(4L, budget.remaining)
        assertThrows(java.io.IOException::class.java) { budget.consume(5) }
        assertEquals(0L, budget.remaining)
    }

    @Test
    fun exactSizeIsAcceptedButExtraByteIsRejected() {
        val budget = TorrentShareBudget(8)
        budget.consume(8)
        assertEquals(0L, budget.remaining)
        assertThrows(java.io.IOException::class.java) { budget.consume(1) }
    }
}
