package de.mm20.launcher2.ui.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorKeyboardTest {
    @Test
    fun physicalKeysUseCalculatorTokens() {
        assertEquals("−", calculatorHardwareToken('-'.code))
        assertEquals("×", calculatorHardwareToken('*'.code))
        assertEquals("÷", calculatorHardwareToken('/'.code))
        assertEquals(".", calculatorHardwareToken(','.code))
        assertEquals("e", calculatorHardwareToken('e'.code))
        assertEquals("E", calculatorHardwareToken('E'.code))
        assertEquals("π", calculatorHardwareToken('π'.code))
        assertNull(calculatorHardwareToken('@'.code))
    }
}
