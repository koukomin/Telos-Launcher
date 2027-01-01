package de.mm20.launcher2.ui.fit

import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/**
 * YAZIO-style extras as pure logic: transparent food rating, goal presets,
 * meal-plan totals, shopping list and recipe collections.
 *
 * No schema change: plans reuse [FitPlannedMeal] rows, recipes/foods are the
 * existing models, and collections/favorites are id sets kept in preferences
 * (see FitYazioUi) because [SavedRecipe] has no such fields.
 */
internal object FitYazio {

    // ---- Food rating -------------------------------------------------------
    //
    // A nutrient-density estimate per 100 kcal, NOT a health claim and not
    // YAZIO's (undisclosed) formula. Positive parts (100 points in total):
    //   protein 25: full at 10 g per 100 kcal
    //   fiber   25: full at 3 g per 100 kcal
    //   micros  50: mean over reported micronutrients of
    //               min(% of adult RDA per 100 kcal / 10%, 1);
    //               needs at least 3 reported micronutrients
    // Penalties (subtracted, up to 40 points):
    //   sugars 15: full penalty at 10 g per 100 kcal
    //   salt   12: full penalty at 0.75 g per 100 kcal
    //   saturated fat 13: full penalty at 3 g per 100 kcal
    // score = clamp(available positive points rescaled to 100 - penalties, 0, 100)
    // Missing values are unknown, never zero: their part is dropped, the rest
    // is rescaled and the result is flagged partial. Fewer than two positive
    // parts (or no reported kcal) means no rating at all.

    enum class RatingBand { High, Medium, Low }

    data class RatingPart(val id: String, val points: Float, val maxPoints: Int, val penalty: Boolean)

    data class FoodRating(
        val score: Int,
        val band: RatingBand,
        val parts: List<RatingPart>,
        /** True when some input was not reported and parts were rescaled. */
        val partial: Boolean,
        /** Micronutrients that fed the micro part, out of [microIds].size. */
        val reportedMicros: Int,
    )

    private val microIds = listOf(
        "va", "vc", "vd", "ve", "vk", "b1", "b2", "b6", "b9", "b12",
        "ca", "fe", "mg", "k", "zn", "p",
    )

    fun rating(facts: Map<String, Float>): FoodRating? {
        val kcal = facts["kcal"]?.takeIf { it.isFinite() && it > 0f } ?: return null
        val per100 = 100f / kcal
        fun amount(id: String): Float? =
            facts[id]?.takeIf { it.isFinite() && it >= 0f }?.times(per100)

        val positive = mutableListOf<RatingPart>()
        amount("protein")?.let {
            positive += RatingPart("protein", 25f * (it / 10f).coerceAtMost(1f), 25, false)
        }
        amount("fiber")?.let {
            positive += RatingPart("fiber", 25f * (it / 3f).coerceAtMost(1f), 25, false)
        }
        val micros = microIds.mapNotNull { id ->
            val target = NutrientTargets.adult.firstOrNull { it.id == id } ?: return@mapNotNull null
            amount(id)?.let { (it / target.rda / 0.10f).coerceAtMost(1f) }
        }
        if (micros.size >= 3) {
            positive += RatingPart("micros", 50f * micros.average().toFloat(), 50, false)
        }
        if (positive.size < 2) return null

        val penalties = mutableListOf<RatingPart>()
        amount("sugars")?.let {
            penalties += RatingPart("sugars", 15f * (it / 10f).coerceAtMost(1f), 15, true)
        }
        // Salt may be reported directly or only as sodium (mg) in facts.
        val salt = amount("salt") ?: amount("na")?.let { it * 2.5f / 1000f }
        salt?.let { penalties += RatingPart("salt", 12f * (it / 0.75f).coerceAtMost(1f), 12, true) }
        amount("sat")?.let {
            penalties += RatingPart("sat", 13f * (it / 3f).coerceAtMost(1f), 13, true)
        }

        val availableMax = positive.sumOf { it.maxPoints }
        val rescaled = positive.sumOf { it.points.toDouble() }.toFloat() / availableMax * 100f
        val score = (rescaled - penalties.sumOf { it.points.toDouble() }.toFloat())
            .roundToInt().coerceIn(0, 100)
        return FoodRating(
            score = score,
            band = when {
                score >= 70 -> RatingBand.High
                score >= 45 -> RatingBand.Medium
                else -> RatingBand.Low
            },
            parts = positive + penalties,
            partial = positive.size < 3 || penalties.size < 3,
            reportedMicros = micros.size,
        )
    }

    fun rating(meal: LoggedMeal): FoodRating? = rating(FitNutritionFacts.known(meal))

    /** Recipe rating from its ingredient totals (per 100 kcal, so yield cancels out). */
    fun rating(recipe: SavedRecipe): FoodRating? = rating(FitNutritionFacts.totals(recipe.items))

    // ---- Calorie / macro goal presets --------------------------------------
    //
    // Base is the caller's TDEE estimate (FitEnergy.suggestedKcal) when body
    // data exists, otherwise the current calorie goal. Deltas: lose -500,
    // maintain 0, gain +300 kcal/day, floored at 1200 kcal (never a crash
    // diet suggestion). Protein is per-kg when weight is known
    // (lose 2.0, maintain 1.6, gain 1.8 g/kg), else 30/25/25% of kcal.
    // Fat is 25% of kcal; carbs take the remainder. All values are clamped
    // to the ranges FitViewModel.setGoals already enforces.

    enum class GoalPreset(val deltaKcal: Int) { Lose(-500), Maintain(0), Gain(300) }

    data class PresetGoals(val calories: Int, val protein: Int, val carbs: Int, val fat: Int)

    fun presetGoals(baseKcal: Int, preset: GoalPreset, weightKg: Float?): PresetGoals {
        val calories = (baseKcal + preset.deltaKcal).coerceIn(1200, 6000)
        val proteinPerKg = when (preset) {
            GoalPreset.Lose -> 2.0f
            GoalPreset.Maintain -> 1.6f
            GoalPreset.Gain -> 1.8f
        }
        val proteinShare = if (preset == GoalPreset.Lose) 0.30f else 0.25f
        val protein = (weightKg?.takeIf { it.isFinite() && it > 0f }
            ?.let { it * proteinPerKg }
            ?: calories * proteinShare / 4f).roundToInt().coerceIn(20, 400)
        var fat = (calories * 0.25f / 9f).roundToInt().coerceIn(20, 200)
        var carbs = ((calories - protein * 4 - fat * 9) / 4f).roundToInt()
        if (carbs < 40) {
            // Very high protein target on few calories: give carbs their floor
            // and take the difference out of fat, keeping its own floor.
            carbs = 40
            fat = ((calories - protein * 4 - carbs * 4) / 9f).roundToInt().coerceIn(20, 200)
        }
        return PresetGoals(calories, protein, carbs.coerceIn(40, 600), fat)
    }

    // ---- Meal plans ---------------------------------------------------------

    data class PlanSummary(
        val kcal: Int,
        val protein: Float?,
        val carbs: Float?,
        val fat: Float?,
        val goalKcal: Int,
        /** goal - planned; negative means the plan is over goal. */
        val remainingKcal: Int,
        val fraction: Float,
        val planCount: Int,
        /** Entries that reported kcal, out of all planned entries. */
        val reportedKcalEntries: Int,
        val entryCount: Int,
    )

    /** Totals for one day's (or any set of) planned meals against the goal. */
    fun planSummary(plans: List<FitPlannedMeal>, goalKcal: Int): PlanSummary {
        val meals = plans.flatMap { it.meals }.filterNot { it.isSupplement }
        val totals = FitNutritionFacts.totals(meals)
        val coverage = FitNutritionFacts.coverage(meals)
        val kcal = meals.sumOf { it.calories }
        return PlanSummary(
            kcal = kcal,
            protein = totals["protein"],
            carbs = totals["carbs"],
            fat = totals["fat"],
            goalKcal = goalKcal,
            remainingKcal = goalKcal - kcal,
            fraction = if (goalKcal <= 0) 0f else (kcal.toFloat() / goalKcal).coerceIn(0f, 1f),
            planCount = plans.size,
            reportedKcalEntries = coverage["kcal"] ?: 0,
            entryCount = meals.size,
        )
    }

    /** Seven summaries starting at [weekStart] (ISO day), goal scaled per day. */
    fun weekSummaries(
        plans: List<FitPlannedMeal>,
        weekStart: String,
        goalKcal: Int,
    ): List<Pair<String, PlanSummary>> {
        val start = runCatching { LocalDate.parse(weekStart) }.getOrNull() ?: return emptyList()
        return (0L..6L).map { offset ->
            val day = start.plusDays(offset).toString()
            day to planSummary(plans.filter { it.day == day }, goalKcal)
        }
    }

    /**
     * A plan entry built from an existing recipe: ingredients scaled to
     * [servings], so the shopping list sees real ingredients and logging the
     * plan logs them (like legacy recipe logging). Null when the recipe has
     * no ingredients or the serving count is out of range.
     */
    fun planFromRecipe(
        recipe: SavedRecipe,
        day: String,
        category: String,
        servings: Double = 1.0,
    ): FitPlannedMeal? {
        if (recipe.items.isEmpty() || !servings.isFinite() || servings <= 0.0 || servings > 20.0) return null
        val factor = servings / recipe.servings.coerceAtLeast(1)
        val meals = recipe.items.filterNot { it.isSupplement }.map { item ->
            FitNutritionFacts.resize(item, item.servingGrams * factor, category)
                .copy(day = day, favorite = false)
        }
        if (meals.isEmpty()) return null
        return FitPlannedMeal(day = day, title = recipe.name, category = category, meals = meals)
    }

    /** A plan entry from a single catalog/personal food. */
    fun planFromFood(food: LoggedMeal, day: String, category: String): FitPlannedMeal =
        FitPlannedMeal(
            day = day,
            title = food.name,
            category = category,
            meals = listOf(food.copy(id = UUID.randomUUID().toString(), day = day, category = category, favorite = false)),
        )

    /** Copies shifted by [dayOffset] days, fresh ids, never marked as eaten. */
    fun copyPlans(plans: List<FitPlannedMeal>, dayOffset: Long): List<FitPlannedMeal> =
        plans.mapNotNull { plan ->
            val day = runCatching { LocalDate.parse(plan.day).plusDays(dayOffset).toString() }
                .getOrNull() ?: return@mapNotNull null
            plan.copy(
                id = UUID.randomUUID().toString(),
                day = day,
                meals = plan.meals.map { it.copy(id = UUID.randomUUID().toString(), day = day) },
                loggedIds = emptyList(),
            )
        }

    // ---- Shopping list -------------------------------------------------------

    data class ShoppingItem(
        val key: String,
        val name: String,
        val grams: Double,
        /** How many planned entries need this item. */
        val occurrences: Int,
    )

    /**
     * Aggregated ingredients for [plans]: same catalog food (or same
     * normalized name) merges, grams add up. Supplements are excluded, as
     * elsewhere in planning. Sorted by name for a stable list.
     */
    fun shoppingList(plans: List<FitPlannedMeal>): List<ShoppingItem> =
        plans.flatMap { it.meals }
            .filterNot { it.isSupplement }
            .groupBy { it.catalogId?.takeIf(String::isNotBlank) ?: it.name.trim().lowercase(Locale.ROOT) }
            .map { (key, items) ->
                ShoppingItem(
                    key = key,
                    name = items.first().name.trim(),
                    grams = items.sumOf { it.servingGrams.takeIf { g -> g.isFinite() && g > 0.0 } ?: 0.0 },
                    occurrences = items.size,
                )
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

    /** Plain-text shopping list for the system share sheet. */
    fun shoppingText(items: List<ShoppingItem>, title: String): String = buildString {
        appendLine(title)
        items.forEach { item ->
            append("- ").append(item.name)
            if (item.grams > 0.0) append(" · ").append(FitServing.display(item.grams)).append(" g")
            if (item.occurrences > 1) append(" (×").append(item.occurrences).append(')')
            appendLine()
        }
    }.trimEnd()

    // ---- Recipe collections / favorites --------------------------------------
    //
    // Stored as preference strings, not in the journal database: no schema
    // migration, and deleting a recipe simply leaves a stale id that filters
    // ignore. Trade-off: collections are not part of Fit backup/restore yet.

    data class RecipeCollections(
        val favoriteIds: Set<String> = emptySet(),
        /** Collection name -> recipe ids. A recipe may sit in several. */
        val collections: Map<String, Set<String>> = emptyMap(),
    ) {
        fun toggleFavorite(recipeId: String): RecipeCollections = copy(
            favoriteIds = if (recipeId in favoriteIds) favoriteIds - recipeId else favoriteIds + recipeId,
        )

        fun toggleInCollection(name: String, recipeId: String): RecipeCollections {
            val clean = cleanCollectionName(name) ?: return this
            val current = collections[clean].orEmpty()
            val next = if (recipeId in current) current - recipeId else current + recipeId
            return copy(collections = if (next.isEmpty()) collections - clean else collections + (clean to next))
        }
    }

    /** Null for blank/overlong names; tabs/newlines are the storage separators. */
    fun cleanCollectionName(name: String): String? =
        name.trim().replace(Regex("[\\t\\n\\r]+"), " ").takeIf { it.isNotEmpty() && it.length <= 60 }

    fun encodeCollections(state: RecipeCollections): Pair<String, String> {
        val favorites = state.favoriteIds.sorted().joinToString(",")
        val collections = state.collections.entries.sortedBy { it.key }
            .flatMap { (name, ids) -> ids.sorted().map { "$name\t$it" } }
            .joinToString("\n")
        return favorites to collections
    }

    fun decodeCollections(favorites: String?, collections: String?): RecipeCollections {
        val favoriteIds = favorites.orEmpty().split(',').map(String::trim)
            .filter { it.isNotEmpty() }.toSet()
        val map = mutableMapOf<String, MutableSet<String>>()
        collections.orEmpty().lineSequence().forEach { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2) {
                val name = cleanCollectionName(parts[0])
                val id = parts[1].trim()
                if (name != null && id.isNotEmpty()) map.getOrPut(name) { mutableSetOf() } += id
            }
        }
        return RecipeCollections(favoriteIds, map)
    }

    /** [filter] is null for all, "" for favorites, otherwise a collection name. */
    fun filterRecipes(
        recipes: List<SavedRecipe>,
        state: RecipeCollections,
        filter: String?,
    ): List<SavedRecipe> = when (filter) {
        null -> recipes
        "" -> recipes.filter { it.id in state.favoriteIds }
        else -> recipes.filter { it.id in state.collections[filter].orEmpty() }
    }
}
