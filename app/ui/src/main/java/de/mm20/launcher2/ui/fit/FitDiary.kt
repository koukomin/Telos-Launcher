package de.mm20.launcher2.ui.fit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class LoggedMeal(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val calories: Int,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val category: String,
    val grams: Int = 100,
    val fiber: Float = 0f,
    val sugars: Float = 0f,
    val salt: Float = 0f,
    val isSupplement: Boolean = false,
    val dose: String = "",
    val day: String = FitDiary.today(),
    val micros: NutrientAmounts = NutrientAmounts(),
)

data class LoggedExercise(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val minutes: Int,
    val kcal: Int,
    val day: String = FitDiary.today(),
)

data class SavedRecipe(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val items: List<LoggedMeal>,
)

data class FitGoals(
    val calories: Int = 2200,
    val protein: Int = 120,
    val carbs: Int = 220,
    val fat: Int = 70,
    val waterMl: Int = 2500,
)

object FitDiary {
    fun today(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("telos_fit_diary", Context.MODE_PRIVATE)

    fun loadMeals(context: Context): List<LoggedMeal> = decodeMeals(prefs(context).getString("meals", "[]"))

    fun saveMeals(context: Context, meals: List<LoggedMeal>) {
        prefs(context).edit().putString("meals", encodeMeals(meals)).apply()
    }

    fun loadExercises(context: Context): List<LoggedExercise> {
        val array = runCatching { JSONArray(prefs(context).getString("exercises", "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            LoggedExercise(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name"),
                minutes = o.optInt("minutes"),
                kcal = o.optInt("kcal"),
                day = o.optString("day").ifBlank { today() },
            )
        }
    }

    fun saveExercises(context: Context, items: List<LoggedExercise>) {
        val array = JSONArray()
        items.forEach { e ->
            array.put(
                JSONObject()
                    .put("id", e.id).put("name", e.name).put("minutes", e.minutes)
                    .put("kcal", e.kcal).put("day", e.day),
            )
        }
        prefs(context).edit().putString("exercises", array.toString()).apply()
    }

    fun loadRecipes(context: Context): List<SavedRecipe> {
        val array = runCatching { JSONArray(prefs(context).getString("recipes", "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            SavedRecipe(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name"),
                items = decodeMeals(o.optString("items", "[]")),
            )
        }
    }

    fun saveRecipes(context: Context, items: List<SavedRecipe>) {
        val array = JSONArray()
        items.forEach { r ->
            array.put(JSONObject().put("id", r.id).put("name", r.name).put("items", encodeMeals(r.items)))
        }
        prefs(context).edit().putString("recipes", array.toString()).apply()
    }

    fun loadGoals(context: Context): FitGoals {
        val p = prefs(context)
        return FitGoals(
            calories = p.getInt("calorie_goal", 2200),
            protein = p.getInt("protein_goal", 120),
            carbs = p.getInt("carbs_goal", 220),
            fat = p.getInt("fat_goal", 70),
            waterMl = p.getInt("water_goal", 2500),
        )
    }

    fun saveGoals(context: Context, goals: FitGoals) {
        prefs(context).edit()
            .putInt("calorie_goal", goals.calories)
            .putInt("protein_goal", goals.protein)
            .putInt("carbs_goal", goals.carbs)
            .putInt("fat_goal", goals.fat)
            .putInt("water_goal", goals.waterMl)
            .apply()
    }

    internal fun encodeMeals(meals: List<LoggedMeal>): String {
        val array = JSONArray()
        meals.forEach { m ->
            array.put(
                JSONObject()
                    .put("id", m.id).put("name", m.name).put("calories", m.calories)
                    .put("protein", m.protein.toDouble()).put("carbs", m.carbs.toDouble())
                    .put("fat", m.fat.toDouble()).put("category", m.category)
                    .put("grams", m.grams).put("fiber", m.fiber.toDouble())
                    .put("sugars", m.sugars.toDouble()).put("salt", m.salt.toDouble())
                    .put("supplement", m.isSupplement).put("dose", m.dose).put("day", m.day)
                    .put("micros", m.micros.toJson()),
            )
        }
        return array.toString()
    }

    internal fun decodeMeals(raw: String?): List<LoggedMeal> {
        val array = runCatching { JSONArray(raw ?: "[]") }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            LoggedMeal(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name"),
                calories = o.optInt("calories"),
                protein = o.optDouble("protein").toFloat(),
                carbs = o.optDouble("carbs").toFloat(),
                fat = o.optDouble("fat").toFloat(),
                category = o.optString("category", "snack"),
                grams = o.optInt("grams", 100),
                fiber = o.optDouble("fiber").toFloat(),
                sugars = o.optDouble("sugars").toFloat(),
                salt = o.optDouble("salt").toFloat(),
                isSupplement = o.optBoolean("supplement"),
                dose = o.optString("dose"),
                day = o.optString("day").ifBlank { today() },
                micros = NutrientAmounts.fromJson(o.optJSONObject("micros")),
            )
        }
    }

    fun loadBios(context: Context): List<BioEntry> {
        val array = runCatching { JSONArray(prefs(context).getString("bios", "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            BioEntry(
                day = o.optString("day").ifBlank { today() },
                glucose = o.optDouble("glucose").takeIf { it > 0 }?.toFloat(),
                systolic = o.optInt("sys").takeIf { it > 0 },
                diastolic = o.optInt("dia").takeIf { it > 0 },
                ketones = o.optDouble("ket").takeIf { it > 0 }?.toFloat(),
                note = o.optString("note"),
            )
        }
    }

    fun saveBios(context: Context, items: List<BioEntry>) {
        val array = JSONArray()
        items.forEach { b ->
            array.put(
                JSONObject().put("day", b.day)
                    .put("glucose", b.glucose?.toDouble() ?: 0.0)
                    .put("sys", b.systolic ?: 0).put("dia", b.diastolic ?: 0)
                    .put("ket", b.ketones?.toDouble() ?: 0.0).put("note", b.note),
            )
        }
        prefs(context).edit().putString("bios", array.toString()).apply()
    }

    fun fastingStart(context: Context): Long = prefs(context).getLong("fasting_start", 0L)

    fun setFastingStart(context: Context, start: Long) {
        prefs(context).edit().putLong("fasting_start", start).apply()
    }

    fun exercisePresetKcal(kind: String, minutes: Int): Int {
        val met = when (kind) {
            "run" -> 9.8f
            "cycle" -> 7.5f
            "weights" -> 6.0f
            "yoga" -> 3.0f
            "swim" -> 8.0f
            else -> 3.8f
        }
        return (met * 3.5f * 70f / 200f * minutes).toInt().coerceAtLeast(1)
    }
}
