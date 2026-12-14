package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitNutrientsTest {
    @Test
    fun favoriteThatIsAlsoRecentHasOnlyOneShortcut() {
        val apple = LoggedMeal(id = "apple", name = "Apple", calories = 50, protein = 0f, carbs = 10f, fat = 0f, category = "snack")
        val rice = LoggedMeal(id = "rice", name = "Rice", calories = 130, protein = 2f, carbs = 28f, fat = 0f, category = "lunch")

        val shortcuts = FitDiary.savedMealShortcuts(listOf(apple, rice), listOf(apple.copy(favorite = true)))

        assertEquals(listOf("apple", "rice"), shortcuts.map { it.id })
        assertEquals(2, shortcuts.map { it.id }.toSet().size)
    }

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

    @Test
    fun adaptiveExpenditureUsesWeightChange() {
        val intake = mapOf("2026-12-01" to 2000, "2026-12-02" to 2000)
        val hold = FitDiary.adaptiveExpenditure(intake, listOf("2026-12-01" to 80f, "2026-12-02" to 80f))
        assertEquals(2000, hold)
        val loss = FitDiary.adaptiveExpenditure(intake, listOf("2026-12-01" to 81f, "2026-12-02" to 80f))
        assertTrue(loss > 2000)
    }

    @Test
    fun mifflinStJeorAndStreak() {
        val bmr = FitEnergy.bmrKcal(80f, 180f, 30, false)
        assertTrue(bmr in 1600..1900)
        val days = setOf("2026-12-07", "2026-12-06", "2026-12-05")
        assertEquals(3, FitEnergy.streak(days, "2026-12-07"))
        assertEquals(0, FitEnergy.streak(days, "2026-12-08"))
    }

    @Test
    fun recentsAndFrequentPreferRepeats() {
        val a = LoggedMeal(name = "Rice", calories = 130, protein = 2f, carbs = 28f, fat = 0f, category = "lunch")
        val b = LoggedMeal(name = "Rice", calories = 130, protein = 2f, carbs = 28f, fat = 0f, category = "lunch")
        val c = LoggedMeal(name = "Apple", calories = 50, protein = 0f, carbs = 12f, fat = 0f, category = "snack")
        assertEquals("Apple", FitDiary.recents(listOf(a, b, c)).first().name)
        assertEquals("Rice", FitDiary.frequent(listOf(a, b, c)).first().name)
    }

    @Test
    fun dozenBumpStopsAtTarget() {
        val bumped = FitDozen.bump(emptyMap(), "beans", 10)
        assertEquals(3, bumped["beans"])
        assertEquals(0, FitDozen.filled(emptyMap()))
        assertEquals(1, FitDozen.filled(mapOf("beans" to 3)))
    }
}
