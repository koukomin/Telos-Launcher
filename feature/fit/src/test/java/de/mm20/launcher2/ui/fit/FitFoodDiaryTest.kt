package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitFoodDiaryTest {
    private fun meal(
        name: String,
        kcal: Int = 100,
        category: String = "lunch",
        protein: Float = 10f,
        catalogId: String? = null,
        supplement: Boolean = false,
        facts: Map<String, Float>? = null,
    ) = LoggedMeal(
        name = name, calories = kcal, protein = protein, carbs = 20f, fat = 5f,
        category = category, catalogId = catalogId, isSupplement = supplement, facts = facts,
    )

    @Test
    fun calorieBudgetAdjustsGoalByExercise() {
        val budget = FitFoodDiary.calorieBudget(goalKcal = 2000, foodKcal = 1500, exerciseKcal = 300)
        assertEquals(2300, budget.adjustedGoalKcal)
        assertEquals(800, budget.remainingKcal)
        assertEquals(1200, budget.netKcal)
        assertEquals(0, budget.overKcal)
        assertTrue(budget.fraction in 0.65f..0.66f)
    }

    @Test
    fun calorieBudgetOverAndClamped() {
        val budget = FitFoodDiary.calorieBudget(goalKcal = 2000, foodKcal = 2600, exerciseKcal = 100)
        assertEquals(-500, budget.remainingKcal)
        assertEquals(500, budget.overKcal)
        assertEquals(1f, budget.fraction, 0.001f)
        assertEquals(0f, FitFoodDiary.calorieBudget(0, 0, 0).fraction, 0.001f)
    }

    @Test
    fun macroProgressUnknownVersusReportedZero() {
        val unknown = meal("Mystery", facts = mapOf("kcal" to 100f))
        val progress = FitFoodDiary.macroProgress(listOf(unknown), "protein", 120)
        assertNull(progress.consumed)
        assertNull(progress.remaining)
        assertEquals(0, progress.reportedEntries)
        assertEquals(1, progress.entryCount)

        val zero = meal("Water", kcal = 0, facts = mapOf("kcal" to 0f, "protein" to 0f))
        val zeroProgress = FitFoodDiary.macroProgress(listOf(zero), "protein", 120)
        assertEquals(0f, zeroProgress.consumed!!, 0.001f)
        assertEquals(120f, zeroProgress.remaining!!, 0.001f)
        assertEquals(1, zeroProgress.reportedEntries)
    }

    @Test
    fun mealSummaryGroupsUnknownCategoryAsSnackAndUsesShare() {
        val foods = listOf(
            meal("Eggs", kcal = 200, category = "breakfast"),
            meal("Odd", kcal = 50, category = "brunch"),
            meal("Vitamin", kcal = 10, category = "breakfast", supplement = true),
        )
        val goals = FitGoals(calories = 2000, breakfastShare = 25, snackShare = 15)
        val breakfast = FitFoodDiary.mealSummary("breakfast", foods, goals)
        assertEquals(200, breakfast.kcal)
        assertEquals(500, breakfast.targetKcal)
        assertEquals(1, breakfast.entries.size)
        val snack = FitFoodDiary.mealSummary("snack", foods, goals)
        assertEquals(50, snack.kcal)
        assertEquals(300, snack.targetKcal)
    }

    @Test
    fun recentsDistinctByCatalogIdAndFrequentBreaksTiesByRecency() {
        val chronological = listOf(
            meal("Rice", catalogId = "off:1"),
            meal("Apple", category = "snack"),
            meal("Rice bowl", catalogId = "off:1"),
            meal("Apple", category = "snack"),
            meal("Soup"),
            meal("Pill", supplement = true),
        )
        val recents = FitFoodDiary.recents(chronological)
        assertEquals(listOf("Soup", "Apple", "Rice bowl"), recents.map { it.name })
        val frequent = FitFoodDiary.frequentCounts(chronological)
        // Rice (x2, latest index 2) and Apple (x2, latest index 3): Apple first.
        assertEquals("Apple", frequent[0].first.name)
        assertEquals(2, frequent[0].second)
        assertEquals("Rice bowl", frequent[1].first.name)
        assertTrue(frequent.none { it.first.isSupplement })
    }

    @Test
    fun copyMealCopiesOnlyThatSectionWithFreshIds() {
        val source = listOf(
            meal("Eggs", category = "breakfast"),
            meal("Toast", category = "breakfast"),
            meal("Salad", category = "lunch"),
            meal("Vitamin", category = "breakfast", supplement = true),
        )
        val copies = FitFoodDiary.copyMealCopies(source, "breakfast", "2027-01-02")
        assertEquals(listOf("Eggs", "Toast"), copies.map { it.name })
        assertTrue(copies.all { it.day == "2027-01-02" && it.category == "breakfast" })
        copies.zip(source.take(2)).forEach { (copy, original) -> assertNotEquals(original.id, copy.id) }
        val moved = FitFoodDiary.copyMealCopies(source, "breakfast", "2027-01-02", toCategory = "dinner")
        assertTrue(moved.all { it.category == "dinner" })
        assertTrue(FitFoodDiary.copyMealCopies(source, "dinner", "2027-01-02").isEmpty())
    }

    @Test
    fun quickAddKeepsUnknownMacrosAbsentAndRejectsBadInput() {
        val entry = FitFoodDiary.quickAddMeal(
            name = "  Taverna  ", kcal = 650, protein = 40f, fat = 0f,
            category = "dinner", day = "2027-01-01",
        )!!
        assertEquals("Taverna", entry.name)
        assertEquals("dinner", entry.category)
        assertEquals(650f, entry.facts!!["kcal"]!!, 0.001f)
        assertEquals(40f, entry.facts!!["protein"]!!, 0.001f)
        assertEquals(0f, entry.facts!!["fat"]!!, 0.001f)
        assertTrue("carbs" !in entry.facts!!)
        assertNull(FitFoodDiary.quickAddMeal("X", kcal = -1))
        assertNull(FitFoodDiary.quickAddMeal("X", kcal = 0))
        assertNull(FitFoodDiary.quickAddMeal("X", kcal = 100, protein = Float.NaN))
        assertNull(FitFoodDiary.quickAddMeal("X", kcal = 100, carbs = 5000f))
        // Macros-only quick add is allowed (calories unknown as reported 0 is
        // avoided by requiring at least one macro when kcal is 0).
        assertTrue(FitFoodDiary.quickAddMeal("Shake", kcal = 0, protein = 25f) != null)
    }

    @Test
    fun recipeSummaryPerServing() {
        val recipe = SavedRecipe(
            name = "Soup",
            items = listOf(
                meal("Lentils", kcal = 300, protein = 20f),
                meal("Oil", kcal = 100, protein = 0f, facts = mapOf("kcal" to 100f, "protein" to 0f, "carbs" to 0f, "fat" to 11f)),
            ),
            yieldGrams = 800.0, servings = 4,
        )
        val summary = FitFoodDiary.recipeSummary(recipe)
        assertEquals(400, summary.totalKcal)
        assertEquals(100, summary.perServingKcal)
        assertEquals(5f, summary.perServingProtein!!, 0.001f)
        assertEquals(2, summary.ingredientCount)
        assertEquals(4, summary.servings)
    }

    @Test
    fun defaultCategoryByHour() {
        assertEquals("breakfast", FitFoodDiary.defaultCategory(8))
        assertEquals("lunch", FitFoodDiary.defaultCategory(13))
        assertEquals("dinner", FitFoodDiary.defaultCategory(20))
        assertEquals("snack", FitFoodDiary.defaultCategory(2))
        assertEquals("snack", FitFoodDiary.normalizeCategory("brunch"))
    }
}
