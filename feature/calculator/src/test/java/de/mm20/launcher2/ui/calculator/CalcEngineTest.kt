package de.mm20.launcher2.ui.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcEngineTest {

    private fun calc(expression: String, degrees: Boolean = true) = CalcEngine.evaluate(expression, degrees)

    @Test
    fun `operator precedence and brackets`() {
        assertEquals(14.0, calc("2+3×4"), 1e-9)
        assertEquals(9.0, calc("(1+2)×3"), 1e-9)
        assertEquals(2.5, calc("10÷4"), 1e-9)
        assertEquals(5.0, calc("(2+3"), 1e-9)
    }

    @Test
    fun `powers, factorial and roots`() {
        assertEquals(1024.0, calc("2^10"), 1e-9)
        assertEquals(-4.0, calc("-2^2"), 1e-9)
        assertEquals(0.5, calc("2^-1"), 1e-9)
        assertEquals(120.0, calc("5!"), 1e-9)
        assertEquals(4.0, calc("√16"), 1e-9)
        assertEquals(4.0, calc("√(16)"), 1e-9)
    }

    @Test
    fun `percent works like on a pocket calculator`() {
        assertEquals(220.0, calc("200+10%"), 1e-9)
        assertEquals(180.0, calc("200−10%"), 1e-9)
        assertEquals(0.5, calc("50%"), 1e-9)
    }

    @Test
    fun `functions and constants`() {
        assertEquals(0.5, calc("sin(30)"), 1e-9)
        assertEquals(30.0, calc("asin(0.5)"), 1e-9)
        assertEquals(0.5, calc("sin(${Math.PI}/6)", degrees = false), 1e-9)
        assertEquals(1.0, calc("ln(e)"), 1e-9)
        assertEquals(3.0, calc("log(1000)"), 1e-9)
        assertEquals(3.0, calc("log2(8)"), 1e-9)
        assertEquals(2 * Math.PI, calc("2π"), 1e-9)
        assertEquals(15.0, calc("3(4+1)"), 1e-9)
    }

    @Test
    fun `vat arithmetic`() {
        assertEquals(124.0, calc("100×1.24"), 1e-9)
        assertEquals(100.0, calc("124÷1.24"), 1e-9)
    }

    @Test
    fun `invalid input is rejected`() {
        assertNull(CalcEngine.evaluateOrNull("2+", true))
        assertNull(CalcEngine.evaluateOrNull("", true))
        assertNull(CalcEngine.evaluateOrNull("abc(3)", true))
        assertNull(CalcEngine.evaluateOrNull("1/0", true))
        assertNull(CalcEngine.evaluateOrNull("(-1)!", true))
    }

    @Test
    fun `results have no floating point noise`() {
        assertEquals("0.3", CalcEngine.format(0.1 + 0.2))
        assertEquals("0.333333333333", CalcEngine.format(1.0 / 3))
        assertEquals("1E20", CalcEngine.format(1e20))
        assertEquals("-2.5E30", CalcEngine.format(-2.5e30))
        assertEquals("1000", CalcEngine.format(1000.0))
    }

    @Test
    fun `tan is undefined at odd quarter turns`() {
        assertNull(CalcEngine.evaluateOrNull("tan(90)", true))
        assertNull(CalcEngine.evaluateOrNull("tan(270)", true))
        assertEquals(1.0, calc("tan(45)"), 1e-9)
        assertEquals(0.0, calc("tan(180)"), 1e-9)
    }

    @Test
    fun `deep nesting and long input are rejected instead of crashing`() {
        assertNull(CalcEngine.evaluateOrNull("(".repeat(500) + "1" + ")".repeat(500), true))
        assertNull(CalcEngine.evaluateOrNull("-".repeat(500) + "1", true))
        assertNull(CalcEngine.evaluateOrNull("1+".repeat(400) + "1", true))
        assertEquals(3.0, calc("((1+2))"), 1e-9)
    }

    @Test
    fun `nested function operands cannot bypass depth bounds`() {
        assertNull(CalcEngine.evaluateOrNull("√".repeat(100) + "1", true))
        assertNull(CalcEngine.evaluateOrNull(" ".repeat(4097) + "1", true))
        assertEquals(2.0, calc("√√16"), 1e-9)
    }

    @Test
    fun `invalid intermediate arithmetic is not hidden by exponent zero`() {
        assertNull(CalcEngine.evaluateOrNull("(1/0)^0", true))
        assertNull(CalcEngine.evaluateOrNull("sqrt(-1)^0", true))
        assertNull(CalcEngine.evaluateOrNull("(1E308×10)^0", true))
        assertEquals(1.0, calc("(5-5)^0"), 1e-9)
    }

    @Test
    fun `small real trigonometric results and near-quarter angles remain valid`() {
        assertTrue(calc("sin(1E-14)") > 0)
        assertTrue(calc("tan(1E-14)") > 0)
        assertTrue(calc("tan(89.9999999999999)").isFinite())
        assertNull(CalcEngine.evaluateOrNull("tan(270)", true))
        assertNull(CalcEngine.evaluateOrNull("tan(π/2)", false))
        assertEquals(3.0, calc("LOG2(8)"), 1e-9)
    }

    @Test
    fun `trigonometry has no residue at multiples of the half turn`() {
        assertEquals("0", CalcEngine.format(CalcEngine.evaluate("sin(180)", true)))
        assertEquals("0", CalcEngine.format(CalcEngine.evaluate("cos(90)", true)))
        assertEquals("0", CalcEngine.format(CalcEngine.evaluate("sin(π)", false)))
    }
}
