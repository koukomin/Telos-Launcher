package de.mm20.launcher2.unitconverter

import java.text.DecimalFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConverterUtilsTest {
    @Test fun zeroIsNotRenderedInScientificNotation() {
        assertEquals(DecimalFormat("#.###").format(0.0), ConverterUtils.formatValue(0.0))
        assertFalse(ConverterUtils.formatValue(0.0).contains('E'))
    }

    @Test fun ordinaryValuesUsePlainPattern() {
        assertEquals(DecimalFormat("#.###").format(12.5), ConverterUtils.formatValue(12.5))
    }

    @Test fun extremeValuesUseScientificNotation() {
        assertTrue(ConverterUtils.formatValue(123456.0).contains('E'))
        assertTrue(ConverterUtils.formatValue(0.0001).contains('E'))
    }
}
