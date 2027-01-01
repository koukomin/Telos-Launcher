package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthHub
import de.mm20.launcher2.services.health.FitHealthSharing
import de.mm20.launcher2.services.health.FitShareStatus

import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.TelosCyberHeading

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import de.mm20.launcher2.services.health.HealthPermissions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.VirtualAppWindow
import kotlinx.serialization.Serializable
import de.mm20.launcher2.base.R as BaseR
import java.time.LocalDate

@Serializable
data class FitDashboardRoute(
    val barcode: String = "",
    val diaryDay: String? = null,
    // A navigation identity, not an action. Persisted routes cannot trigger a write.
    val requestId: String? = null,
) : NavKey

@Serializable
data class FitScanRoute(val day: String) : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitDashboardScreen(
    barcode: String = "",
    diaryDay: String? = null,
    quickAction: FitQuickAction? = null,
    onQuickActionConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: FitViewModel = viewModel()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { FitDailyReminders.publishShortcuts(context.applicationContext) }
        }
    }
    LifecycleResumeEffect(viewModel) {
        runCatching { FitDailyReminders.schedule(context.applicationContext) }
        viewModel.startDeviceSensorStepTracking(context)
        viewModel.loadHealthConnectData(context)
        onPauseOrDispose { viewModel.stopDeviceSensorStepTracking() }
    }
    var showMedications by rememberSaveable { mutableStateOf(false) }
    var showDashboardSupplement by rememberSaveable { mutableStateOf(false) }
    var showTodayFood by rememberSaveable { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    var showWellness by rememberSaveable { mutableStateOf(false) }
    var showWeek by rememberSaveable { mutableStateOf(false) }
    // A quick action may open a prompt, never mutate the diary automatically.
    // These prompts are intentionally not saved across process death/rotation.
    var showQuickWater by remember { mutableStateOf(false) }
    var showQuickWeight by remember { mutableStateOf(false) }
    var trendMetric by rememberSaveable { mutableStateOf(FitTrendMetric.Energy) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undoLabel = stringResource(I18nR.string.action_undo)
    val savedLabel = stringResource(I18nR.string.od_saved)
    val journalError = stringResource(I18nR.string.pdft_error_title)
    LaunchedEffect(viewModel, savedLabel, undoLabel) {
        viewModel.undo.collectLatest { action ->
            if (snackbar.showSnackbar(savedLabel, undoLabel, withDismissAction = true, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                viewModel.undoMeal(action, context)
            }
        }
    }
    LaunchedEffect(viewModel, journalError) {
        viewModel.journalError.collect { snackbar.showSnackbar(journalError) }
    }
    val actionError = stringResource(I18nR.string.fit_health_read_error)
    fun failedAction() { scope.launch { snackbar.showSnackbar(actionError) } }

    val selectedTab by viewModel.selectedTab
    val tabHistory = rememberVirtualTabHistory(selectedTab) { viewModel.selectedTab.value = it }
    LaunchedEffect(barcode) { if (barcode.isNotBlank()) tabHistory.select(FitTab.Nutrition) }
    LaunchedEffect(quickAction) {
        val action = quickAction ?: return@LaunchedEffect
        onQuickActionConsumed()
        when (action) {
            FitQuickAction.ADD_WATER_250 -> {
                tabHistory.select(FitTab.Dashboard)
                showQuickWater = true
            }
            FitQuickAction.LOG_MEAL -> {
                tabHistory.select(FitTab.Dashboard)
                showTodayFood = true
            }
            FitQuickAction.WEIGH_IN -> {
                trendMetric = FitTrendMetric.Weight
                tabHistory.select(FitTab.Trends)
                showQuickWeight = true
            }
            FitQuickAction.OPEN_FIT -> tabHistory.select(FitTab.Dashboard)
        }
    }
    val steps by viewModel.steps.collectAsStateWithLifecycle()
    val weight by viewModel.weight.collectAsStateWithLifecycle()
    val heightCm by viewModel.heightCm.collectAsStateWithLifecycle()
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val medicationHistory by viewModel.medHistory.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    val diaryLoaded by viewModel.diaryLoaded.collectAsStateWithLifecycle()
    val journalUnavailable by viewModel.journalUnavailable.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val localDay = FitDiary.today()
    val repository = remember(context) { FitJournalRepository.get(context) }
    val waterIntake by remember(repository, localDay, diaryLoaded) {
        if (diaryLoaded) repository.observeWater(localDay) else flowOf(0)
    }.collectAsStateWithLifecycle(0)
    val shareStatus by remember(repository) { repository.observeShareStatus() }.collectAsStateWithLifecycle(FitShareStatus())
    val sharing by remember(repository) { repository.observeSharing() }.collectAsStateWithLifecycle(false)
    val todayMeals by remember(repository, localDay, diaryLoaded) {
        if (diaryLoaded) repository.observeDay(localDay) else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    val todayExercise by remember(repository, localDay, diaryLoaded) {
        if (diaryLoaded) repository.observeExercise(localDay) else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    // Scores/streaks history (Batch B): existing stores only, no schema change.
    val historyStart = remember(localDay) { LocalDate.parse(localDay).minusDays(89).toString() }
    val mealHistory by remember(repository, historyStart, localDay, diaryLoaded) {
        if (diaryLoaded) repository.observeMealRange(historyStart, localDay) else flowOf(emptyMap())
    }.collectAsStateWithLifecycle(emptyMap())
    val exerciseHistory by remember(repository, historyStart, localDay, diaryLoaded) {
        if (diaryLoaded) repository.observeExerciseRange(historyStart, localDay) else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    val localHistory by produceState(
        FitScoresHistory(), localDay, diaryLoaded, weight, waterIntake, steps,
    ) {
        if (!diaryLoaded) return@produceState
        value = withContext(Dispatchers.IO) {
            val today = LocalDate.parse(localDay)
            val prefs = FitDiary.prefs(context)
            val stepsByDay = (0L..89L).mapNotNull { offset ->
                val day = today.minusDays(offset)
                // Today's live count wins over the stored snapshot.
                val value = if (offset == 0L) steps else prefs.getInt("steps_$day", -1)
                value.takeIf { it > 0 }?.let { day to it }
            }.toMap()
            val weightByDay = FitDiary.loadWeightLog(context).mapNotNull { (day, kg) ->
                runCatching { LocalDate.parse(day) }.getOrNull()
                    ?.let { it to kg.toDouble() }
            }.toMap()
            FitScoresHistory(stepsByDay = stepsByDay, weightByDay = weightByDay)
        }
    }
    val scoresHistory = remember(mealHistory, exerciseHistory, localHistory) {
        localHistory.copy(
            loggingDays = mealHistory.filterValues { it.isNotEmpty() }.keys
                .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet(),
            exerciseDays = exerciseHistory
                .mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }.toSet(),
        )
    }
    LaunchedEffect(todayMeals, waterIntake, localDay) {
        if (todayMeals.isNotEmpty() || waterIntake > 0) {
            withContext(Dispatchers.IO) {
                FitDiary.prefs(context).edit().putString("checkin_logged_day", localDay).apply()
            }
        }
    }
    // Coalesce rapid sensor and diary changes; read the actual stored values
    // when the widget receives the refresh. Never overwrite another source's
    // higher same-day step count with an initial/temporarily missing zero.
    LaunchedEffect(diaryLoaded, localDay, steps, goals, todayMeals, waterIntake) {
        if (!diaryLoaded) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val stored = FitDiary.loadSteps(context, localDay)
            if (steps > stored) FitDiary.saveSteps(context, steps, localDay)
        }
        kotlinx.coroutines.delay(750L)
        FitHomeWidgetProvider.refresh(context.applicationContext)
    }
    val cycleTrackerEnabled by viewModel.cycleTrackerEnabled.collectAsStateWithLifecycle()
    val lastPeriodDateMillis by viewModel.lastPeriodDateMillis.collectAsStateWithLifecycle()
    val cycleLengthDays by viewModel.cycleLengthDays.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        HealthPermissions.requestContract()
    ) { viewModel.loadHealthConnectData(context) }
    fun requestPermissions(permissions: Set<String>) {
        if (permissions.isNotEmpty()) {
            try {
                permissionLauncher.launch(permissions)
            } catch (_: IllegalStateException) { failedAction() }
              catch (_: android.content.ActivityNotFoundException) { failedAction() }
              catch (_: SecurityException) { failedAction() }
        }
    }


    de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold(
        title = stringResource(I18nR.string.fit_title),
        appKey = "fit",
        bottomBar = { FitNavigation(selectedTab) { tabHistory.select(it) } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { paddingValues ->
        if (diaryLoaded && showMedications && !showDashboardSupplement) {
            FitMedicationPane(
                items = medications,
                history = medicationHistory,
                supplements = todayMeals.filter { it.isSupplement },
                health = health,
                onRequestMedical = { requestPermissions(setOf(FitHealthHub.medicalPermission)) },
                onRefresh = { viewModel.loadHealthConnectData(context) },
                onAddSupplement = { showDashboardSupplement = true },
                onSave = { viewModel.saveMedication(it, context) },
                onRemove = { viewModel.removeMedication(it, context) },
                onToggle = { viewModel.toggleMedication(it, context) },
                onSkip = { id, alreadySkipped -> viewModel.setMedicationOutcome(id, if (alreadySkipped) null else FitMedOutcome.Skipped, context) },
                onDismiss = { showMedications = false },
            )
        }
        if (diaryLoaded && (showDashboardSupplement || showTodayFood)) {
            CatalogSearchDialog(
                initialQuery = "",
                remaining = (goals.calories - todayMeals.sumOf { it.calories } + todayExercise.sumOf { it.kcal })
                    .takeIf { FitNutritionFacts.caloriesComplete(todayMeals) },
                supplements = showDashboardSupplement,
                onDismiss = { showDashboardSupplement = false; showTodayFood = false },
                onSelect = {
                    viewModel.logCatalogMeal(it.copy(day = localDay), context)
                    showDashboardSupplement = false
                    showTodayFood = false
                },
            )
        }

        if (showQuickWater) {
            AlertDialog(
                onDismissRequest = { showQuickWater = false },
                title = { Text(stringResource(I18nR.string.fit_quick_water)) },
                text = { Text(stringResource(I18nR.string.fit_quick_water_confirm)) },
                confirmButton = {
                    TextButton(enabled = diaryLoaded, onClick = {
                        showQuickWater = false
                        viewModel.addWater(250, context)
                    }) { Text(stringResource(I18nR.string.fit_quick_water)) }
                },
                dismissButton = {
                    TextButton(onClick = { showQuickWater = false }) {
                        Text(stringResource(I18nR.string.hc_cancel))
                    }
                },
            )
        }
        if (showWellness) FitWellnessDialog { showWellness = false }
        if (showWeek && diaryLoaded) FitWeeklyReview(repository, health, goals) { showWeek = false }
        // If a refresh drops the stages while the dialog is requested, clear the
        // request instead of letting the dialog pop up on a later refresh.
        LaunchedEffect(showSleep, health.day.sleepStages) {
            if (showSleep && health.day.sleepStages == null) showSleep = false
        }
        if (showSleep) {
            health.day.sleepStages?.let { stages ->
                FitSleepStageDialog(
                    stages,
                    health.day.sleepHours?.takeIf { it.isFinite() && it > 0f }
                        ?.let { kotlin.math.round(it * 60f).toLong() },
                ) { showSleep = false }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
                if (selectedTab == FitTab.Sources) {
                    FitSourcesPane(
                        health = health,
                        sharing = sharing,
                        shareStatus = shareStatus,
                        onRetryShare = { viewModel.retryShare(context) },
                        onShareToggle = { enabled ->
                            viewModel.setSharing(enabled, context) {
                                if (health.sdkAvailable) requestPermissions(FitHealthSharing.permissions - health.writePermissions)
                            }
                        },
                        onRequestShare = { requestPermissions(FitHealthSharing.permissions - health.writePermissions) },
                        cycleTrackerEnabled = cycleTrackerEnabled,
                        onToggleCycleTracker = { viewModel.setCycleTrackerEnabled(it) },
                        onRequestHealthConnect = { requestPermissions(health.missingPermissions) },
                        onOpenHealthConnect = { if (!FitHealthHub.openHealthConnectSettings(context)) failedAction() },
                        onUpdateHealthConnect = { if (!FitHealthHub.openProviderListing(context)) failedAction() },
                        onRefresh = { viewModel.loadHealthConnectData(context) },
                        onOpenVendor = { pkg -> if (!FitHealthHub.openApp(context, pkg)) failedAction() },
                    )
                } else if (selectedTab == FitTab.Dashboard) {
                    FitOverview(
                        day = LocalDate.parse(localDay), health = health, steps = steps,
                        weight = weight, height = heightCm, goals = goals, meals = todayMeals,
                        exercises = todayExercise, water = waterIntake, history = scoresHistory,
                        localReady = diaryLoaded,
                        journalError = journalUnavailable,
                        onOpenActivity = { tabHistory.select(FitTab.Activity) },
                        onAddFood = { showTodayFood = true },
                        onOpenNutrition = { tabHistory.select(FitTab.Nutrition) },
                        onOpenTrends = { metric -> trendMetric = metric; tabHistory.select(FitTab.Trends) },
                        onOpenSleep = { showSleep = true },
                        onOpenWellness = { showWellness = true },
                        onOpenWeek = { showWeek = true },
                        onOpenSources = { tabHistory.select(FitTab.Sources) },
                        onMedications = { showMedications = true },
                        onWater = { viewModel.addWater(it, context) },
                        onUndoWater = { viewModel.undoWater(context) },
                        onRetry = { viewModel.loadHealthConnectData(context) },
                        reminders = {
                            FitRemindersSection(
                                diaryReady = diaryLoaded,
                                onAddWater = { viewModel.addWater(250, context) },
                                onError = ::failedAction,
                            )
                        },
                        cycle = if (cycleTrackerEnabled) {{
                            CycleTrackerCard(lastPeriodDateMillis, cycleLengthDays) { viewModel.logPeriodStart() }
                        }} else null,
                    )
                } else if (journalUnavailable) {
                    Column(Modifier.padding(16.dp)) {
                        Text(journalError)
                        FilledTonalButton(onClick = { viewModel.loadHealthConnectData(context) }) {
                            Text(stringResource(I18nR.string.dl_retry))
                        }
                    }
                } else if (!diaryLoaded) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (selectedTab == FitTab.Trends) {
                    FitTrendsPane(repository, health, goals,
                        metric = trendMetric, onMetricChange = { trendMetric = it },
                        onHistoryPermission = { requestPermissions(setOf(FitTrendData.historyPermission)) },
                        onRead = { requestPermissions(health.missingPermissions) },
                        openWeightEntry = showQuickWeight,
                        onWeightEntryOpened = { showQuickWeight = false })
                } else if (selectedTab == FitTab.Activity) {
                    FitActivityPane(repository, LocalDate.parse(localDay), health.day, steps, goals.stepGoal,
                        onSaveStepGoal = { viewModel.setGoals(goals.copy(stepGoal = it), context) },
                        onSaveExercise = { viewModel.addExercise(it, context) },
                        onOpenSteps = { trendMetric = FitTrendMetric.Steps; tabHistory.select(FitTab.Trends) },
                    )
                } else {
                    FitNutritionPane(viewModel, repository, barcode, diaryDay, TelosCyber.NeonCyan, TelosCyber.NeonGreen, TelosCyber.NeonOrange,
                        onOpenActivity = { tabHistory.select(FitTab.Activity) }) {
                        scope.launch { snackbar.showSnackbar(journalError) }
                    }
                }
            }
    }
}

@Composable
private fun CycleTrackerCard(
    lastPeriodDateMillis: Long,
    cycleLengthDays: Int,
    onLogPeriodStart: () -> Unit
) {
    if (lastPeriodDateMillis == 0L) {
        Button(onClick = onLogPeriodStart) { Text(stringResource(I18nR.string.fit_log_period)) }
        return
    }
    // Guard against a corrupt/future stored value: cycleLengthDays == 0 would
    // crash on the modulo, and a future start must not read as day 1.
    val cycleLength = cycleLengthDays.coerceIn(15, 60)
    val elapsedDays = ((System.currentTimeMillis() - lastPeriodDateMillis) / 86_400_000L)
        .coerceAtLeast(0L)
    val (currentDayInCycle, daysUntilNext) = fitCycleDay(elapsedDays, cycleLength)
    // Phase boundaries scale with the user's cycle length (ovulation is
    // estimated ~14 days before the next period) instead of assuming 28 days.
    // These are estimates, labelled as such; never a fertility claim.
    val ovulationDay = (cycleLength - 14).coerceAtLeast(6)
    val phase = when {
        currentDayInCycle in 1..5 -> I18nR.string.fit_cycle_phase_menstrual
        currentDayInCycle < ovulationDay - 2 -> I18nR.string.fit_cycle_phase_follicular
        currentDayInCycle <= ovulationDay + 1 -> I18nR.string.fit_cycle_phase_ovulation
        else -> I18nR.string.fit_cycle_phase_luteal
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechCard(borderColor = TelosCyber.NeonMagenta),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(I18nR.string.fit_cycle_tracker), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(I18nR.string.fit_cycle_day, currentDayInCycle, cycleLength),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                    // Theme token, not neon pink: pink on a light surface is ~3.9:1.
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                stringResource(I18nR.string.fit_phase, stringResource(phase)),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (daysUntilNext == 1) stringResource(I18nR.string.fit_predicted_period_tomorrow)
                else stringResource(I18nR.string.fit_predicted_period, daysUntilNext),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(I18nR.string.fit_cycle_estimate_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))

            // Default button colours keep the label at theme contrast in both modes.
            Button(onClick = onLogPeriodStart, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(I18nR.string.fit_log_period))
            }
        }
    }
}


/**
 * Day within the current cycle (1-based) and whole days until the next
 * predicted start. On the last day of a cycle the next start is tomorrow
 * (1), and on day 1 it is a full cycle away.
 */
internal fun fitCycleDay(elapsedDays: Long, cycleLengthDays: Int): Pair<Int, Int> {
    val length = cycleLengthDays.coerceAtLeast(1)
    val day = (elapsedDays.coerceAtLeast(0L) % length).toInt() + 1
    return day to (length - day + 1)
}
