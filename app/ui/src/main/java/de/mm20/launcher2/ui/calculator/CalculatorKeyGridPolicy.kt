package de.mm20.launcher2.ui.calculator

internal data class CalculatorKeyGridSize(val widthDp: Float, val rowHeightDp: Float)

/** INVARIANT: label size and 48dp touch targets are kept even when the grid must scroll. */
internal fun calculatorKeyGridSize(
    availableWidthDp: Float,
    availableHeightDp: Float,
    columns: Int,
    rows: Int,
    widestLabelDp: Float,
    tallestLabelDp: Float,
): CalculatorKeyGridSize {
    val cellWidth = maxOf(52f, widestLabelDp + 12f, availableWidthDp / columns)
    val rowHeight = maxOf(52f, tallestLabelDp + 12f, availableHeightDp / rows)
    return CalculatorKeyGridSize(widthDp = cellWidth * columns, rowHeightDp = rowHeight)
}
