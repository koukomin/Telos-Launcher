package de.mm20.launcher2.ui.fit

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class FitTab { Dashboard, Nutrition, Sources }

data class MedicationItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val dosage: String,
    val time: String,
    val taken: Boolean = false
)

class FitViewModel : ViewModel(), SensorEventListener {
    val selectedTab = mutableStateOf(FitTab.Dashboard)

    private val _steps = MutableStateFlow(0)
    val steps: StateFlow<Int> = _steps.asStateFlow()

    private val _heartRate = MutableStateFlow<Int?>(null)
    val heartRate: StateFlow<Int?> = _heartRate.asStateFlow()

    private val _sleepHours = MutableStateFlow<Float?>(null)
    val sleepHours: StateFlow<Float?> = _sleepHours.asStateFlow()

    private val _waterIntake = MutableStateFlow(0)
    val waterIntake: StateFlow<Int> = _waterIntake.asStateFlow()

    private val _weight = MutableStateFlow<Float?>(null)
    val weight: StateFlow<Float?> = _weight.asStateFlow()

    private val _heightCm = MutableStateFlow<Float?>(null)
    val heightCm: StateFlow<Float?> = _heightCm.asStateFlow()

    private val _loggedMeals = MutableStateFlow<List<LoggedMeal>>(emptyList())
    val loggedMeals: StateFlow<List<LoggedMeal>> = _loggedMeals.asStateFlow()

    private val _medications = MutableStateFlow<List<MedicationItem>>(emptyList())
    val medications: StateFlow<List<MedicationItem>> = _medications.asStateFlow()

    private val _exercises = MutableStateFlow<List<LoggedExercise>>(emptyList())
    val exercises: StateFlow<List<LoggedExercise>> = _exercises.asStateFlow()

    private val _recipes = MutableStateFlow<List<SavedRecipe>>(emptyList())
    val recipes: StateFlow<List<SavedRecipe>> = _recipes.asStateFlow()

    private val _goals = MutableStateFlow(FitGoals())
    val goals: StateFlow<FitGoals> = _goals.asStateFlow()

    private val _bios = MutableStateFlow<List<BioEntry>>(emptyList())
    val bios: StateFlow<List<BioEntry>> = _bios.asStateFlow()

    private val _fastingStart = MutableStateFlow(0L)
    val fastingStart: StateFlow<Long> = _fastingStart.asStateFlow()

    private val _dozen = MutableStateFlow<Map<String, Int>>(emptyMap())
    val dozen: StateFlow<Map<String, Int>> = _dozen.asStateFlow()

    private val _cycleTrackerEnabled = MutableStateFlow(false)
    val cycleTrackerEnabled: StateFlow<Boolean> = _cycleTrackerEnabled.asStateFlow()

    private val _lastPeriodDateMillis = MutableStateFlow(0L)
    val lastPeriodDateMillis: StateFlow<Long> = _lastPeriodDateMillis.asStateFlow()

    private val _cycleLengthDays = MutableStateFlow(28)
    val cycleLengthDays: StateFlow<Int> = _cycleLengthDays.asStateFlow()

    private val _isHealthConnectAvailable = MutableStateFlow(false)
    val isHealthConnectAvailable: StateFlow<Boolean> = _isHealthConnectAvailable.asStateFlow()

    private val _healthConnectSynced = MutableStateFlow(false)
    val healthConnectSynced: StateFlow<Boolean> = _healthConnectSynced.asStateFlow()

    private val _calories = MutableStateFlow<Long?>(null)
    val calories: StateFlow<Long?> = _calories.asStateFlow()
    private val _distanceKm = MutableStateFlow<Double?>(null)
    val distanceKm: StateFlow<Double?> = _distanceKm.asStateFlow()
    private val _needsHealthPermission = MutableStateFlow(false)
    val needsHealthPermission: StateFlow<Boolean> = _needsHealthPermission.asStateFlow()

    private var sensorManager: SensorManager? = null
    private var sensorContext: Context? = null
    private var sensorDay: String? = null
    private var deviceSteps = 0
    private val deviceStepCounter = FitStepCounter()
    private val stepCounter = FitStepCounter()
    private var healthRequest: Job? = null
    private val healthRequestGate = FitHealthRequestGate()

    private var lastWaterDelta = 0
    private var lastWaterDay: String? = null

    fun addWater(amount: Int = 250, context: Context? = null) {
        val day = FitDiary.today()
        lastWaterDelta = amount
        lastWaterDay = day
        _waterIntake.value = context?.let { FitDiary.adjustWater(it, amount, day) }
            ?: (_waterIntake.value + amount).coerceAtLeast(0)
    }

    fun undoWater(context: Context? = null) {
        if (lastWaterDelta == 0) return
        val day = FitDiary.today()
        if (lastWaterDay == day) {
            _waterIntake.value = context?.let { FitDiary.adjustWater(it, -lastWaterDelta, day) }
                ?: (_waterIntake.value - lastWaterDelta).coerceAtLeast(0)
        } else {
            context?.let { _waterIntake.value = FitDiary.loadWater(it, day) }
        }
        lastWaterDelta = 0
        lastWaterDay = null
    }

    fun resetWater(context: Context? = null) {
        _waterIntake.value = 0
        lastWaterDelta = 0
        lastWaterDay = null
        context?.let { FitDiary.saveWater(it, 0) }
    }

    internal fun updateWaterFromStorage(ml: Int) { _waterIntake.value = ml }

    fun toggleMedication(id: String) {
        _medications.value = _medications.value.map {
            if (it.id == id) it.copy(taken = !it.taken) else it
        }
    }

    fun setHeightAndWeight(heightCm: Float, weightKg: Float, context: Context? = null) {
        _heightCm.value = heightCm
        _weight.value = weightKg
        context?.let { FitDiary.saveWeight(it, weightKg) }
    }

    fun setCycleTrackerEnabled(enabled: Boolean) {
        _cycleTrackerEnabled.value = enabled
    }

    fun logPeriodStart(timeMillis: Long = System.currentTimeMillis()) {
        _lastPeriodDateMillis.value = timeMillis
    }

    fun todaysMeals(): List<LoggedMeal> = _loggedMeals.value.filter { it.day == FitDiary.today() && !it.isSupplement }

    fun todaysSupplements(): List<LoggedMeal> = _loggedMeals.value.filter { it.day == FitDiary.today() && it.isSupplement }

    fun todaysExercises(): List<LoggedExercise> = _exercises.value.filter { it.day == FitDiary.today() }

    fun addMeal(meal: LoggedMeal, context: Context? = null) {
        _loggedMeals.value = context?.let { FitDiary.updateMeals(it) { meals -> meals + meal } }
            ?: (_loggedMeals.value + meal)
    }

    fun removeMeal(id: String, context: Context? = null) {
        _loggedMeals.value = context?.let { FitDiary.updateMeals(it) { meals -> meals.filterNot { meal -> meal.id == id } } }
            ?: _loggedMeals.value.filterNot { it.id == id }
    }

    internal fun updateMealsFromStorage(meals: List<LoggedMeal>) { _loggedMeals.value = meals }

    fun bumpDozen(id: String, delta: Int, context: Context? = null) {
        _dozen.value = FitDozen.bump(_dozen.value, id, delta)
        context?.let { FitDozen.save(it, FitDiary.today(), _dozen.value) }
    }

    fun toggleFavorite(name: String, context: Context? = null) {
        val lib = context?.let { FitDiary.loadLibrary(it) }.orEmpty().toMutableList()
        val i = lib.indexOfFirst { it.name.equals(name, true) }
        if (i >= 0) lib[i] = lib[i].copy(favorite = !lib[i].favorite)
        else _loggedMeals.value.firstOrNull { it.name.equals(name, true) }?.let { lib += it.copy(favorite = true) }
        context?.let { FitDiary.saveLibrary(it, lib) }
    }

    fun addExercise(item: LoggedExercise, context: Context? = null) {
        _exercises.value = _exercises.value + item
        context?.let { FitDiary.saveExercises(it, _exercises.value) }
    }

    fun removeExercise(id: String, context: Context? = null) {
        _exercises.value = _exercises.value.filterNot { it.id == id }
        context?.let { FitDiary.saveExercises(it, _exercises.value) }
    }

    fun saveRecipe(name: String, context: Context? = null) {
        val items = context?.let { ctx ->
            FitDiary.loadMeals(ctx).filter { it.day == FitDiary.today() && !it.isSupplement }
        } ?: todaysMeals()
        if (items.isEmpty() || name.isBlank()) return
        _recipes.value = _recipes.value + SavedRecipe(name = name.trim(), items = items.map { it.copy(id = java.util.UUID.randomUUID().toString(), day = FitDiary.today()) })
        context?.let { FitDiary.saveRecipes(it, _recipes.value) }
    }

    fun applyRecipe(recipe: SavedRecipe, context: Context? = null) {
        val day = FitDiary.today()
        val additions = recipe.items.map { it.copy(id = java.util.UUID.randomUUID().toString(), day = day) }
        _loggedMeals.value = context?.let { FitDiary.updateMeals(it) { meals -> meals + additions } }
            ?: (_loggedMeals.value + additions)
    }

    fun setGoals(goals: FitGoals, context: Context? = null) {
        _goals.value = goals.copy(
            calories = goals.calories.coerceIn(800, 6000),
            protein = goals.protein.coerceIn(20, 400),
            carbs = goals.carbs.coerceIn(40, 600),
            fat = goals.fat.coerceIn(20, 200),
            waterMl = goals.waterMl.coerceIn(500, 6000),
            age = goals.age.coerceIn(12, 100),
            breakfastShare = goals.breakfastShare.coerceIn(5, 70),
            lunchShare = goals.lunchShare.coerceIn(5, 70),
            dinnerShare = goals.dinnerShare.coerceIn(5, 70),
            snackShare = goals.snackShare.coerceIn(5, 70),
        )
        context?.let { FitDiary.saveGoals(it, _goals.value) }
    }

    fun setCalorieGoal(context: Context, kcal: Int) {
        setGoals(_goals.value.copy(calories = kcal), context)
    }

    fun copyYesterday(context: Context? = null) {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        val yesterday = FitDiary.today(cal.timeInMillis)
        val today = FitDiary.today()
        fun copyMeals(meals: List<LoggedMeal>): List<LoggedMeal> {
            val copies = meals.filter { it.day == yesterday }.map { it.copy(id = java.util.UUID.randomUUID().toString(), day = today) }
            return if (copies.isEmpty()) meals else meals + copies
        }
        _loggedMeals.value = context?.let { FitDiary.updateMeals(it, ::copyMeals) } ?: copyMeals(_loggedMeals.value)
    }

    fun exportDiary(asCsv: Boolean): String =
        if (asCsv) FitDiary.exportCsv(_loggedMeals.value) else FitDiary.exportJson(_loggedMeals.value, _exercises.value)

    fun toggleFasting(context: Context? = null) {
        val next = if (_fastingStart.value == 0L) System.currentTimeMillis() else 0L
        _fastingStart.value = next
        context?.let { FitDiary.setFastingStart(it, next) }
    }

    fun saveBio(entry: BioEntry, context: Context? = null) {
        _bios.value = _bios.value.filterNot { it.day == entry.day } + entry
        context?.let { FitDiary.saveBios(it, _bios.value) }
    }

    private fun loadDiary(context: Context) {
        _loggedMeals.value = FitDiary.loadMeals(context)
        _exercises.value = FitDiary.loadExercises(context)
        _recipes.value = FitDiary.loadRecipes(context)
        _goals.value = FitDiary.loadGoals(context)
        _bios.value = FitDiary.loadBios(context)
        val storedWater = FitDiary.loadWater(context)
        _waterIntake.value = storedWater
        _weight.value = FitDiary.loadWeightLog(context).maxByOrNull { it.first }?.second
        val storedSteps = FitDiary.loadSteps(context)
        if (storedSteps > _steps.value) _steps.value = storedSteps
        _fastingStart.value = FitDiary.fastingStart(context)
        _dozen.value = FitDozen.load(context, FitDiary.today())
        _medications.value = todaysSupplements().map {
            MedicationItem(id = it.id, name = it.name, dosage = it.dose.ifBlank { "${it.grams} g" }, time = "", taken = true)
        }
    }

    fun startDeviceSensorStepTracking(context: Context) {
        try {
            sensorContext = context.applicationContext
            if (sensorManager != null) return
            val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val stepSensor = manager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
                ?: manager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
            if (manager != null && stepSensor != null && manager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_UI)) {
                sensorManager = manager
            }
        } catch (_: Exception) {}
    }

    private fun ensureStepDay(day: String) {
        if (sensorDay == day) return
        sensorDay = day
        deviceSteps = sensorContext?.let { FitDiary.loadSteps(it, day) } ?: 0
        _steps.value = deviceSteps
        _heartRate.value = null
        _sleepHours.value = null
        _calories.value = null
        _distanceKm.value = null
        _healthConnectSynced.value = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        val today = FitDiary.today()
        ensureStepDay(today)
        if (ev.sensor.type == Sensor.TYPE_STEP_COUNTER) {
            val totalSteps = ev.values.firstOrNull() ?: return
            val deviceCount = deviceStepCounter.count(today, totalSteps, deviceSteps)
            deviceSteps = sensorContext?.let { ctx ->
                runCatching { FitDiary.recordSteps(ctx, deviceCount, today) }.getOrDefault(deviceCount)
            } ?: deviceCount
            if (deviceSteps > deviceCount) deviceStepCounter.syncKnown(today, deviceSteps)
            val currentDailySteps = stepCounter.count(today, totalSteps, _steps.value)
            if (deviceSteps > currentDailySteps) stepCounter.syncKnown(today, deviceSteps)
            val latest = maxOf(deviceSteps, currentDailySteps)
            if (latest > _steps.value) {
                _steps.value = latest
            }
        } else if (ev.sensor.type == Sensor.TYPE_STEP_DETECTOR) {
            val nextDevice = (deviceSteps.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            deviceSteps = sensorContext?.let { ctx ->
                runCatching { FitDiary.recordSteps(ctx, nextDevice, today) }.getOrDefault(nextDevice)
            } ?: nextDevice
            val nextVisible = (_steps.value.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            _steps.value = maxOf(deviceSteps, nextVisible)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun loadHealthConnectData(context: Context) {
        val appContext = context.applicationContext
        sensorContext = appContext
        val requestDay = FitDiary.today()
        ensureStepDay(requestDay)
        startDeviceSensorStepTracking(appContext)
        loadDiary(appContext)
        _heartRate.value = null
        _sleepHours.value = null
        _calories.value = null
        _distanceKm.value = null
        val request = healthRequestGate.begin(requestDay)
        healthRequest?.cancel()
        healthRequest = viewModelScope.launch(Dispatchers.IO) {
            try {
                val available = FitHealthHub.sdkAvailable(appContext)
                if (!available) {
                    withContext(Dispatchers.Main) {
                        if (healthRequestGate.accepts(request, FitDiary.today())) {
                            _isHealthConnectAvailable.value = false
                            _healthConnectSynced.value = false
                            _needsHealthPermission.value = false
                        }
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    if (healthRequestGate.accepts(request, FitDiary.today())) {
                        _isHealthConnectAvailable.value = true
                    }
                }
                val granted = FitHealthHub.grantedPermissions(appContext)
                val missing = FitHealthHub.readPermissions.any { it !in granted }
                if (missing) {
                    withContext(Dispatchers.Main) {
                        if (healthRequestGate.accepts(request, FitDiary.today())) {
                            _isHealthConnectAvailable.value = true
                            _needsHealthPermission.value = true
                            _healthConnectSynced.value = false
                        }
                    }
                    return@launch
                }
                val day = FitHealthHub.readToday(appContext)
                withContext(Dispatchers.Main) {
                    if (!healthRequestGate.accepts(request, FitDiary.today())) return@withContext
                    _isHealthConnectAvailable.value = true
                    _needsHealthPermission.value = false
                    day.steps?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt()?.let { steps ->
                        if (steps > _steps.value) {
                            _steps.value = steps
                            stepCounter.syncKnown(requestDay, steps)
                        }
                    }
                    _heartRate.value = day.heartRateBpm?.toInt()
                    _sleepHours.value = day.sleepHours
                    day.weightKg?.let { _weight.value = it.toFloat() }
                    _calories.value = day.caloriesKcal
                    _distanceKm.value = day.distanceMeters?.div(1000.0)
                    _healthConnectSynced.value = day.steps != null || day.caloriesKcal != null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    if (healthRequestGate.accepts(request, FitDiary.today())) {
                        _healthConnectSynced.value = false
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        healthRequest?.cancel()
        runCatching { sensorManager?.unregisterListener(this) }
        sensorContext = null
    }
}
