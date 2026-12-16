package de.mm20.launcher2.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedActionOrderTest {
    @Test fun legacyPinsFollowAvailableActionOrder() {
        assertEquals(listOf("b", "a"), PinnedActionOrder.resolve(setOf("a", "b"), emptyList(), listOf("b", "a", "c")))
    }

    @Test fun unavailablePinsSurviveReorderingAndReturnInTheirPlace() {
        val available = listOf("a", "c")
        val order = PinnedActionOrder.resolve(setOf("a", "b", "c"), listOf("a", "b", "c"), available)
        val moved = PinnedActionOrder.move(order, available, "c", -1)
        assertEquals(listOf("c", "b", "a"), moved)
        assertEquals(listOf("c", "b", "a"), PinnedActionOrder.resolve(setOf("a", "b", "c"), moved, listOf("a", "b", "c")))
    }

    @Test fun malformedOrStaleOrderDoesNotDuplicateOrRestoreUnpinnedActions() {
        assertEquals(listOf("a", "b"), PinnedActionOrder.resolve(setOf("a", "b"), listOf("a", "a", "removed"), listOf("b", "a")))
    }

    @Test fun movingPastAnEndOrAnUnknownActionDoesNothing() {
        val order = listOf("a", "b")
        assertEquals(order, PinnedActionOrder.move(order, order, "a", -1))
        assertEquals(order, PinnedActionOrder.move(order, order, "missing", 1))
    }
}
