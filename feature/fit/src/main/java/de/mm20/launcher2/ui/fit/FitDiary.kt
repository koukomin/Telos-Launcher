package de.mm20.launcher2.ui.fit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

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
    val favorite: Boolean = false,
    val facts: Map<String, Float>? = null,
    val source: String? = null,
    val catalogId: String? = null,
    val servingGrams: Double = grams.toDouble(),
    val household: FitHouseholdServing? = null,
    val recipePortion: Boolean = false,
)

data class LoggedExercise(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val minutes: Int,
    val kcal: Int,
    val day: String = FitDiary.today(),
    val kind: String? = null,
    val endedAt: Long? = null,
)

data class SavedRecipe(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val items: List<LoggedMeal>,
    val yieldGrams: Double? = null,
    val servings: Int = 1,
)

@kotlinx.serialization.Serializable
data class FitGoals(
    val calories: Int = 2200,
    val protein: Int = 120,
    val carbs: Int = 220,
    val fat: Int = 70,
    val waterMl: Int = 2500,
    val age: Int = 30,
    val female: Boolean = false,
    val activity: String = "moderate",
    val useKj: Boolean = false,
    val weightGoalKg: Float = 0f,
    val breakfastShare: Int = 25,
    val lunchShare: Int = 35,
    val dinnerShare: Int = 25,
    val snackShare: Int = 15,
    val stepGoal: Int = 10_000,
)

object FitDiary {
    fun today(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("telos_fit_diary", Context.MODE_PRIVATE)

    internal fun medicationPrefs(context: Context) =
        context.applicationContext.getSharedPreferences("telos_fit_medications", Context.MODE_PRIVATE)

    fun loadMedications(context: Context): List<MedicationItem> =
        decodeMedications(medicationPrefs(context).getString("medications", null))

    internal fun saveMedications(context: Context, items: List<MedicationItem>, history: List<FitMedEvent>) {
        medicationPrefs(context).edit().putString("medications", encodeMedications(items))
            .putString("history", encodeMedEvents(history)).apply()
    }

    internal fun loadMedEvents(context: Context): List<FitMedEvent> {
        val saved = medicationPrefs(context).getString("history", null)
        if (saved != null) return runCatching { decodeMedEvents(saved) }.getOrDefault(emptyList())
        return loadMedications(context).mapNotNull { item ->
            item.takenDay?.let { FitMedEvent(item.id, item.name, it, FitMedOutcome.Taken) }
        }
    }

    internal fun encodeMedEvents(events: List<FitMedEvent>): String = JSONArray().apply {
        events.forEach { item ->
            put(JSONObject().put("medicationId", item.medicationId).put("name", item.name)
                .put("day", item.day).put("outcome", item.outcome.name))
        }
    }.toString()

    internal fun decodeMedEvents(raw: String): List<FitMedEvent> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val state = FitMedOutcome.entries.firstOrNull { it.name == item.optString("outcome") } ?: return@mapNotNull null
            val id = item.optString("medicationId").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val name = item.optString("name").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val day = item.optString("day").takeIf(String::isNotBlank) ?: return@mapNotNull null
            FitMedEvent(id, name, day, state)
        }
    }

    internal fun encodeMedications(items: List<MedicationItem>): String = JSONArray().apply {
        items.forEach { item ->
            put(JSONObject().put("id", item.id).put("name", item.name)
                .put("dosage", item.dosage).put("time", item.time).put("takenDay", item.takenDay)
                .put("reminderMinute", item.reminderMinute))
        }
    }.toString()

    internal fun decodeMedications(raw: String?): List<MedicationItem> {
        val array = runCatching { JSONArray(raw ?: "[]") }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").takeIf(String::isNotBlank) ?: return@mapNotNull null
            MedicationItem(
                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = name,
                dosage = item.optString("dosage"),
                time = item.optString("time"),
                takenDay = item.optString("takenDay").takeIf(String::isNotBlank),
                reminderMinute = item.optInt("reminderMinute", -1).takeIf { it in 0..1439 },
            )
        }
    }

    internal fun decodeExercises(raw: String): List<LoggedExercise> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            LoggedExercise(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name"),
                minutes = o.optInt("minutes"),
                kcal = o.optInt("kcal"),
                day = o.optString("day").ifBlank { today() },
                kind = o.optString("kind").takeIf(String::isNotBlank),
                endedAt = o.optLong("endedAt").takeIf { it > 0 },
            )
        }
    }

    internal fun encodeExercises(items: List<LoggedExercise>): String {
        val array = JSONArray()
        items.forEach { e ->
            array.put(
                JSONObject()
                    .put("id", e.id).put("name", e.name).put("minutes", e.minutes)
                    .put("kcal", e.kcal).put("day", e.day).put("kind", e.kind).put("endedAt", e.endedAt),
            )
        }
        return array.toString()
    }

    internal fun decodeRecipes(raw: String): List<SavedRecipe> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val ingredients = o.optString("items", "[]")
            val items = decodeMeals(ingredients)
            check(JSONArray(ingredients).length() == items.size) { "Fit recipe ingredients could not be read" }
            SavedRecipe(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name"),
                items = items,
                yieldGrams = o.optDouble("yieldGrams").takeIf { it.isFinite() && it > 0.0 },
                servings = o.optInt("servings", 1).coerceAtLeast(1),
            )
        }
    }

    internal fun encodeRecipes(items: List<SavedRecipe>): String {
        val array = JSONArray()
        items.forEach { r ->
            array.put(JSONObject().put("id", r.id).put("name", r.name).put("items", encodeMeals(r.items))
                .put("yieldGrams", r.yieldGrams).put("servings", r.servings))
        }
        return array.toString()
    }

    fun loadGoals(context: Context): FitGoals {
        val p = prefs(context)
        return FitGoals(
            calories = p.getInt("calorie_goal", 2200).coerceIn(800, 6000),
            protein = p.getInt("protein_goal", 120).coerceIn(20, 400),
            carbs = p.getInt("carbs_goal", 220).coerceIn(40, 600),
            fat = p.getInt("fat_goal", 70).coerceIn(20, 200),
            waterMl = p.getInt("water_goal", 2500).coerceIn(500, 6000),
            age = p.getInt("age", 30).coerceIn(12, 100),
            female = p.getBoolean("female", false),
            activity = p.getString("activity", "moderate") ?: "moderate",
            useKj = p.getBoolean("use_kj", false),
            weightGoalKg = p.getFloat("weight_goal", 0f),
            breakfastShare = p.getInt("share_bf", 25).coerceIn(5, 70),
            lunchShare = p.getInt("share_lunch", 35).coerceIn(5, 70),
            dinnerShare = p.getInt("share_dinner", 25).coerceIn(5, 70),
            snackShare = p.getInt("share_snack", 15).coerceIn(5, 70),
            stepGoal = p.getInt("step_goal", 10_000).coerceIn(500, 100_000),
        )
    }

    fun saveGoals(context: Context, goals: FitGoals) {
        prefs(context).edit()
            .putInt("calorie_goal", goals.calories)
            .putInt("protein_goal", goals.protein)
            .putInt("carbs_goal", goals.carbs)
            .putInt("fat_goal", goals.fat)
            .putInt("water_goal", goals.waterMl)
            .putInt("age", goals.age)
            .putBoolean("female", goals.female)
            .putString("activity", goals.activity)
            .putBoolean("use_kj", goals.useKj)
            .putFloat("weight_goal", goals.weightGoalKg)
            .putInt("share_bf", goals.breakfastShare)
            .putInt("share_lunch", goals.lunchShare)
            .putInt("share_dinner", goals.dinnerShare)
            .putInt("share_snack", goals.snackShare)
            .putInt("step_goal", goals.stepGoal.coerceIn(500, 100_000))
            .apply()
    }

    fun exportJson(meals: List<LoggedMeal>, exercises: List<LoggedExercise>): String {
        val o = JSONObject()
        o.put("meals", JSONArray(encodeMeals(meals)))
        val ex = JSONArray()
        exercises.forEach { e ->
            ex.put(JSONObject().put("name", e.name).put("minutes", e.minutes).put("kcal", e.kcal).put("day", e.day))
        }
        o.put("exercises", ex)
        return o.toString(2)
    }

    fun recents(meals: List<LoggedMeal>, limit: Int = 8): List<LoggedMeal> =
        meals.filter { !it.isSupplement }.asReversed().distinctBy { it.name.lowercase() }.take(limit)

    fun frequent(meals: List<LoggedMeal>, limit: Int = 8): List<LoggedMeal> =
        meals.filter { !it.isSupplement }.groupBy { it.name.lowercase() }
            .values.sortedByDescending { it.size }.take(limit).map { it.last() }

    fun favorites(library: List<LoggedMeal>): List<LoggedMeal> = library.filter { it.favorite }

    fun exportCsv(meals: List<LoggedMeal>): String {
        // Quote every text field (names may contain commas, quotes or newlines)
        // and neutralise spreadsheet formulas in user/catalog text.
        fun field(text: String): String {
            val safe = if (text.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
            return "\"" + safe.replace("\"", "\"\"") + "\""
        }
        val sb = StringBuilder("day,name,category,grams,kcal,protein,carbs,fat\n")
        meals.forEach { m ->
            val serving = if (m.servingGrams == m.grams.toDouble()) m.grams.toString() else m.servingGrams.toString()
            sb.append("${field(m.day)},${field(m.name)},${field(m.category)},$serving,${m.calories},${m.protein},${m.carbs},${m.fat}\n")
        }
        return sb.toString()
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
                    .put("micros", m.micros.toJson()).put("favorite", m.favorite)
                    .put("facts", m.facts?.let { JSONObject(it) })
                    .put("source", m.source).put("catalogId", m.catalogId)
                    .put("servingGrams", m.servingGrams)
                    .put("householdName", m.household?.name).put("householdGrams", m.household?.grams)
                    .put("recipePortion", m.recipePortion),
            )
        }
        return array.toString()
    }

    internal fun decodeMeals(raw: String?): List<LoggedMeal> {
        val array = runCatching { JSONArray(raw ?: "[]") }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            fun amount(key: String): Float =
                o.optDouble(key, 0.0).toFloat().takeIf { it.isFinite() && it >= 0f } ?: 0f
            LoggedMeal(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name"),
                calories = o.optInt("calories").coerceAtLeast(0),
                protein = amount("protein"),
                carbs = amount("carbs"),
                fat = amount("fat"),
                category = o.optString("category", "snack"),
                grams = o.optInt("grams", 100).coerceAtLeast(1),
                fiber = amount("fiber"),
                sugars = amount("sugars"),
                salt = amount("salt"),
                isSupplement = o.optBoolean("supplement"),
                dose = o.optString("dose"),
                day = o.optString("day").ifBlank { today() },
                micros = NutrientAmounts.fromJson(o.optJSONObject("micros")),
                favorite = o.optBoolean("favorite"),
                facts = o.optJSONObject("facts")?.let { facts ->
                    facts.keys().asSequence().mapNotNull { key ->
                        facts.optDouble(key).toFloat().takeIf { it.isFinite() && it >= 0f }?.let { key to it }
                    }.toMap()
                },
                source = o.optString("source").takeIf(String::isNotBlank),
                catalogId = o.optString("catalogId").takeIf(String::isNotBlank),
                servingGrams = o.optDouble("servingGrams").takeIf { it.isFinite() && it > 0.0 }
                    ?: o.optInt("grams", 100).coerceAtLeast(1).toDouble(),
                household = o.optString("householdName").takeIf { it.isNotBlank() || o.optBoolean("recipePortion") }?.let { name ->
                    o.optDouble("householdGrams").takeIf { it.isFinite() && it > 0.0 }?.let { FitHouseholdServing(name, it) }
                },
                recipePortion = o.optBoolean("recipePortion"),
            )
        }
    }

    fun loadBios(context: Context): List<BioEntry> {
        val array = runCatching { JSONArray(prefs(context).getString("bios", "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            BioEntry(
                day = o.optString("day").ifBlank { today() },
                glucose = o.optDouble("glucose").takeIf { it.isFinite() && it > 0 }?.toFloat(),
                systolic = o.optInt("sys").takeIf { it in 1..400 },
                diastolic = o.optInt("dia").takeIf { it in 1..300 },
                ketones = o.optDouble("ket").takeIf { it.isFinite() && it > 0 }?.toFloat(),
                bodyFat = o.optDouble("bf").takeIf { it.isFinite() && it > 0 && it <= 100 }?.toFloat(),
                note = o.optString("note"),
            )
        }
    }

    fun saveBios(context: Context, items: List<BioEntry>) {
        val array = JSONArray()
        // JSONObject rejects NaN/Infinity; drop non-finite readings instead of crashing.
        items.map { b -> b.copy(
            glucose = b.glucose?.takeIf { it.isFinite() && it > 0 },
            ketones = b.ketones?.takeIf { it.isFinite() && it > 0 },
            bodyFat = b.bodyFat?.takeIf { it.isFinite() && it > 0 && it <= 100 },
        ) }.forEach { b ->
            array.put(
                JSONObject().put("day", b.day)
                    .put("glucose", b.glucose?.toDouble() ?: 0.0)
                    .put("sys", b.systolic ?: 0).put("dia", b.diastolic ?: 0)
                    .put("ket", b.ketones?.toDouble() ?: 0.0)
                    .put("bf", b.bodyFat?.toDouble() ?: 0.0).put("note", b.note),
            )
        }
        prefs(context).edit().putString("bios", array.toString()).apply()
    }

    fun fastingStart(context: Context): Long = prefs(context).getLong("fasting_start", 0L)

    fun setFastingStart(context: Context, start: Long) {
        prefs(context).edit().putLong("fasting_start", start).apply()
    }

    fun loadWater(context: Context, day: String = today()): Int =
        prefs(context).getInt("water_$day", 0)

    fun saveWater(context: Context, ml: Int, day: String = today()) {
        prefs(context).edit().putInt("water_$day", ml.coerceAtLeast(0)).apply()
    }

    fun loadSteps(context: Context, day: String = today()): Int =
        prefs(context).getInt("steps_$day", 0)

    fun saveSteps(context: Context, steps: Int, day: String = today()) {
        prefs(context).edit().putInt("steps_$day", steps.coerceAtLeast(0)).apply()
    }

    fun loadWeightLog(context: Context): List<Pair<String, Float>> {
        val array = runCatching { JSONArray(prefs(context).getString("weights", "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val day = o.optString("day").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val kg = o.optDouble("kg").takeIf { it.isFinite() && it in 1.0..500.0 } ?: return@mapNotNull null
            day to kg.toFloat()
        }
    }

    fun saveWeight(context: Context, kg: Float, day: String = today()) {
        if (!kg.isFinite() || kg !in 1f..500f) return
        val items = (loadWeightLog(context).filterNot { it.first == day } + (day to kg)).sortedBy { it.first }
        val array = JSONArray()
        items.takeLast(60).forEach { (d, w) ->
            array.put(JSONObject().put("day", d).put("kg", w.toDouble()))
        }
        prefs(context).edit().putString("weights", array.toString()).apply()
    }

    /**
     * Rolling expenditure from intake and weight change (kg × 7700 kcal / days).
     * INVARIANT: Needs at least two weigh-ins and matching intake days; otherwise returns average intake.
     */
    fun adaptiveExpenditure(intakeByDay: Map<String, Int>, weights: List<Pair<String, Float>>): Int {
        val days = intakeByDay.keys.sorted().takeLast(7)
        if (days.isEmpty()) return 2200
        val avgIntake = days.map { intakeByDay[it] ?: 0 }.average().toInt()
        val ordered = weights.filter { it.second.isFinite() && it.second > 0f }.sortedBy { it.first }
        if (ordered.size < 2) return avgIntake.coerceIn(1200, 4500)
        val span = ordered.takeLast(2)
        // Divide by the real time between weigh-ins, not by the number of
        // logged intake days (two weigh-ins a month apart are not a week).
        val spanDays = runCatching {
            java.time.temporal.ChronoUnit.DAYS.between(
                java.time.LocalDate.parse(span[0].first), java.time.LocalDate.parse(span[1].first),
            )
        }.getOrDefault(0L)
        if (spanDays < 1L) return avgIntake.coerceIn(1200, 4500)
        val deltaKcal = ((span[0].second - span[1].second) * 7700f / spanDays).toInt()
        return (avgIntake + deltaKcal).coerceIn(1200, 4500)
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
        return (met * 3.5f * 70f / 200f * minutes).roundToInt().coerceAtLeast(1)
    }
}
