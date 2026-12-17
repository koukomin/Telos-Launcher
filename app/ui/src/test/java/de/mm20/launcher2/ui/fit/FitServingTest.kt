package de.mm20.launcher2.ui.fit

import org.junit.Assert.*
import org.junit.Test

class FitServingTest {
    @Test
    fun decimalAmountsRequireRealMassAndHouseholdUnitsRequireExplicitWeight() {
        assertEquals(0.125, FitServing.amount("0,125")!!, 0.0)
        assertNull(FitServing.amount("0"))
        assertNull(FitServing.amount("1,000.5"))
        assertNull(FitServing.household("1 glass (250 ml)"))
        assertNull(FitServing.household("1 slice"))
        assertEquals(FitHouseholdServing("1 slice", 33.5), FitServing.household("1 slice (33.5 g)"))
        val food = FoodProduct(product_name = "Bread", serving_size = "1 slice (33.5 g)", nutriments = Nutriments(energyKcal100g = 250f))
        val meal = FitNutritionFacts.meal(food, 16.75, "snack")
        assertEquals(16.75, meal.servingGrams, 0.0)
        assertEquals(42, meal.calories)
        assertEquals(meal, FitDiary.decodeMeals(FitDiary.encodeMeals(listOf(meal))).single())
    }

    @Test
    fun cookedRecipeYieldChangesPortionWeightWithoutChangingBatchNutrients() {
        val food = FitNutritionFacts.meal(FoodProduct(product_name = "Dry rice",
            nutriments = Nutriments(energyKcal100g = 350f, iron100g = 0.002f)), 200, "dinner")
        val other = FitNutritionFacts.meal(FoodProduct(product_name = "Oil",
            nutriments = Nutriments(energyKcal100g = 900f)), 10, "dinner")
        val recipe = SavedRecipe("recipe", "Rice", listOf(food, other), yieldGrams = 600.0, servings = 4)
        val serving = requireNotNull(FitServing.recipeMeal(recipe, 0.5, "2026-12-15", "dinner"))
        assertEquals(75.0, serving.servingGrams, 0.0)
        assertEquals(99, serving.calories)
        assertEquals(0.5f, FitNutritionFacts.known(serving).getValue("fe"), 0.01f)
        assertEquals(mapOf("kcal" to 2, "fe" to 1), FitNutritionFacts.coverage(recipe.items))
        assertEquals(recipe, FitDiary.decodeRecipes(FitDiary.encodeRecipes(listOf(recipe))).single())
        assertEquals(serving, FitDiary.decodeMeals(FitDiary.encodeMeals(listOf(serving))).single())
    }
}
