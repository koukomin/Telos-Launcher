package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.TelosCyberHeading

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.VirtualAppWindow
import kotlinx.serialization.Serializable
import de.mm20.launcher2.base.R as BaseR
import java.time.LocalDate

@Serializable
data class FitDashboardRoute(val barcode: String = "", val diaryDay: String? = null) : NavKey

@Serializable
data class FitScanRoute(val day: String) : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitDashboardScreen(barcode: String = "", diaryDay: String? = null) {
    val context = LocalContext.current
    val viewModel: FitViewModel = viewModel()

    LifecycleResumeEffect(viewModel) {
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
    val cycleTrackerEnabled by viewModel.cycleTrackerEnabled.collectAsStateWithLifecycle()
    val lastPeriodDateMillis by viewModel.lastPeriodDateMillis.collectAsStateWithLifecycle()
    val cycleLengthDays by viewModel.cycleLengthDays.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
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

    val neonGreen = Color(0xFF00E676)
    val neonCyan = Color(0xFF00F0FF)
    val neonOrange = Color(0xFFFF9100)

    VirtualAppWindow {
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

        if (showWellness) FitWellnessDialog { showWellness = false }
        if (showWeek && diaryLoaded) FitWeeklyReview(repository, health, goals) { showWeek = false }
        if (showSleep) {
            health.day.sleepStages?.let { FitSleepStageDialog(it) { showSleep = false } }
        }

        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = { FitNavigation(selectedTab) { tabHistory.select(it) } },
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        TelosCyberHeading {
                            Text(stringResource(I18nR.string.fit_title), fontWeight = FontWeight.Bold)
                        }
                    },
                )
            }
        ) { paddingValues ->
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
                        exercises = todayExercise, water = waterIntake, localReady = diaryLoaded,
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
                        onRead = { requestPermissions(health.missingPermissions) })
                } else if (selectedTab == FitTab.Activity) {
                    FitActivityPane(repository, LocalDate.parse(localDay), health.day, steps, goals.stepGoal,
                        onSaveStepGoal = { viewModel.setGoals(goals.copy(stepGoal = it), context) },
                        onSaveExercise = { viewModel.addExercise(it, context) },
                        onOpenSteps = { trendMetric = FitTrendMetric.Steps; tabHistory.select(FitTab.Trends) },
                    )
                } else {
                    FitNutritionPane(viewModel, repository, barcode, diaryDay, neonCyan, neonGreen, neonOrange,
                        onOpenActivity = { tabHistory.select(FitTab.Activity) }) {
                        scope.launch { snackbar.showSnackbar(journalError) }
                    }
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
    val millisPerDay = 86400000L
    val now = System.currentTimeMillis()
    val daysSinceStart = Math.max(1, ((now - lastPeriodDateMillis) / millisPerDay).toInt() + 1)
    val currentDayInCycle = ((daysSinceStart - 1) % cycleLengthDays) + 1

    val phase = when {
        currentDayInCycle in 1..5 -> "Menstrual Phase 🩸"
        currentDayInCycle in 6..12 -> "Follicular Phase 🌿"
        currentDayInCycle in 13..16 -> "Ovulation Window 🌸"
        else -> "Luteal Phase 🍂"
    }

    val daysUntilNext = cycleLengthDays - currentDayInCycle

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechCard(borderColor = Color(0xFFFF007F)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(I18nR.string.fit_cycle_tracker), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(I18nR.string.fit_cycle_day, currentDayInCycle, cycleLengthDays), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF007F))
            }

            Spacer(Modifier.height(8.dp))

            Text(stringResource(I18nR.string.fit_phase, phase), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(I18nR.string.fit_predicted_period, daysUntilNext), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onLogPeriodStart,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF007F)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(I18nR.string.fit_log_period), color = Color.White, fontSize = 11.sp)
            }
        }
    }
}

