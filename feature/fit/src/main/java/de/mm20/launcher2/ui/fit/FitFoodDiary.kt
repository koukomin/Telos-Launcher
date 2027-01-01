package de.mm20.launcher2.ui.fit

import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Pure food-diary calculations (MyFitnessPal-style diary), kept separate from
 * Compose and Room so they are unit-testable without an Android runtime.
 *
 * No schema change: meal sections reuse [LoggedMeal.category]
 * ("breakfast"/"lunch"/"dinner"/"snack", anything else counts as snack,
 * matching the previous grouping), exercise adjustment reuses the day's
 * [LoggedExercise.kcal] total, and quick-add macros reuse the existing
 * [LoggedMeal.facts] map (absent key = unknown, explicit 0 = reported zero,
 * see [FitNutritionFacts.known]).
 */
internal object FitFoodDiary {
    val categories = listOf("breakfast", "lunch", "dinner", "snack")

    fun normalizeCategory(category: String): String =
        category.takeIf { it in categories } ?: "snack"

    /** Sensible default meal section for the local hour of day. */
    fun defaultCategory(hour: Int): String = when (hour) {
        in 4..10 -> "breakfast"
        in 11..15 -> "lunch"
        in 16..21 -> "dinner"
        else -> "snack"
    }

    data class CalorieBudget(
        val goalKcal: Int,
        val foodKcal: Int,
        val exerciseKcal: Int,
        /** Goal after the exercise adjustment: goal + burned. */
        val adjustedGoalKcal: Int,
        /** adjustedGoal - food; negative means over budget. */
        val remainingKcal: Int,
        /** food - exercise, the classic "net calories" figure. */
        val netKcal: Int,
        /** food / adjustedGoal in 0f..1f for progress bars; over-budget clamps to 1f. */
        val fraction: Float,
    ) {
        val overKcal: Int get() = (-remainingKcal).coerceAtLeast(0)
    }

    fun calorieBudget(goalKcal: Int, foodKcal: Int, exerciseKcal: Int): CalorieBudget {
        val goal = goalKcal.coerceAtLeast(0)
        val food = foodKcal.coerceAtLeast(0)
        val exercise = exerciseKcal.coerceAtLeast(0)
        val adjusted = goal + exercise
        return CalorieBudget(
            goalKcal = goal,
            foodKcal = food,
            exerciseKcal = exercise,
            adjustedGoalKcal = adjusted,
            remainingKcal = adjusted - food,
            netKcal = food - exercise,
            fraction = if (adjusted <= 0) 0f else (food.toFloat() / adjusted).coerceIn(0f, 1f),
        )
    }

    data class MacroProgress(
        val id: String,
        /** Null when no entry reported this nutrient (unknown, not zero). */
        val consumed: Float?,
        val goal: Int,
        /** goal - consumed; null when consumed is unknown. Negative = over. */
        val remaining: Float?,
        /** consumed / goal in 0f..1f; 0f when unknown. */
        val fraction: Float,
        /** Entries that reported this nutrient, out of [entryCount]. */
        val reportedEntries: Int,
        val entryCount: Int,
    )

    fun macroProgress(meals: List<LoggedMeal>, id: String, goal: Int): MacroProgress {
        val totals = FitNutritionFacts.totals(meals)
        val coverage = FitNutritionFacts.coverage(meals)
        val consumed = totals[id]
        return MacroProgress(
            id = id,
            consumed = consumed,
            goal = goal,
            remaining = consumed?.let { goal - it },
            fraction = if (consumed == null || goal <= 0) 0f
                else (consumed / goal).coerceIn(0f, 1f),
            reportedEntries = coverage[id] ?: 0,
            entryCount = meals.size,
        )
    }

    data class MealSummary(
        val category: String,
        val entries: List<LoggedMeal>,
        val kcal: Int,
        val protein: Float?,
        val carbs: Float?,
        val fat: Float?,
        /** Share-of-day calorie target for this section. */
        val targetKcal: Int,
        val fraction: Float,
    )

    fun mealSummary(category: String, foods: List<LoggedMeal>, goals: FitGoals): MealSummary {
        val normalized = normalizeCategory(category)
        val entries = foods.filter { !it.isSupplement && normalizeCategory(it.category) == normalized }
        val totals = FitNutritionFacts.totals(entries)
        val share = when (normalized) {
            "breakfast" -> goals.breakfastShare
            "lunch" -> goals.lunchShare
            "dinner" -> goals.dinnerShare
            else -> goals.snackShare
        }
        val target = (goals.calories * share / 100).coerceAtLeast(0)
        val kcal = entries.sumOf { it.calories }
        return MealSummary(
            category = normalized,
            entries = entries,
            kcal = kcal,
            protein = totals["protein"],
            carbs = totals["carbs"],
            fat = totals["fat"],
            targetKcal = target,
            fraction = if (target <= 0) 0f else (kcal.toFloat() / target).coerceIn(0f, 1f),
        )
    }

    private fun foodKey(meal: LoggedMeal): String =
        meal.catalogId?.takeIf { it.isNotBlank() }
            ?: meal.name.trim().lowercase(Locale.ROOT)

    /**
     * Most recently logged distinct foods first. [meals] is chronological
     * (oldest first), as produced by the journal queries after reversing.
     */
    fun recents(meals: List<LoggedMeal>, limit: Int = 8): List<LoggedMeal> =
        meals.filter { !it.isSupplement }.asReversed()
            .distinctBy(::foodKey).take(limit.coerceAtLeast(0))

    /**
     * Most frequently logged distinct foods first; ties break towards the
     * most recently logged. Foods logged only once are still returned when
     * there are not enough repeats, so the section is never misleadingly
     * empty on a new diary — callers can check [frequentCounts] if they
     * want to label counts.
     */
    fun frequent(meals: List<LoggedMeal>, limit: Int = 8): List<LoggedMeal> =
        frequentCounts(meals).take(limit.coerceAtLeast(0)).map { it.first }

    fun frequentCounts(meals: List<LoggedMeal>): List<Pair<LoggedMeal, Int>> {
        val chronological = meals.filter { !it.isSupplement }
        return chronological.withIndex()
            .groupBy { foodKey(it.value) }
            .values
            .map { group ->
                val latest = group.maxBy { it.index }
                Triple(latest.value, group.size, latest.index)
            }
            .sortedWith(compareByDescending<Triple<LoggedMeal, Int, Int>> { it.second }
                .thenByDescending { it.third })
            .map { it.first to it.second }
    }

    /**
     * Copies of one meal section from [source] ready to log on [toDay] under
     * [toCategory] (defaults to the same section). Supplements are excluded:
     * copying a meal must not silently re-log medication-like entries.
     * Fresh ids keep the copies independent of the originals (undo/edit safe).
     */
    fun copyMealCopies(
        source: List<LoggedMeal>,
        fromCategory: String,
        toDay: String,
        toCategory: String = fromCategory,
    ): List<LoggedMeal> {
        val from = normalizeCategory(fromCategory)
        val to = normalizeCategory(toCategory)
        return source
            .filter { !it.isSupplement && normalizeCategory(it.category) == from }
            .map { it.copy(id = UUID.randomUUID().toString(), day = toDay, category = to) }
    }

    /**
     * Quick-add entry: calories plus optional macros. A null macro stays
     * absent from [LoggedMeal.facts] (unknown); an explicit 0f is a reported
     * zero. Returns null for out-of-range input instead of logging nonsense.
     */
    fun quickAddMeal(
        name: String,
        kcal: Int,
        protein: Float? = null,
        carbs: Float? = null,
        fat: Float? = null,
        fiber: Float? = null,
        category: String = "snack",
        day: String = FitDiary.today(),
    ): LoggedMeal? {
        if (kcal !in 0..20_000) return null
        val macros = listOf("protein" to protein, "carbs" to carbs, "fat" to fat, "fiber" to fiber)
        if (macros.any { (_, value) -> value != null && (!value.isFinite() || value < 0f || value > 2_000f) }) {
            return null
        }
        if (kcal == 0 && macros.all { it.second == null }) return null
        val facts = buildMap {
            put("kcal", kcal.toFloat())
            macros.forEach { (id, value) -> value?.let { put(id, it) } }
        }
        return LoggedMeal(
            name = name.trim().take(120),
            calories = kcal,
            protein = protein ?: 0f,
            carbs = carbs ?: 0f,
            fat = fat ?: 0f,
            fiber = fiber ?: 0f,
            category = normalizeCategory(category),
            day = day,
            facts = facts,
            source = "quick_add",
        )
    }

    data class RecipeSummary(
        val totalKcal: Int,
        val perServingKcal: Int,
        val perServingProtein: Float?,
        val perServingCarbs: Float?,
        val perServingFat: Float?,
        val ingredientCount: Int,
        val servings: Int,
    )

    /** Per-serving figures for a saved recipe; null macros stay unknown. */
    fun recipeSummary(recipe: SavedRecipe): RecipeSummary {
        val servings = recipe.servings.coerceAtLeast(1)
        val totals = FitNutritionFacts.totals(recipe.items)
        val totalKcal = recipe.items.sumOf { it.calories }
        fun perServing(id: String): Float? = totals[id]?.div(servings)
        return RecipeSummary(
            totalKcal = totalKcal,
            perServingKcal = (totalKcal.toFloat() / servings).roundToInt(),
            perServingProtein = perServing("protein"),
            perServingCarbs = perServing("carbs"),
            perServingFat = perServing("fat"),
            ingredientCount = recipe.items.size,
            servings = servings,
        )
    }
}
