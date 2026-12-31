package de.mm20.launcher2.ui.calculator

import org.junit.Assert.assertEquals
import org.junit.Test

class CalculatorPowerToolsTest {

    @Test
    fun vatAddAndRemove_roundTripGreek24Percent() {
        val added = CalculatorPowerTools.addVat(100.0, 24.0)
        assertEquals(24.0, added.vatAmount, 0.001)
        assertEquals(124.0, added.gross, 0.001)

        val removed = CalculatorPowerTools.removeVat(124.0, 24.0)
        assertEquals(100.0, removed.net, 0.001)
        assertEquals(24.0, removed.vatAmount, 0.001)
    }

    @Test
    fun splitBill_computesTipAndPerPerson() {
        val split = CalculatorPowerTools.splitBill(100.0, 10.0, 4)
        assertEquals(10.0, split.tipAmount, 0.001)
        assertEquals(110.0, split.totalWithTip, 0.001)
        assertEquals(27.5, split.perPerson, 0.001)
    }

    @Test
    fun formatProgrammerBases_formatsHexDecOctBin() {
        val bases = CalculatorPowerTools.formatProgrammerBases(255L)
        assertEquals("FF", bases.hex)
        assertEquals("255", bases.dec)
        assertEquals("377", bases.oct)
        assertEquals("11111111", bases.bin)
    }
}
