package de.mm20.launcher2.ui.fit

import java.text.NumberFormat
import java.util.Locale

data class FitHouseholdServing(val name: String, val grams: Double)

internal object FitServing {
    private val decimal = Regex("""[0-9]+(?:[.,][0-9]{1,3})?""")
    private val household = Regex("""^(.+?)\s*\(\s*([0-9]+(?:[.,][0-9]{1,3})?)\s*g\s*\)$""", RegexOption.IGNORE_CASE)
    private val weightUnit = Regex("""^[\d.,\s]*(?:g|kg|mg|oz|ml|l)\s*$""", RegexOption.IGNORE_CASE)

    fun amount(text: String, max: Double = 5000.0): Double? =
        text.trim().takeIf(decimal::matches)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= max }

    // INVARIANT: Offer a household conversion only when the catalog explicitly pairs it with grams.
    fun household(label: String?): FitHouseholdServing? {
        val match = household.matchEntire(label.orEmpty().trim()) ?: return null
        val name = match.groupValues[1].trim().takeIf { it.any(Char::isLetter) && !weightUnit.matches(it) } ?: return null
        val grams = amount(match.groupValues[2]) ?: return null
        return FitHouseholdServing(name, grams)
    }

    fun display(grams: Double, locale: Locale = Locale.getDefault()): String =
        if (!grams.isFinite() || grams < 0.0) "—" else
            NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3; isGroupingUsed = false }.format(grams)

    fun recipeMeal(recipe: SavedRecipe, servings: Double, day: String, category: String): LoggedMeal? {
        val yield = recipe.yieldGrams ?: return null
        if (!yield.isFinite() || !servings.isFinite() || recipe.servings <= 0) return null
        val portionGrams = yield / recipe.servings * servings
        if (servings <= 0 || portionGrams <= 0 || portionGrams > 5000) return null
        val facts = FitNutritionFacts.totals(recipe.items).mapValues { (_, total) -> (total * servings / recipe.servings).toFloat() }
            .filterValues { it.isFinite() && it >= 0f }
        return FitNutritionFacts.fromPortion(
            LoggedMeal(id = recipe.id, name = recipe.name, calories = 0, protein = 0f, carbs = 0f, fat = 0f, category = category, day = day,
                recipePortion = true, household = FitHouseholdServing("", yield / recipe.servings)),
            portionGrams, facts,
        ).copy(id = java.util.UUID.randomUUID().toString())
    }
}
