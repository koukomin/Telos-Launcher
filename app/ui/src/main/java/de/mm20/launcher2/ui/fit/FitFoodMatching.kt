package de.mm20.launcher2.ui.fit

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object FitFoodMatching {
    private val marks = Regex("\\p{M}+")
    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(marks, "").lowercase(Locale.ROOT).replace('ς', 'σ').trim()

    fun score(name: String, query: String): Int? {
        val n = normalize(name)
        val q = normalize(query)
        if (q.isEmpty()) return 3
        val fallback = OpenFoodFactsApi.englishFallback(query)?.let(::normalize)
        val translatedName = OpenFoodFactsApi.englishFallback(name)?.let(::normalize)
        return when {
            n == q -> 0
            n.startsWith(q) -> 1
            fallback != null && (n == fallback || translatedName == fallback) -> 2
            n.contains(q) || (fallback != null && n.contains(fallback)) -> 3
            else -> null
        }
    }

    fun meals(meals: List<LoggedMeal>, query: String): List<LoggedMeal> =
        meals.mapIndexedNotNull { index, meal ->
            val score = if (meal.catalogId == query && query.isNotBlank()) 0 else score(meal.name, query)
            score?.let { Triple(it, index, meal) }
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
}

/** Small, private, disposable catalog snapshots. Diary entries remain independent of this cache. */
internal object FitCatalogCache {
    private fun key(supplements: Boolean) = if (supplements) "recent_catalog_supplements" else "recent_catalog_foods"

    suspend fun read(context: Context, supplements: Boolean): List<LoggedMeal> = withContext(Dispatchers.IO) {
        runCatching {
            FitDiary.decodeMeals(FitDiary.prefs(context).getString(key(supplements), null) ?: "[]").take(100)
        }.getOrDefault(emptyList())
    }

    suspend fun save(context: Context, supplements: Boolean, products: List<FoodProduct>): List<LoggedMeal> =
        withContext(Dispatchers.IO) {
            val old = read(context, supplements)
            val fresh = products.take(36).map { product ->
                FitNutritionFacts.meal(product, if (supplements) 1.0 else 100.0, if (supplements) "supplement" else "snack")
            }
            val merged = (fresh + old).distinctBy { it.catalogId ?: FitFoodMatching.normalize(it.name) }.take(100)
            FitDiary.prefs(context).edit().putString(key(supplements), FitDiary.encodeMeals(merged)).apply()
            merged
        }
}
