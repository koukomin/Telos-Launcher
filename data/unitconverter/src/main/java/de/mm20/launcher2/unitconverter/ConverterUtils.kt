package de.mm20.launcher2.unitconverter

import android.content.Context
import java.text.DecimalFormat
import kotlin.math.abs

internal object ConverterUtils {

    fun formatName(context: Context, unit: MeasureUnit, value: Double): String {
        return unit.formatName(context, value)
    }

    fun formatValue(context: Context, unit: MeasureUnit, value: Double): String =
        formatValue(value)

    /** Pure formatting (no Android types), so it is unit-testable. */
    internal fun formatValue(value: Double): String {
        // Zero must not fall into the scientific-notation branch
        // (abs(0.0) < 1e-3 would render it as "0E0").
        val pattern = if (value != 0.0 && (abs(value) > 1e5 || abs(value) < 1e-3)) {
            "#.###E0"
        } else {
            "#.###"
        }
        return DecimalFormat(pattern).format(value)
    }
}
