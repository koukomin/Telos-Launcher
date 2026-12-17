package de.mm20.launcher2.ui.performance

import org.junit.Assert.*
import org.junit.Test

class ScrollFramePolicyTest {
    private val policy = ScrollFramePolicy(windowSize = 10)
    private val budget60Hz = 16_666_667L

    private fun window(late: Int, deadline: Long = budget60Hz): ScrollFramePolicy.Window {
        var result: ScrollFramePolicy.Window? = null
        repeat(10) { index ->
            result = policy.record(if (index < late) deadline + 1 else deadline, deadline)
        }
        return requireNotNull(result)
    }

    @Test fun sustainedSlowWindowsReduceEffectsAndRecoveryRequiresFourGoodWindows() {
        assertFalse(window(4).reduced)
        assertTrue(window(4).reduced)
        repeat(3) { assertTrue(window(1).reduced) }
        assertFalse(window(1).reduced)
    }

    @Test fun isolatedSlowFramesAndMixedWindowsDoNotTriggerReduction() {
        repeat(4) {
            assertFalse(window(4).reduced)
            assertFalse(window(2).reduced)
        }
    }

    @Test fun refreshDeadlineAndInvalidValuesAreRespected() {
        assertNull(policy.record(-1, budget60Hz))
        assertNull(policy.record(1, 0))
        val fastDisplayBudget = 8_333_333L
        assertEquals(4, window(4, fastDisplayBudget).lateFrames)
        assertTrue(window(4, fastDisplayBudget).reduced)
        policy.reset()
        assertFalse(window(0).reduced)
    }

    @Test fun percentileAndLostReportsAreShownWithoutDrivingAdaptation() {
        val exact = ScrollFramePolicy(60)
        var result: ScrollFramePolicy.Window? = null
        repeat(60) { result = exact.record((it + 1).toLong(), 10) }
        assertEquals(57L, requireNotNull(result).percentile95Nanos)
        val incomplete = ScrollFramePolicy(10)
        repeat(2) {
            incomplete.noteDropped(3)
            repeat(10) { result = incomplete.record(20, 10) }
            assertEquals(3, requireNotNull(result).droppedReports)
            assertFalse(requireNotNull(result).reduced)
        }
        repeat(20) { result = incomplete.record(20, 10) }
        assertTrue(requireNotNull(result).reduced)
    }
}
