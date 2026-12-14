package de.mm20.launcher2.ui.fit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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
    val age: Int = 30,
    val female: Boolean = false,
    val activity: String = "moderate",
    val useKj: Boolean = false,
    val weightGoalKg: Float = 0f,
    val breakfastShare: Int = 25,
    val lunchShare: Int = 35,
    val dinnerShare: Int = 25,
    val snackShare: Int = 15,
)

object FitDiary {
    fun today(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

    fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("telos_fit_diary", Context.MODE_PRIVATE)

    fun loadMeals(context: Context): List<LoggedMeal> = decodeMeals(prefs(context).getString("meals", "[]"))

    fun loadLibrary(context: Context): List<LoggedMeal> = decodeMeals(prefs(context).getString("library", "[]"))

    fun saveLibrary(context: Context, foods: List<LoggedMeal>) {
        prefs(context).edit().putString("library", encodeMeals(foods.take(200))).apply()
    }

    fun saveMeals(context: Context, meals: List<LoggedMeal>) {
        FitMealTransactions.replace(meals) {
            prefs(context).edit().putString("meals", encodeMeals(it)).apply()
        }
    }

    fun updateMeals(context: Context, change: (List<LoggedMeal>) -> List<LoggedMeal>): List<LoggedMeal> =
        FitMealTransactions.update(
            read = { loadMeals(context) },
            write = { prefs(context).edit().putString("meals", encodeMeals(it)).apply() },
            change = change,
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    fun mealChanges(context: Context): Flow<List<LoggedMeal>> = callbackFlow {
        val preferences = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "meals" || key == null) trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().mapLatest { withContext(Dispatchers.IO) { loadMeals(context) } }

    private fun preferenceChanges(context: Context, keys: Set<String>): Flow<Unit> = callbackFlow {
        val preferences = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in keys) trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun libraryChanges(context: Context): Flow<List<LoggedMeal>> =
        preferenceChanges(context, setOf("library"))
            .mapLatest { withContext(Dispatchers.IO) { loadLibrary(context) } }.distinctUntilChanged()

    /** The widget displays the calorie and water goals. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun widgetGoalChanges(context: Context): Flow<FitGoals> =
        preferenceChanges(context, setOf("calorie_goal", "water_goal"))
            .mapLatest { withContext(Dispatchers.IO) { loadGoals(context) } }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun weightChanges(context: Context): Flow<List<Pair<String, Float>>> =
        preferenceChanges(context, setOf("weights"))
            .mapLatest { withContext(Dispatchers.IO) { loadWeightLog(context) } }.distinctUntilChanged()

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
            age = p.getInt("age", 30),
            female = p.getBoolean("female", false),
            activity = p.getString("activity", "moderate") ?: "moderate",
            useKj = p.getBoolean("use_kj", false),
            weightGoalKg = p.getFloat("weight_goal", 0f),
            breakfastShare = p.getInt("share_bf", 25),
            lunchShare = p.getInt("share_lunch", 35),
            dinnerShare = p.getInt("share_dinner", 25),
            snackShare = p.getInt("share_snack", 15),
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

    // INVARIANT: shortcuts share one lazy-list key per logged meal, even if it is also a favorite.
    fun savedMealShortcuts(meals: List<LoggedMeal>, library: List<LoggedMeal>): List<LoggedMeal> =
        (favorites(library) + recents(meals)).distinctBy { it.id }

    fun exportCsv(meals: List<LoggedMeal>): String {
        val sb = StringBuilder("day,name,category,grams,kcal,protein,carbs,fat\n")
        meals.forEach { m ->
            sb.append("${m.day},${m.name.replace(',', ' ')},${m.category},${m.grams},${m.calories},${m.protein},${m.carbs},${m.fat}\n")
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
                    .put("micros", m.micros.toJson()).put("favorite", m.favorite),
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
                favorite = o.optBoolean("favorite"),
            )
        }
    }

    fun loadBios(context: Context): List<BioEntry> = decodeBios(prefs(context).getString("bios", "[]"))

    internal fun decodeBios(raw: String?): List<BioEntry> {
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            // INVARIANT: legacy zero meant missing; format 2 stores missing values as JSON null.
            val hasNullableValues = o.optInt("format") >= 2
            fun decimal(key: String): Float? {
                if (hasNullableValues && (!o.has(key) || o.isNull(key))) return null
                val value = o.optDouble(key)
                return value.takeIf { if (hasNullableValues) it >= 0 else it > 0 }?.toFloat()
            }
            fun integer(key: String): Int? {
                if (hasNullableValues && (!o.has(key) || o.isNull(key))) return null
                val value = o.optInt(key)
                return value.takeIf { if (hasNullableValues) it >= 0 else it > 0 }
            }
            BioEntry(
                day = o.optString("day").ifBlank { today() },
                glucose = decimal("glucose"),
                systolic = integer("sys"),
                diastolic = integer("dia"),
                ketones = decimal("ket"),
                bodyFat = decimal("bf"),
                note = o.optString("note"),
            )
        }
    }

    fun saveBios(context: Context, items: List<BioEntry>) {
        prefs(context).edit().putString("bios", encodeBios(items)).apply()
    }

    internal fun encodeBios(items: List<BioEntry>): String {
        val array = JSONArray()
        items.forEach { b ->
            array.put(
                JSONObject().put("day", b.day).put("format", 2)
                    .put("glucose", b.glucose?.toDouble() ?: JSONObject.NULL)
                    .put("sys", b.systolic ?: JSONObject.NULL).put("dia", b.diastolic ?: JSONObject.NULL)
                    .put("ket", b.ketones?.toDouble() ?: JSONObject.NULL)
                    .put("bf", b.bodyFat?.toDouble() ?: JSONObject.NULL).put("note", b.note),
            )
        }
        return array.toString()
    }

    fun fastingStart(context: Context): Long = prefs(context).getLong("fasting_start", 0L)

    fun setFastingStart(context: Context, start: Long) {
        prefs(context).edit().putLong("fasting_start", start).apply()
    }

    fun loadWater(context: Context, day: String = today()): Int =
        prefs(context).getInt("water_$day", 0)

    fun saveWater(context: Context, ml: Int, day: String = today()) {
        FitWaterCounter.set(ml) { prefs(context).edit().putInt("water_$day", it).apply() }
    }

    fun adjustWater(context: Context, delta: Int, day: String = today()): Int =
        FitWaterCounter.adjust(delta, { loadWater(context, day) }) {
            prefs(context).edit().putInt("water_$day", it).apply()
        }

    fun dayChanges(context: Context): Flow<String> = callbackFlow {
        val appContext = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { trySend(today()) }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        trySend(today())
        awaitClose { if (registered) runCatching { appContext.unregisterReceiver(receiver) } }
    }.distinctUntilChanged()

    fun waterChanges(context: Context): Flow<Int> {
        val changes = callbackFlow {
            val preferences = prefs(context)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key.startsWith("water_")) trySend(Unit)
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            trySend(Unit)
            awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }.conflate()
        return combine(dayChanges(context), changes) { day, _ -> loadWater(context, day) }
            .distinctUntilChanged()
    }

    fun loadSteps(context: Context, day: String = today()): Int =
        prefs(context).getInt("steps_$day", 0)

    internal fun stepChanges(context: Context): Flow<FitDailySteps> {
        val changes = callbackFlow {
            val preferences = prefs(context)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == "steps_${today()}") trySend(Unit)
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            trySend(Unit)
            awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }.conflate()
        return combine(dayChanges(context), changes) { day, _ -> FitDailySteps(day, loadSteps(context, day)) }
            .distinctUntilChanged()
    }

    fun saveSteps(context: Context, steps: Int, day: String = today()) {
        FitStepTotals.replace(steps) {
            prefs(context).edit().putInt("steps_$day", it)
                .remove("steps_sensor_kind_$day").remove("steps_sensor_total_$day")
                .remove("steps_sensor_timestamp_$day").remove("steps_sensor_boot_$day")
                .remove("steps_sensor_install_$day").remove("steps_sensor_session_$day").remove("steps_active_day")
                .remove("steps_active_timestamp").remove("steps_active_boot").remove("steps_active_install")
                .remove("steps_active_session").apply()
        }
    }

    fun recordStepCounter(context: Context, total: Float, timestampNanos: Long, day: String = today()): Int =
        FitStepTotals.counter(day, total, timestampNanos, SystemClock.elapsedRealtimeNanos(), stepBootCount(context),
            stepInstallationId(context), stepSessionId,
            { readStepSample(context, day) }, { writeStepSample(context, day, it) }).steps

    fun recordStepDetector(context: Context, timestampNanos: Long, day: String = today()): Int =
        FitStepTotals.detector(day, timestampNanos, SystemClock.elapsedRealtimeNanos(), stepBootCount(context),
            stepInstallationId(context), stepSessionId,
            { readStepSample(context, day) }, { writeStepSample(context, day, it) }).steps

    private fun readStepSample(context: Context, day: String): FitStepSample {
        val preferences = prefs(context)
        val total = preferences.getFloat("steps_sensor_total_$day", Float.NaN).takeIf { it.isFinite() }
        return FitStepSample(
            steps = preferences.getInt("steps_$day", 0),
            kind = preferences.getInt("steps_sensor_kind_$day", 0),
            sensorTotal = total,
            timestampNanos = preferences.getLong("steps_sensor_timestamp_$day", 0L),
            bootCount = preferences.getInt("steps_sensor_boot_$day", -1),
            installationId = preferences.getString("steps_sensor_install_$day", "").orEmpty(),
            sessionId = preferences.getString("steps_sensor_session_$day", "").orEmpty(),
            activeDay = preferences.getString("steps_active_day", "").orEmpty(),
            activeTimestampNanos = preferences.getLong("steps_active_timestamp", 0L),
            activeBootCount = preferences.getInt("steps_active_boot", -1),
            activeInstallationId = preferences.getString("steps_active_install", "").orEmpty(),
            activeSessionId = preferences.getString("steps_active_session", "").orEmpty(),
        )
    }

    private fun writeStepSample(context: Context, day: String, sample: FitStepSample) {
        val editor = prefs(context).edit()
            .putInt("steps_$day", sample.steps).putInt("steps_sensor_kind_$day", sample.kind)
            .putLong("steps_sensor_timestamp_$day", sample.timestampNanos)
            .putInt("steps_sensor_boot_$day", sample.bootCount)
            .putString("steps_sensor_install_$day", sample.installationId)
            .putString("steps_sensor_session_$day", sample.sessionId)
            .putString("steps_active_day", sample.activeDay).putLong("steps_active_timestamp", sample.activeTimestampNanos)
            .putInt("steps_active_boot", sample.activeBootCount).putString("steps_active_install", sample.activeInstallationId)
            .putString("steps_active_session", sample.activeSessionId)
        if (sample.sensorTotal == null) editor.remove("steps_sensor_total_$day")
        else editor.putFloat("steps_sensor_total_$day", sample.sensorTotal)
        editor.apply()
    }

    private val stepSessionId = UUID.randomUUID().toString()
    @Volatile private var cachedStepInstallationId: String? = null
    private fun stepInstallationId(context: Context): String = cachedStepInstallationId ?: synchronized(FitStepTotals) {
        cachedStepInstallationId ?: runCatching {
            val atomic = AtomicFile(File(context.noBackupFilesDir, "fit-step-installation-id"))
            if (!atomic.baseFile.exists()) {
                val id = UUID.randomUUID().toString()
                val stream = atomic.startWrite()
                try {
                    stream.write(id.toByteArray(Charsets.US_ASCII))
                    atomic.finishWrite(stream)
                } catch (error: Exception) {
                    atomic.failWrite(stream)
                    throw error
                }
            }
            check(atomic.baseFile.length() == 36L)
            val id = atomic.openRead().bufferedReader(Charsets.US_ASCII).use { it.readText() }
            check(UUID.fromString(id).toString() == id)
            id
        }.getOrDefault(stepSessionId).also { cachedStepInstallationId = it }
    }

    @Volatile private var cachedStepBootCount: Int? = null
    private fun stepBootCount(context: Context): Int = cachedStepBootCount ?: synchronized(FitStepTotals) {
        cachedStepBootCount ?: runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1).also { cachedStepBootCount = it }
    }

    fun loadWeightLog(context: Context): List<Pair<String, Float>> {
        val array = runCatching { JSONArray(prefs(context).getString("weights", "[]")) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            o.optString("day") to o.optDouble("kg").toFloat()
        }
    }

    fun saveWeight(context: Context, kg: Float, day: String = today()) {
        val items = loadWeightLog(context).filterNot { it.first == day } + (day to kg)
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
        val ordered = weights.sortedBy { it.first }
        if (ordered.size < 2) return avgIntake.coerceIn(1200, 4500)
        val span = ordered.takeLast(2)
        val n = days.size.coerceAtLeast(1)
        val deltaKcal = ((span[0].second - span[1].second) * 7700f / n).toInt()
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
