package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitYazioTest {
    private fun meal(
        name: String,
        kcal: Int = 200,
        grams: Double = 100.0,
        catalogId: String? = null,
        supplement: Boolean = false,
        facts: Map<String, Float>? = null,
    ) = LoggedMeal(
        name = name, calories = kcal, protein = 10f, carbs = 20f, fat = 5f,
        category = "lunch", catalogId = catalogId, isSupplement = supplement,
        facts = facts, servingGrams = grams,
    )

    @Test
    fun ratingRewardsProteinFiberAndMicrosPer100Kcal() {
        // 200 kcal portion: per 100 kcal protein 10 g, fiber 3 g,
        // vc 9 mg = 10% RDA, ca 100 mg = 10%, fe 1.8 mg = 10%.
        val rating = FitYazio.rating(
            mapOf(
                "kcal" to 200f, "protein" to 20f, "fiber" to 6f,
                "vc" to 18f, "ca" to 200f, "fe" to 3.6f,
                "sugars" to 0f, "salt" to 0f, "sat" to 0f,
            ),
        )!!
        assertEquals(100, rating.score)
        assertEquals(FitYazio.RatingBand.High, rating.band)
        assertFalse(rating.partial)
        assertEquals(3, rating.reportedMicros)
    }

    @Test
    fun ratingPenalizesSugarsSaltAndSaturatedFat() {
        // Per 100 kcal: sugars 10 g, salt 0.75 g, sat 3 g = full 40 penalty;
        // protein/fiber at half marks rescale to 50, so 50 - 40 = 10.
        val rating = FitYazio.rating(
            mapOf(
                "kcal" to 100f, "protein" to 5f, "fiber" to 1.5f,
                "sugars" to 10f, "salt" to 0.75f, "sat" to 3f,
            ),
        )!!
        assertEquals(10, rating.score)
        assertEquals(FitYazio.RatingBand.Low, rating.band)
        assertTrue(rating.partial) // no micronutrients reported
        assertEquals(40f, rating.parts.filter { it.penalty }.sumOf { it.points.toDouble() }.toFloat(), 0.01f)
    }

    @Test
    fun ratingNeedsKcalAndTwoPositivePartsAndNeverTreatsMissingAsZero() {
        assertNull(FitYazio.rating(mapOf("protein" to 10f, "fiber" to 3f)))
        assertNull(FitYazio.rating(mapOf("kcal" to 0f, "protein" to 10f, "fiber" to 3f)))
        assertNull(FitYazio.rating(mapOf("kcal" to 100f, "protein" to 10f)))
        // Explicit zeros are reported values: protein 0 + fiber 0 rates 0, not null.
        val zeros = FitYazio.rating(mapOf("kcal" to 100f, "protein" to 0f, "fiber" to 0f))!!
        assertEquals(0, zeros.score)
        assertTrue(zeros.partial)
    }

    @Test
    fun ratingUsesSodiumWhenSaltIsMissing() {
        val withSalt = FitYazio.rating(
            mapOf("kcal" to 100f, "protein" to 10f, "fiber" to 3f, "salt" to 0.75f),
        )!!
        val withSodium = FitYazio.rating(
            mapOf("kcal" to 100f, "protein" to 10f, "fiber" to 3f, "na" to 300f),
        )!!
        assertEquals(withSalt.score, withSodium.score)
    }

    @Test
    fun goalPresetsApplyDeltasFloorAndMacroRules() {
        val lose = FitYazio.presetGoals(2500, FitYazio.GoalPreset.Lose, weightKg = 80f)
        assertEquals(2000, lose.calories)
        assertEquals(160, lose.protein) // 2.0 g/kg
        assertEquals(56, lose.fat) // 25% of 2000 kcal / 9, rounded
        assertTrue(lose.carbs in 40..600)

        val maintain = FitYazio.presetGoals(2500, FitYazio.GoalPreset.Maintain, weightKg = null)
        assertEquals(2500, maintain.calories)
        assertEquals(156, maintain.protein) // 25% of kcal / 4

        val gain = FitYazio.presetGoals(2500, FitYazio.GoalPreset.Gain, weightKg = 80f)
        assertEquals(2800, gain.calories)
        assertEquals(144, gain.protein) // 1.8 g/kg

        // Floor: never suggest below 1200 kcal.
        assertEquals(1200, FitYazio.presetGoals(1400, FitYazio.GoalPreset.Lose, 60f).calories)
    }

    @Test
    fun planSummaryTotalsAgainstGoalWithCoverage() {
        val known = meal("A", kcal = 500, facts = mapOf("kcal" to 500f, "protein" to 40f, "carbs" to 50f, "fat" to 10f))
        val unknownKcal = meal("B", kcal = 0, facts = mapOf("protein" to 5f))
        val supplement = meal("C", kcal = 100, supplement = true, facts = mapOf("kcal" to 100f))
        val plan = FitPlannedMeal(day = "2027-01-04", title = "Lunch", category = "lunch",
            meals = listOf(known, unknownKcal, supplement))
        val summary = FitYazio.planSummary(listOf(plan), goalKcal = 2000)
        assertEquals(500, summary.kcal)
        assertEquals(1500, summary.remainingKcal)
        assertEquals(45f, summary.protein!!, 0.01f)
        assertEquals(1, summary.reportedKcalEntries)
        assertEquals(2, summary.entryCount) // supplement excluded

        val week = FitYazio.weekSummaries(listOf(plan), "2027-01-04", 2000)
        assertEquals(7, week.size)
        assertEquals("2027-01-04", week.first().first)
        assertEquals("2027-01-10", week.last().first)
        assertEquals(500, week.first().second.kcal)
        assertEquals(0, week.last().second.kcal)
        assertTrue(FitYazio.weekSummaries(listOf(plan), "not-a-date", 2000).isEmpty())
    }

    @Test
    fun planFromRecipeScalesIngredientsAndRejectsBadInput() {
        val recipe = SavedRecipe(
            name = "Soup",
            items = listOf(
                meal("Potato", kcal = 160, grams = 200.0,
                    facts = mapOf("kcal" to 160f, "protein" to 4f)),
                meal("Vitamin", kcal = 0, supplement = true, facts = mapOf("kcal" to 0f)),
            ),
            yieldGrams = 800.0, servings = 4,
        )
        val plan = FitYazio.planFromRecipe(recipe, "2027-01-05", "dinner", servings = 2.0)!!
        assertEquals("Soup", plan.title)
        assertEquals(1, plan.meals.size) // supplement dropped
        assertEquals(100.0, plan.meals.single().servingGrams, 0.01) // 200 g * 2/4
        assertEquals(80, plan.meals.single().calories)
        assertEquals("dinner", plan.meals.single().category)
        assertNull(FitYazio.planFromRecipe(recipe, "2027-01-05", "dinner", servings = 0.0))
        assertNull(FitYazio.planFromRecipe(recipe.copy(items = emptyList()), "2027-01-05", "dinner"))
    }

    @Test
    fun copyPlansShiftsDaysWithFreshIdsAndClearsEaten() {
        val plan = FitPlannedMeal(day = "2027-01-31", title = "Lunch", category = "lunch",
            meals = listOf(meal("A")), loggedIds = listOf("x"))
        val copied = FitYazio.copyPlans(listOf(plan), 7).single()
        assertEquals("2027-02-07", copied.day)
        assertNotEquals(plan.id, copied.id)
        assertNotEquals(plan.meals.single().id, copied.meals.single().id)
        assertTrue(copied.loggedIds.isEmpty())
        assertTrue(FitYazio.copyPlans(listOf(plan.copy(day = "bad")), 1).isEmpty())
    }

    @Test
    fun shoppingListMergesByCatalogIdAndName() {
        val plans = listOf(
            FitPlannedMeal(day = "2027-01-04", title = "A", category = "lunch", meals = listOf(
                meal("Milk", grams = 200.0, catalogId = "123"),
                meal("Rice", grams = 80.0),
                meal("Vitamin", grams = 1.0, supplement = true),
            )),
            FitPlannedMeal(day = "2027-01-05", title = "B", category = "dinner", meals = listOf(
                meal("Milk 1L", grams = 100.0, catalogId = "123"),
                meal(" rice ", grams = 40.0),
            )),
        )
        val items = FitYazio.shoppingList(plans)
        assertEquals(2, items.size)
        val milk = items.first { it.key == "123" }
        assertEquals(300.0, milk.grams, 0.01)
        assertEquals(2, milk.occurrences)
        val rice = items.first { it.key == "rice" }
        assertEquals(120.0, rice.grams, 0.01)
        val text = FitYazio.shoppingText(items, "Shopping list")
        assertTrue(text.startsWith("Shopping list"))
        assertTrue(text.contains("Milk"))
    }

    @Test
    fun collectionsRoundTripAndFilter() {
        var state = FitYazio.RecipeCollections()
            .toggleFavorite("r1")
            .toggleInCollection("Weeknight", "r1")
            .toggleInCollection("Weeknight", "r2")
            .toggleInCollection("  High protein  ", "r2")
        assertEquals(setOf("r1"), state.favoriteIds)
        val (favorites, collections) = FitYazio.encodeCollections(state)
        assertEquals(state, FitYazio.decodeCollections(favorites, collections))
        // Garbage lines are ignored, not fatal.
        assertEquals(state, FitYazio.decodeCollections(favorites, "$collections\ngarbage\n\t\n"))

        val recipes = listOf(
            SavedRecipe(id = "r1", name = "One", items = emptyList()),
            SavedRecipe(id = "r2", name = "Two", items = emptyList()),
            SavedRecipe(id = "r3", name = "Three", items = emptyList()),
        )
        assertEquals(3, FitYazio.filterRecipes(recipes, state, null).size)
        assertEquals(listOf("r1"), FitYazio.filterRecipes(recipes, state, "").map { it.id })
        assertEquals(listOf("r1", "r2"),
            FitYazio.filterRecipes(recipes, state, "Weeknight").map { it.id })

        state = state.toggleInCollection("Weeknight", "r1").toggleInCollection("Weeknight", "r2")
        assertFalse("Weeknight" in state.collections) // empty collection disappears
        assertNull(FitYazio.cleanCollectionName("   "))
        assertEquals("a b", FitYazio.cleanCollectionName("a\tb"))
    }
}
