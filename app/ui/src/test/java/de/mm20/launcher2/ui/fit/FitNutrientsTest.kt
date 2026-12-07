package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitNutrientsTest {
    @Test
    fun scalesOpenFoodFactsGramsToDisplayUnits() {
        val n = Nutriments(vitaminC100g = 0.09f, calcium100g = 1.2f, vitaminA100g = 0.0009f)
        val amounts = NutrientAmounts.fromOff(n, 50)
        assertEquals(45f, amounts.vitaminCMg, 0.1f)
        assertEquals(600f, amounts.calciumMg, 0.1f)
        assertEquals(450f, amounts.vitaminAUg, 1f)
        val sum = amounts + amounts
        assertEquals(90f, sum.vitaminCMg, 0.1f)
        assertTrue(NutrientTargets.amount(sum, "vc") >= NutrientTargets.adult.first { it.id == "vc" }.rda)
    }
}
