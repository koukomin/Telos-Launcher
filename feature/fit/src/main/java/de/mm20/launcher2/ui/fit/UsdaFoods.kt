package de.mm20.launcher2.ui.fit

import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/** USDA FoodData Central Foundation and SR Legacy foods. USDA applies quotas to its public demo key. */
object UsdaFoods {
    internal fun searchUrl(query: String): String =
        "https://api.nal.usda.gov/fdc/v1/foods/search?query=" +
            URLEncoder.encode(query, "UTF-8") +
            "&pageSize=12&dataType=Foundation,SR%20Legacy&api_key=DEMO_KEY"

    suspend fun search(query: String): List<FoodProduct> = decodeSearch(readCatalogJson(searchUrl(query)))

    internal fun decodeSearch(raw: String): List<FoodProduct> {
        val foods = JSONObject(raw).optJSONArray("foods") ?: throw IOException("Incomplete USDA response")
        return (0 until minOf(foods.length(), 50)).mapNotNull { i ->
            val food = foods.optJSONObject(i) ?: return@mapNotNull null
            val name = food.optString("description")
                .filter { !it.isISOControl() }.trim().takeIf(String::isNotBlank) ?: return@mapNotNull null
            val array = food.optJSONArray("foodNutrients")
            val rows = (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it) }
                .groupBy { it.optInt("nutrientId") }.mapValues { it.value.first() }
            fun amount(unit: String, vararg ids: Int): Float? = ids.asSequence().firstNotNullOfOrNull { id ->
                rows[id]?.takeIf { it.optString("unitName").uppercase(Locale.ROOT) == unit }
                    ?.optDouble("value")?.toFloat()?.takeIf { it.isFinite() && it >= 0f }
            }
            fun g(vararg ids: Int) = amount("G", *ids)
            fun mg(id: Int) = amount("MG", id)?.div(1_000f)
            fun ug(id: Int) = amount("UG", id)?.div(1_000_000f)
            // INVARIANT: Match FDC IDs and declared units, never a name substring (Energy also exists in kJ).
            val extra = mapOf(
                "energyKj" to amount("KJ", 1062), "mono" to g(1292), "poly" to g(1293), "trans" to g(1257),
                "b3" to mg(1167), "b5" to mg(1170), "b7" to ug(1176), "cu" to mg(1098),
                "mn" to mg(1101), "se" to ug(1103), "i" to ug(1100), "choline" to mg(1180), "caffeine" to mg(1057),
            ).mapNotNull { (id, value) -> value?.let { id to it } }.toMap()
            FoodProduct(
                code = food.optString("fdcId").takeIf(String::isNotBlank)?.let { "usda:$it" },
                product_name = name.take(200),
                nutriments = Nutriments(
                    energyKcal100g = amount("KCAL", 1008, 2048, 2047),
                    proteins100g = g(1003),
                    carbohydrates100g = g(1005, 1050),
                    fat100g = g(1004),
                    fiber100g = g(1079),
                    sugars100g = g(2000, 1063),
                    satFat100g = g(1258),
                    vitaminA100g = ug(1106),
                    vitaminC100g = mg(1162),
                    vitaminD100g = ug(1114),
                    vitaminE100g = mg(1109),
                    vitaminK100g = ug(1185),
                    b1100g = mg(1165),
                    b2100g = mg(1166),
                    b6100g = mg(1175),
                    folate100g = ug(1177),
                    b12100g = ug(1178),
                    calcium100g = mg(1087),
                    iron100g = mg(1089),
                    magnesium100g = mg(1090),
                    potassium100g = mg(1092),
                    zinc100g = mg(1095),
                    phosphorus100g = mg(1091),
                    sodium100g = mg(1093),
                    cholesterol100g = mg(1253),
                    extra = extra,
                ),
            )
        }
    }
}
