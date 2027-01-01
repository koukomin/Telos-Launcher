package de.mm20.launcher2.ui.fit

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import java.util.UUID
import kotlin.math.roundToInt

internal enum class FoodSource { OpenFoodFacts, Usda, Personal }

object FitNutritionFacts {
    // INVARIANT: Stored fact keys carry a stable display unit; values are amounts for the logged portion.
    // Missing values are absent, so a reported zero remains distinguishable from an unknown amount.
    val grams = listOf("protein", "carbs", "fat", "fiber", "sugars", "salt", "sat", "mono", "poly", "trans")
    val extraUnits = mapOf(
        "b3" to "mg", "b5" to "mg", "b7" to "µg", "cu" to "mg", "mn" to "mg",
        "se" to "µg", "i" to "µg", "choline" to "mg", "caffeine" to "mg",
    )
    private val extraOffNames = mapOf(
        "energy-kj" to "energyKj", "monounsaturated-fat" to "mono", "polyunsaturated-fat" to "poly",
        "trans-fat" to "trans", "vitamin-pp" to "b3", "pantothenic-acid" to "b5", "biotin" to "b7",
        "copper" to "cu", "manganese" to "mn", "selenium" to "se", "iodine" to "i",
        "choline" to "choline", "caffeine" to "caffeine",
    )

    fun extraOff(nutrients: JsonObject?): Map<String, Float> = buildMap {
        extraOffNames.forEach { (name, id) ->
            (nutrients?.get("${name}_100g") as? JsonPrimitive)?.floatOrNull?.valid()?.let { put(id, it) }
        }
    }

    private fun Float.valid(): Float? = takeIf { it.isFinite() && it >= 0f }

    fun portion(n: Nutriments?, size: Int) = portion(n, size.toDouble())

    fun portion(n: Nutriments?, size: Double): Map<String, Float> {
        if (n == null || !size.isFinite() || size <= 0.0 || size > 50_000.0) return emptyMap()
        val scale = (size / 100).toFloat()
        return buildMap {
            fun add(id: String, value: Float?, units: Float = 1f) {
                value?.valid()?.let { (it * scale * units).valid() }?.let { put(id, it) }
            }
            add("kcal", n.energyKcal100g?.valid() ?: n.extra["energyKj"]?.div(4.184f))
            add("protein", n.proteins100g)
            add("carbs", n.carbohydrates100g)
            add("fat", n.fat100g)
            add("fiber", n.fiber100g)
            add("sugars", n.sugars100g)
            add("salt", n.salt100g ?: n.sodium100g?.times(2.5f))
            add("sat", n.satFat100g)
            add("va", n.vitaminA100g, 1e6f)
            add("vc", n.vitaminC100g, 1e3f)
            add("vd", n.vitaminD100g, 1e6f)
            add("ve", n.vitaminE100g, 1e3f)
            add("vk", n.vitaminK100g, 1e6f)
            add("b1", n.b1100g, 1e3f)
            add("b2", n.b2100g, 1e3f)
            add("b6", n.b6100g, 1e3f)
            add("b9", n.folate100g, 1e6f)
            add("b12", n.b12100g, 1e6f)
            add("ca", n.calcium100g, 1e3f)
            add("fe", n.iron100g, 1e3f)
            add("mg", n.magnesium100g, 1e3f)
            add("k", n.potassium100g, 1e3f)
            add("zn", n.zinc100g, 1e3f)
            add("p", n.phosphorus100g, 1e3f)
            add("na", n.sodium100g ?: n.salt100g?.div(2.5f), 1e3f)
            add("chol", n.cholesterol100g, 1e3f)
            listOf("mono", "poly", "trans").forEach { add(it, n.extra[it]) }
            extraUnits.forEach { (id, unit) -> add(id, n.extra[id], if (unit == "mg") 1e3f else 1e6f) }
        }
    }

    fun meal(product: FoodProduct, size: Int, category: String) = meal(product, size.toDouble(), category)

    fun meal(product: FoodProduct, size: Double, category: String): LoggedMeal = fromPortion(
        LoggedMeal(
            name = listOfNotNull(product.displayName(), product.brands?.takeIf(String::isNotBlank)).joinToString(" · "),
            calories = 0, protein = 0f, carbs = 0f, fat = 0f, category = category,
            isSupplement = category == "supplement",
            source = if (product.code?.startsWith("usda:") == true) FoodSource.Usda.name else FoodSource.OpenFoodFacts.name,
            catalogId = product.code,
            household = FitServing.household(product.serving_size),
        ),
        size, portion(product.nutriments, size),
    )

    fun known(meal: LoggedMeal): Map<String, Float> =
        meal.facts?.filterValues { it.isFinite() && it >= 0f } ?: buildMap {
        // Legacy entries saved unknown as zero; their positive recorded amounts can still be shown.
        fun add(id: String, value: Float) { if (value.isFinite() && value > 0f) put(id, value) }
        add("kcal", meal.calories.toFloat())
        add("protein", meal.protein)
        add("carbs", meal.carbs)
        add("fat", meal.fat)
        add("fiber", meal.fiber)
        add("sugars", meal.sugars)
        add("salt", meal.salt)
        NutrientTargets.adult.forEach { add(it.id, NutrientTargets.amount(meal.micros, it.id)) }
    }

    fun resize(meal: LoggedMeal, size: Int, category: String) = resize(meal, size.toDouble(), category)

    fun resize(meal: LoggedMeal, size: Double, category: String, keepId: Boolean = false): LoggedMeal {
        val safeSize = size.takeIf { it.isFinite() && it > 0.0 }?.coerceAtMost(50_000.0) ?: meal.servingGrams
        val ratio = safeSize / (meal.servingGrams.takeIf { it.isFinite() && it > 0.0 } ?: 100.0).coerceAtLeast(0.001)
        val facts = known(meal).mapValues { (it.value * ratio).toFloat() }
            .filterValues { it.isFinite() && it >= 0f }
        val portion = fromPortion(meal.copy(category = category), safeSize, facts)
        return if (keepId) portion else portion.copy(id = UUID.randomUUID().toString(), favorite = false)
    }

    fun fromPortion(meal: LoggedMeal, size: Double, facts: Map<String, Float>): LoggedMeal {
        val safeSize = size.takeIf { it.isFinite() && it > 0.0 }?.coerceAtMost(50_000.0) ?: 100.0
        val safeFacts = facts.filterValues { it.isFinite() && it >= 0f }
        return meal.copy(
            servingGrams = safeSize,
            grams = safeSize.roundToInt().coerceAtLeast(1),
            calories = safeFacts["kcal"]?.roundToInt()?.coerceAtLeast(0) ?: 0,
            protein = safeFacts["protein"] ?: 0f,
            carbs = safeFacts["carbs"] ?: 0f,
            fat = safeFacts["fat"] ?: 0f,
            fiber = safeFacts["fiber"] ?: 0f,
            sugars = safeFacts["sugars"] ?: 0f,
            salt = safeFacts["salt"] ?: 0f,
            micros = NutrientAmounts.fromFacts(safeFacts),
            facts = safeFacts,
            dose = if (meal.servingGrams == safeSize) meal.dose else "",
        )
    }

    // INVARIANT: Explicit zero counts as reported; legacy zero and absent values remain unknown.
    fun caloriesComplete(meals: List<LoggedMeal>): Boolean =
        meals.all { "kcal" in known(it) }

    fun coverage(meals: List<LoggedMeal>): Map<String, Int> = buildMap {
        meals.forEach { meal -> known(meal).keys.forEach { id -> put(id, (get(id) ?: 0) + 1) } }
    }

    fun totals(meals: List<LoggedMeal>): Map<String, Float> = buildMap {
        meals.forEach { meal ->
            known(meal).forEach { (id, value) ->
                val total = (get(id) ?: 0f) + value
                if (total.isFinite()) put(id, total)
            }
        }
    }
}
