package de.mm20.launcher2.ui.calculator

import kotlin.math.abs

data class GreekVatBreakdown(
    val net: Double,
    val vatAmount: Double,
    val gross: Double,
)

data class BillSplitResult(
    val tipAmount: Double,
    val totalWithTip: Double,
    val perPerson: Double,
)

data class ProgrammerBases(
    val hex: String,
    val dec: String,
    val oct: String,
    val bin: String,
)

/**
 * 2026 Power Tools for Telos Calculator:
 * - Greek VAT (ΦΠΑ 24% / 13% / 6%) add & remove
 * - Tip & Bill Splitter
 * - Percentage Discount calculator
 * - Programmer Mode (HEX / DEC / OCT / BIN)
 * - Days between dates
 */
object CalculatorPowerTools {

    fun addVat(netAmount: Double, ratePercent: Double = 24.0): GreekVatBreakdown {
        val vat = netAmount * (ratePercent / 100.0)
        return GreekVatBreakdown(net = netAmount, vatAmount = vat, gross = netAmount + vat)
    }

    fun removeVat(grossAmount: Double, ratePercent: Double = 24.0): GreekVatBreakdown {
        val divisor = 1.0 + (ratePercent / 100.0)
        val net = if (divisor > 0.0) grossAmount / divisor else grossAmount
        return GreekVatBreakdown(net = net, vatAmount = grossAmount - net, gross = grossAmount)
    }

    fun splitBill(billAmount: Double, tipPercent: Double, people: Int): BillSplitResult {
        val count = people.coerceAtLeast(1)
        val tip = billAmount * (tipPercent.coerceAtLeast(0.0) / 100.0)
        val total = billAmount + tip
        return BillSplitResult(tipAmount = tip, totalWithTip = total, perPerson = total / count)
    }

    fun applyDiscount(originalPrice: Double, discountPercent: Double): Pair<Double, Double> {
        val saved = originalPrice * (discountPercent.coerceIn(0.0, 100.0) / 100.0)
        return (originalPrice - saved) to saved
    }

    fun formatProgrammerBases(value: Long): ProgrammerBases = ProgrammerBases(
        hex = java.lang.Long.toHexString(value).uppercase(),
        dec = value.toString(),
        oct = java.lang.Long.toOctalString(value),
        bin = java.lang.Long.toBinaryString(value),
    )

    fun daysBetween(startEpochDay: Long, endEpochDay: Long): Long = abs(endEpochDay - startEpochDay)
}
