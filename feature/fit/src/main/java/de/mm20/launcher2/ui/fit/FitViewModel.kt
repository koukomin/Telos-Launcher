package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthHub
import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.services.health.FitConnection
import de.mm20.launcher2.services.health.FitMedicalAccess
import de.mm20.launcher2.services.health.FitHealthSharing

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class FitTab { Dashboard, Activity, Nutrition, Trends, Sources }

data class MedicationItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val dosage: String,
    val time: String,
    val takenDay: String? = null,
    val reminderMinute: Int? = null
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
    private val _medHistory = MutableStateFlow<List<FitMedEvent>>(emptyList())
    internal val medHistory = _medHistory.asStateFlow()

    private val _exercises = MutableStateFlow<List<LoggedExercise>>(emptyList())

    private val _goals = MutableStateFlow(FitGoals())
    val goals: StateFlow<FitGoals> = _goals.asStateFlow()

    private val _bios = MutableStateFlow<List<BioEntry>>(emptyList())
    val bios: StateFlow<List<BioEntry>> = _bios.asStateFlow()

    private val _fastingStart = MutableStateFlow(0L)
    val fastingStart: StateFlow<Long> = _fastingStart.asStateFlow()

    private val _fastingConfig = MutableStateFlow(FitFastingConfig())
    internal val fastingConfig: StateFlow<FitFastingConfig> = _fastingConfig.asStateFlow()

    private val _fastingSession = MutableStateFlow<FitFastingSession?>(null)
    internal val fastingSession: StateFlow<FitFastingSession?> = _fastingSession.asStateFlow()

    private val _fastingHistory = MutableStateFlow<List<FitFastingRecord>>(emptyList())
    internal val fastingHistory: StateFlow<List<FitFastingRecord>> = _fastingHistory.asStateFlow()

    private val _dozen = MutableStateFlow<Map<String, Int>>(emptyMap())
    val dozen: StateFlow<Map<String, Int>> = _dozen.asStateFlow()

    private val _cycleTrackerEnabled = MutableStateFlow(false)
    val cycleTrackerEnabled: StateFlow<Boolean> = _cycleTrackerEnabled.asStateFlow()

    private val _lastPeriodDateMillis = MutableStateFlow(0L)
    val lastPeriodDateMillis: StateFlow<Long> = _lastPeriodDateMillis.asStateFlow()

    private val _cycleLengthDays = MutableStateFlow(28)
    val cycleLengthDays: StateFlow<Int> = _cycleLengthDays.asStateFlow()

    private val _health = MutableStateFlow(FitHealthState())
    internal val health = _health.asStateFlow()
    private var healthJob: Job? = null
    private val _diaryLoaded = MutableStateFlow(false)
    internal val diaryLoaded = _diaryLoaded.asStateFlow()
    private var diaryJob: Job? = null
    private var localWeight: Float? = null
    private var localHeight: Float? = null
    private val _undo = MutableSharedFlow<FitUndo>(extraBufferCapacity = 1)
    internal val undo = _undo.asSharedFlow()

    internal fun showUndo(action: FitUndo) {
        viewModelScope.launch { _undo.emit(action) }
    }

    internal fun retryShare(context: Context) {
        viewModelScope.launch {
            FitHealthSharing.tryFlush(context.applicationContext, FitJournalRepository.get(context.applicationContext))
        }
    }
    private val _journalError = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val journalError = _journalError.asSharedFlow()
    private val _journalUnavailable = MutableStateFlow(false)
    internal val journalUnavailable = _journalUnavailable.asStateFlow()
    private val medicationWriteMutex = Mutex()

    private var sensorManager: SensorManager? = null
    private var initialSensorSteps = -1f
    private var sensorSteps = 0
    private var sensorDay: String? = null
    private var healthSteps: Long? = null

    private var lastWaterDelta = 0
    private var lastWaterDay: String? = null

    fun addWater(amount: Int = 250, context: Context? = null) {
        val day = FitDiary.today()
        lastWaterDelta = amount
        lastWaterDay = day
        if (context == null) _waterIntake.value = (_waterIntake.value + amount).coerceAtLeast(0)
        else writeJournal(context) {
            changeWater(day, amount)
            FitHealthSharing.tryFlush(context.applicationContext, this)
        }
    }

    fun undoWater(context: Context? = null) {
        if (lastWaterDelta == 0 || lastWaterDay != FitDiary.today()) return
        val delta = lastWaterDelta
        val day = requireNotNull(lastWaterDay)
        lastWaterDelta = 0
        if (context == null) _waterIntake.value = (_waterIntake.value - delta).coerceAtLeast(0)
        else writeJournal(context) {
            changeWater(day, -delta)
            FitHealthSharing.tryFlush(context.applicationContext, this)
        }
    }

    fun resetWater(context: Context? = null) {
        lastWaterDelta = 0
        val day = FitDiary.today()
        if (context == null) _waterIntake.value = 0
        else writeJournal(context) {
            changeWater(day, null)
            FitHealthSharing.tryFlush(context.applicationContext, this)
        }
    }

    internal fun setSharing(enabled: Boolean, context: Context, onEnabled: () -> Unit) {
        writeJournal(context) {
            setSharing(enabled)
            if (enabled) FitHealthSharing.startBackgroundSync(context.applicationContext, FitHealthShareWorker::class.java)
            else FitHealthSharing.cancelScheduled(context.applicationContext)
            if (enabled) onEnabled()
        }
    }

    fun saveMedication(item: MedicationItem, context: Context? = null) {
        val items = _medications.value
        _medications.value = if (items.none { it.id == item.id }) items + item
            else items.map { if (it.id == item.id) item else it }
        context?.let(::persistMedications)
    }

    fun removeMedication(id: String, context: Context? = null) {
        _medications.value = _medications.value.filterNot { it.id == id }
        context?.let(::persistMedications)
    }

    private fun persistMedications(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            medicationWriteMutex.withLock {
                val current = _medications.value
                val history = _medHistory.value
                withContext(Dispatchers.IO) {
                    FitDiary.saveMedications(appContext, current, history)
                    runCatching { FitMedicationReminder.schedule(appContext) }
                }
            }
        }
    }

    fun toggleMedication(id: String, context: Context? = null, day: String = FitDiary.today()) {
        val item = _medications.value.firstOrNull { it.id == id } ?: return
        val event = _medHistory.value.firstOrNull { it.medicationId == id && it.day == day }
        val taken = event?.let { it.outcome == FitMedOutcome.Taken } ?: (item.takenDay == day)
        setMedicationOutcome(id, if (taken) null else FitMedOutcome.Taken, context, day)
    }

    internal fun setMedicationOutcome(id: String, outcome: FitMedOutcome?, context: Context? = null, day: String = FitDiary.today()) {
        val item = _medications.value.firstOrNull { it.id == id } ?: return
        val existing = _medHistory.value.filterNot { it.medicationId == id && it.day == day }
        _medHistory.value = if (outcome == null) existing else existing + FitMedEvent(id, item.name, day, outcome)
        val takenDay = if (outcome == FitMedOutcome.Taken) day else item.takenDay?.takeUnless { it == day }
        saveMedication(item.copy(takenDay = takenDay), context)
    }

    internal suspend fun restoreHistory(context: Context, incoming: List<FitMedEvent>): Int = medicationWriteMutex.withLock {
        val existing = _medHistory.value
        val keys = existing.mapTo(hashSetOf()) { it.medicationId to it.day }
        val newEvents = incoming.filter { keys.add(it.medicationId to it.day) }
        _medHistory.value = existing + newEvents
        val current = _medications.value
        val history = _medHistory.value
        withContext(Dispatchers.IO) { FitDiary.saveMedications(context, current, history) }
        newEvents.size
    }

    fun setHeightAndWeight(heightCm: Float, weightKg: Float, context: Context? = null) {
        localHeight = heightCm
        localWeight = weightKg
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
        if (context == null) _loggedMeals.value = _loggedMeals.value + meal
        else writeJournal(context) { _undo.emit(add(meal, rememberFood = false)) }
    }

    fun logCatalogMeal(meal: LoggedMeal, context: Context) {
        writeJournal(context) { _undo.emit(add(meal, rememberFood = true)) }
    }

    fun removeMeal(id: String, context: Context? = null) {
        if (context == null) _loggedMeals.value = _loggedMeals.value.filterNot { it.id == id }
        else writeJournal(context) { remove(id)?.let { _undo.emit(it) } }
    }

    internal fun editMeal(meal: LoggedMeal, context: Context) {
        writeJournal(context) { edit(meal)?.let { _undo.emit(it) } }
    }

    internal fun undoMeal(action: FitUndo, context: Context) {
        writeJournal(context) { undo(action) }
    }

    private fun writeJournal(context: Context, action: suspend FitJournalRepository.() -> Unit) {
        val repository = FitJournalRepository.get(context.applicationContext)
        viewModelScope.launch {
            try {
                repository.action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _journalError.emit(Unit)
            }
        }
    }

    fun bumpDozen(id: String, delta: Int, context: Context? = null) {
        _dozen.value = FitDozen.bump(_dozen.value, id, delta)
        context?.let { FitDozen.save(it, FitDiary.today(), _dozen.value) }
    }

    fun toggleFavorite(meal: LoggedMeal, context: Context) {
        writeJournal(context) { favorite(meal) }
    }

    fun addExercise(item: LoggedExercise, context: Context? = null) {
        if (context == null) _exercises.value = _exercises.value + item
        else writeJournal(context) {
            saveExercise(item)
            FitHealthSharing.tryFlush(context.applicationContext, this)
        }
    }

    fun removeExercise(id: String, context: Context? = null) {
        if (context == null) _exercises.value = _exercises.value.filterNot { it.id == id }
        else writeJournal(context) {
            removeExercise(id)
            FitHealthSharing.tryFlush(context.applicationContext, this)
        }
    }

    fun saveRecipe(recipe: SavedRecipe, context: Context) {
        writeJournal(context) { saveRecipe(recipe) }
    }

    fun logLegacyRecipe(recipe: SavedRecipe, day: String, context: Context) {
        writeJournal(context) { _undo.emit(addLegacyRecipe(recipe, day)) }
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
            stepGoal = goals.stepGoal.coerceIn(500, 100_000),
        )
        context?.let { FitDiary.saveGoals(it, _goals.value) }
    }

    fun setCalorieGoal(context: Context, kcal: Int) {
        setGoals(_goals.value.copy(calories = kcal), context)
    }

    fun copyYesterday(context: Context) {
        copyPreviousDay(FitDiary.today(), context)
    }

    /** Copy the whole previous day onto [day] (not only onto today). */
    fun copyPreviousDay(day: String, context: Context) {
        val target = runCatching { java.time.LocalDate.parse(day) }.getOrNull() ?: return
        writeJournal(context) { copyDay(target.minusDays(1).toString(), target.toString())?.let { _undo.emit(it) } }
    }

    /** Copy one meal section from the day before [day] onto [day]. */
    fun copyPreviousMeal(day: String, category: String, context: Context) {
        val target = runCatching { java.time.LocalDate.parse(day) }.getOrNull() ?: return
        writeJournal(context) {
            copyMeal(target.minusDays(1).toString(), target.toString(), category)?.let { _undo.emit(it) }
        }
    }

    suspend fun exportDiary(context: Context, asCsv: Boolean): String = withContext(Dispatchers.IO) {
        val repository = FitJournalRepository.get(context)
        val meals = repository.mealsForExport()
        if (asCsv) FitDiary.exportCsv(meals) else FitDiary.exportJson(meals, repository.exercisesForExport())
    }

    /** Kept for existing callers; delegates to the Batch D session store. */
    fun toggleFasting(context: Context? = null) {
        if (context == null) {
            _fastingStart.value = if (_fastingStart.value == 0L) System.currentTimeMillis() else 0L
            return
        }
        if (_fastingSession.value == null) startFasting(context) else endFasting(context)
    }

    internal fun setFastingConfig(context: Context, config: FitFastingConfig) {
        val clean = config.sanitized()
        _fastingConfig.value = clean
        FitFastingStore.saveConfig(context, clean)
        runCatching { FitFastingReminder.schedule(context.applicationContext) }
    }

    internal fun startFasting(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        if (_fastingSession.value != null) return
        val session = FitFastingStore.start(context, _fastingConfig.value, nowMillis)
        _fastingSession.value = session
        _fastingStart.value = session.startMillis
        runCatching { FitFastingReminder.schedule(context.applicationContext) }
    }

    internal fun endFasting(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val session = _fastingSession.value ?: return
        _fastingHistory.value = FitFastingStore.end(context, session, nowMillis)
        _fastingSession.value = null
        _fastingStart.value = 0L
        runCatching { FitFastingReminder.schedule(context.applicationContext) }
    }

    internal fun adjustFastingStart(context: Context, deltaMillis: Long) {
        val session = _fastingSession.value ?: return
        val moved = FitFastingStore.adjustStart(
            context, session, deltaMillis, System.currentTimeMillis(),
        )
        _fastingSession.value = moved
        _fastingStart.value = moved.startMillis
        runCatching { FitFastingReminder.schedule(context.applicationContext) }
    }

    fun saveBio(entry: BioEntry, context: Context? = null) {
        _bios.value = _bios.value.filterNot { it.day == entry.day } + entry
        context?.let { FitDiary.saveBios(it, _bios.value) }
    }

    private suspend fun loadDiary(context: Context) {
        _goals.value = FitDiary.loadGoals(context)
        _bios.value = FitDiary.loadBios(context)
        localWeight = FitDiary.loadWeightLog(context).maxByOrNull { it.first }?.second
        if (_health.value.day.weightKg == null) _weight.value = localWeight
        val storedSteps = FitDiary.loadSteps(context)
        withContext(Dispatchers.Main) {
            sensorSteps = maxOf(sensorSteps, storedSteps)
            publishSteps()
        }
        _fastingStart.value = FitDiary.fastingStart(context)
        _fastingConfig.value = FitFastingStore.loadConfig(context)
        _fastingSession.value = FitFastingStore.loadSession(context)
        _fastingHistory.value = FitFastingStore.loadHistory(context)
        runCatching { FitFastingReminder.schedule(context) }
        _dozen.value = FitDozen.load(context, FitDiary.today())
        _medications.value = FitDiary.loadMedications(context)
        _medHistory.value = FitDiary.loadMedEvents(context)
        runCatching { FitMedicationReminder.schedule(context) }
    }

    fun startDeviceSensorStepTracking(context: Context) {
        if (sensorManager != null) return
        val day = FitDiary.today()
        if (sensorDay != day) {
            sensorDay = day
            sensorSteps = 0
            initialSensorSteps = -1f
            healthSteps = null
            publishSteps()
        }
        try {
            sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val stepSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
                ?: sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
            if (stepSensor != null) {
                sensorManager?.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_UI)
            }
        } catch (_: Exception) {}
    }

    fun stopDeviceSensorStepTracking() {
        sensorManager?.unregisterListener(this)
        sensorManager = null
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        if (ev.sensor.type == Sensor.TYPE_STEP_COUNTER) {
            val totalSteps = ev.values[0]
            if (initialSensorSteps < 0) {
                initialSensorSteps = totalSteps - sensorSteps
            }
            val currentDailySteps = Math.max(0f, totalSteps - initialSensorSteps).toInt()
            sensorSteps = maxOf(sensorSteps, currentDailySteps)
            publishSteps()
        } else if (ev.sensor.type == Sensor.TYPE_STEP_DETECTOR) {
            sensorSteps += 1
            publishSteps()
        }
    }

    private fun publishSteps() {
        _steps.value = maxOf(sensorSteps.toLong(), healthSteps ?: 0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun loadHealthConnectData(context: Context) {
        val appContext = context.applicationContext
        if (!_diaryLoaded.value && diaryJob?.isActive != true) diaryJob = viewModelScope.launch {
            _journalUnavailable.value = false
            try {
                FitJournalRepository.get(appContext).prepare()
                withContext(Dispatchers.IO) { loadDiary(appContext) }
                _diaryLoaded.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _journalUnavailable.value = true
            }
        }
        healthJob?.cancel()
        healthJob = viewModelScope.launch {
            val previousSources = _health.value.metricSources
            fun mergeSources(state: FitHealthState) = state.copy(
                metricSources = previousSources.filterKeys { it in state.grantedMetrics } + state.metricSources,
            )
            _health.value = _health.value.copy(connection = FitConnection.Checking)
            var partialData: FitHealthState? = null
            val state = withContext(Dispatchers.IO) {
                withTimeoutOrNull(8_000L) {
                    FitHealthHub.refresh(appContext) { partial ->
                        partialData = partial
                        withContext(Dispatchers.Main) { _health.value = mergeSources(partial) }
                    }
                }
            } ?: partialData?.let { partial ->
                partial.copy(connection = FitConnection.Slow, medicalAccess = if (partial.medicalAccess == FitMedicalAccess.Loading)
                    FitMedicalAccess.Error else partial.medicalAccess)
            }
                ?: FitHealthState(connection = FitConnection.Slow)
            healthSteps = state.day.steps
            publishSteps()
            _heartRate.value = state.day.heartRateBpm?.toInt()
            _sleepHours.value = state.day.sleepHours
            _weight.value = state.day.weightKg?.toFloat() ?: localWeight
            _heightCm.value = state.day.heightCm ?: localHeight
            _health.value = mergeSources(state)
            FitHealthSharing.tryFlush(appContext, FitJournalRepository.get(appContext))
        }
    }

    override fun onCleared() {
        stopDeviceSensorStepTracking()
        super.onCleared()
    }
}
