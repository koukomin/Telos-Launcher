package de.mm20.launcher2.ui.fit

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object FitFoodMatching {
    private val marks = Regex("\\p{M}+")
    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(marks, "").lowercase(Locale.ROOT).replace('ς', 'σ')
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    fun score(name: String, query: String): Int? {
        val n = normalize(name)
        val q = normalize(query)
        if (q.isEmpty()) return 3
        val fallback = OpenFoodFactsApi.englishFallback(query)?.let(::normalize)
        val translatedName = OpenFoodFactsApi.englishFallback(name)?.let(::normalize)
        val nameTokens = n.split(' ').filter(String::isNotEmpty).toSet()
        val queryTokens = q.split(' ').filter(String::isNotEmpty)
        return when {
            n == q -> 0
            n.startsWith(q) -> 1
            fallback != null && (n == fallback || translatedName == fallback) -> 2
            // Word order in catalog names varies ("yogurt, Greek" vs "Greek yogurt").
            queryTokens.isNotEmpty() && queryTokens.all { it in nameTokens } -> 3
            n.contains(q) || (fallback != null && n.contains(fallback)) -> 4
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
    private val lock = Mutex()
    private fun key(supplements: Boolean) = if (supplements) "recent_catalog_supplements" else "recent_catalog_foods"
    internal fun mealKey(meal: LoggedMeal): String = meal.catalogId ?: FitFoodMatching.normalize(meal.name)
    internal fun productKey(product: FoodProduct): String = product.code ?: FitFoodMatching.normalize(
        listOfNotNull(product.displayName(), product.brands?.takeIf(String::isNotBlank)).joinToString(" · "),
    )

    suspend fun read(context: Context, supplements: Boolean): List<LoggedMeal> = withContext(Dispatchers.IO) {
        runCatching {
            FitDiary.decodeMeals(FitDiary.prefs(context).getString(key(supplements), null) ?: "[]").take(100)
        }.getOrDefault(emptyList())
    }

    suspend fun readTimes(context: Context, supplements: Boolean): Map<String, Long> = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(FitDiary.prefs(context).getString(key(supplements) + "_times", null) ?: "{}")
            json.keys().asSequence().mapNotNull { name ->
                json.optLong(name, 0L).takeIf { it > 0 }?.let { name to it }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    // INVARIANT: Merely reading a cached product never changes when the provider was last checked.
    internal fun mergedTimes(old: Map<String, Long>, checked: Map<String, Long>, retained: Set<String>): Map<String, Long> =
        (old + checked).filterKeys { it in retained }

    suspend fun save(context: Context, supplements: Boolean, products: List<FoodProduct>, checked: Map<String, Long> = emptyMap()): List<LoggedMeal> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val old = read(context, supplements)
                val oldTimes = readTimes(context, supplements)
                val fresh = products.take(36).map { product ->
                    FitNutritionFacts.meal(product, if (supplements) 1.0 else 100.0, if (supplements) "supplement" else "snack")
                }.filter { meal ->
                    val previous = oldTimes[mealKey(meal)]
                    val incoming = checked[mealKey(meal)]
                    previous == null || (incoming != null && incoming >= previous)
                }
                val merged = (fresh + old).distinctBy(::mealKey).take(100)
                val times = mergedTimes(oldTimes, checked.filter { (id, time) -> time >= (oldTimes[id] ?: 0L) },
                    merged.mapTo(mutableSetOf(), ::mealKey))
                FitDiary.prefs(context).edit().putString(key(supplements), FitDiary.encodeMeals(merged))
                    .putString(key(supplements) + "_times", JSONObject(times).toString()).apply()
                merged
            }
        }
}
