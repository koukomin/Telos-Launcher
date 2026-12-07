package de.mm20.launcher2.ui.fit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * USDA FoodData Central search. Public DEMO_KEY from USDA’s API docs (rate-limited).
 * Inspired by FoodYou’s multi-database diary (GPL-3.0), reimplemented against USDA JSON.
 */
object UsdaFoods {
    internal fun searchUrl(query: String): String =
        "https://api.nal.usda.gov/fdc/v1/foods/search?query=" +
            URLEncoder.encode(query, "UTF-8") +
            "&pageSize=12&dataType=Foundation,SR%20Legacy&api_key=DEMO_KEY"

    suspend fun search(query: String): List<FoodProduct> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        runCatching {
            val c = URL(searchUrl(q)).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "TelosLauncher/1.46.44 (https://github.com/koukomin/Telos-Launcher)")
            try {
                if (c.responseCode !in 200..299) return@withContext emptyList()
                val root = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val foods = root.optJSONArray("foods") ?: return@withContext emptyList()
                (0 until foods.length()).mapNotNull { i ->
                    val o = foods.optJSONObject(i) ?: return@mapNotNull null
                    val name = o.optString("description").ifBlank { return@mapNotNull null }
                    val brand = o.optString("brandOwner")
                    val nutrients = o.optJSONArray("foodNutrients")
                    fun n(id: Int): Float? {
                        for (j in 0 until (nutrients?.length() ?: 0)) {
                            val row = nutrients.optJSONObject(j) ?: continue
                            if (row.optInt("nutrientId") == id || row.optInt("nutrientNumber") == id) {
                                return row.optDouble("value").toFloat()
                            }
                        }
                        return null
                    }
                    // USDA nutrient numbers: 1008 energy kcal, 1003 protein, 1005 carbs, 1004 fat, 1079 fiber
                    fun byName(part: String): Float? {
                        for (j in 0 until (nutrients?.length() ?: 0)) {
                            val row = nutrients.optJSONObject(j) ?: continue
                            val nm = row.optString("nutrientName").ifBlank { row.optString("name") }
                            if (nm.contains(part, ignoreCase = true)) return row.optDouble("value").toFloat()
                        }
                        return null
                    }
                    FoodProduct(
                        code = o.optString("fdcId").takeIf { it.isNotBlank() }?.let { "usda:$it" },
                        product_name = name.take(200),
                        brands = brand.takeIf { it.isNotBlank() },
                        nutriments = Nutriments(
                            energyKcal100g = n(1008) ?: byName("Energy"),
                            proteins100g = n(1003) ?: byName("Protein"),
                            carbohydrates100g = n(1005) ?: byName("Carbohydrate"),
                            fat100g = n(1004) ?: byName("Total lipid"),
                            fiber100g = n(1079) ?: byName("Fiber"),
                            sugars100g = byName("Sugars"),
                            sodium100g = (byName("Sodium") ?: 0f) / 1000f,
                        ),
                    )
                }
            } finally {
                c.disconnect()
            }
        }.getOrDefault(emptyList())
    }
}
