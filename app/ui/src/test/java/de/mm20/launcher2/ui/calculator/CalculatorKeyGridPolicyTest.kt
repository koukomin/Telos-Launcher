package de.mm20.launcher2.ui.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorKeyGridPolicyTest {
    @Test
    fun compactWindowKeepsLargeLabelsAndTouchTargets() {
        val grid = calculatorKeyGridSize(240f, 180f, 5, 7, widestLabelDp = 90f, tallestLabelDp = 70f)
        assertTrue(grid.widthDp > 240f)
        assertTrue(grid.rowHeightDp * 7 > 180f)
        assertTrue(grid.widthDp / 5 - 8f >= 90f)
        assertTrue(grid.rowHeightDp - 8f >= 70f)
        assertTrue(grid.widthDp / 5 - 4f >= 48f)
        assertTrue(grid.rowHeightDp - 4f >= 48f)
    }

    @Test
    fun roomyWindowUsesAvailableSpaceWithoutScrolling() {
        val grid = calculatorKeyGridSize(400f, 500f, 4, 5, widestLabelDp = 35f, tallestLabelDp = 40f)
        assertEquals(400f, grid.widthDp, 0f)
        assertEquals(100f, grid.rowHeightDp, 0f)
    }
}
