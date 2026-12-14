package de.mm20.launcher2.ui.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VatPrefillTest {
    @Test
    fun evaluatedZeroDoesNotFallBackToPartOfExpression() {
        val expression = "1−1"
        assertNull(pickVatAmount(CalcEngine.evaluateOrNull(expression, true), expression))
    }

    @Test
    fun prefillRoundsDecimalHalfCentsUp() {
        assertEquals("2.68", pickVatAmount(2.675, "2.675"))
        assertEquals("-1.01", pickVatAmount(-1.005, "−1.005"))
        assertEquals("10", pickVatAmount(null, "9,995+"))
    }

    @Test
    fun incompleteExpressionStillUsesLastTypedNumber() {
        assertEquals("25", pickVatAmount(null, "100−25+"))
        assertEquals("-25", pickVatAmount(null, "−25+"))
        assertEquals("-25", pickVatAmount(null, "100×−25+"))
        assertEquals("0.03", pickVatAmount(null, "3E-2+"))
        assertEquals("0.01", pickVatAmount(null, "1E−2+"))
        assertEquals("-30", pickVatAmount(null, "−3E1+"))
        assertNull(pickVatAmount(null, "0+"))
    }
}
