package de.mm20.launcher2.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class DragSelectionTest {
    @Test fun stationaryHoldDoesNotStartRangeSelection() {
        for (movement in listOf(0f, 1f, 8f, Float.NaN)) check(!selectionDragStarted(movement, 8f))
        check(selectionDragStarted(9f, 8f))
    }

    @Test fun fastSwipesIncludeCrossedItemsInEitherDirection() {
        val keys = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "b", "c"), selectionRange(keys, "a", "c"))
        assertEquals(listOf("b", "c", "d"), selectionRange(keys, "d", "b"))
        assertEquals(emptyList<String>(), selectionRange(keys, "missing", "b"))
    }
}
