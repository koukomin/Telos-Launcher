package de.mm20.launcher2.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CalculatorExpressionCompatibilityTest {
    @Test
    fun documentedArithmeticAndScientificExpressionsRemainAvailable() {
        val examples = mapOf(
            "12*7" to 84.0,
            "(2+3)^2" to 25.0,
            "sqrt(81)" to 9.0,
            "sin(pi/2)" to 1.0,
            "log(10,100)" to 2.0,
            "log(10,log(2,1024))" to 1.0,
            "5!" to 120.0,
            "(2+3)!" to 120.0,
            "((1+2))!" to 6.0,
            "3!!" to 720.0,
            "2>1" to 1.0,
            "1>2" to 0.0,
            "5!=4" to 1.0,
            "5!=5" to 0.0,
            "if(5!=4,10,20)" to 10.0,
            "max(1,2,3)" to 3.0,
        )
        examples.forEach { (input, expected) ->
            val value = CalculatorExpression.evaluate(input)
            assertNotNull("$input -> ${CalculatorExpression.rewrite(input)}", value)
            assertEquals(input, expected, value!!, 1e-9)
        }
    }
}
