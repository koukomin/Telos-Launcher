package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.TelosRadialGauge
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.VirtualAppWindow
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
data class FitDashboardRoute(val barcode: String = "") : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitDashboardScreen(barcode: String = "") {
    val context = LocalContext.current
    val viewModel: FitViewModel = viewModel()

    val today by remember(context) { FitDiary.dayChanges(context.applicationContext) }
        .collectAsState(initial = FitDiary.today())
    LaunchedEffect(today) {
        viewModel.loadHealthConnectData(context.applicationContext)
    }

    LaunchedEffect(context, viewModel) {
        FitDiary.waterChanges(context.applicationContext).collect(viewModel::updateWaterFromStorage)
    }
    LaunchedEffect(context, viewModel) {
        FitDiary.mealChanges(context.applicationContext).collect(viewModel::updateMealsFromStorage)
    }

    val selectedTab by viewModel.selectedTab
    val tabHistory = de.mm20.launcher2.ui.component.rememberVirtualTabHistory(selectedTab) { viewModel.selectedTab.value = it }
    val steps by viewModel.steps.collectAsStateWithLifecycle()
    val heartRate by viewModel.heartRate.collectAsStateWithLifecycle()
    val sleepHours by viewModel.sleepHours.collectAsStateWithLifecycle()
    val waterIntake by viewModel.waterIntake.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val weight by viewModel.weight.collectAsStateWithLifecycle()
    val heightCm by viewModel.heightCm.collectAsStateWithLifecycle()
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val isHealthConnectAvailable by viewModel.isHealthConnectAvailable.collectAsStateWithLifecycle()
    val healthConnectSynced by viewModel.healthConnectSynced.collectAsStateWithLifecycle()
    val calories by viewModel.calories.collectAsStateWithLifecycle()
    val distanceKm by viewModel.distanceKm.collectAsStateWithLifecycle()
    val needsHealthPermission by viewModel.needsHealthPermission.collectAsStateWithLifecycle()
    val cycleTrackerEnabled by viewModel.cycleTrackerEnabled.collectAsStateWithLifecycle()
    val lastPeriodDateMillis by viewModel.lastPeriodDateMillis.collectAsStateWithLifecycle()
    val cycleLengthDays by viewModel.cycleLengthDays.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { viewModel.loadHealthConnectData(context) }

    val neonGreen = Color(0xFF00E676)
    val neonCyan = Color(0xFF00F0FF)
    val neonOrange = Color(0xFFFF9100)
    val neonMagenta = Color(0xFFFF007F)

    VirtualAppWindow {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        TelosCyberHeading {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(I18nR.string.fit_title), fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(8.dp))
                                TelosDotMatrixText(
                                    when {
                                        healthConnectSynced -> stringResource(I18nR.string.fit_status_synced)
                                        isHealthConnectAvailable -> stringResource(I18nR.string.fit_source_health_connect)
                                        else -> stringResource(I18nR.string.fit_sources_tab)
                                    },
                                    fontSize = 9.sp,
                                    color = neonGreen
                                )
                            }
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
                // Tab Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelosTechPill(
                        text = stringResource(I18nR.string.fit_dashboard),
                        isSelected = selectedTab == FitTab.Dashboard,
                        onClick = { tabHistory.select(FitTab.Dashboard) },
                        accentColor = neonGreen
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.fit_nutrition),
                        isSelected = selectedTab == FitTab.Nutrition,
                        onClick = { tabHistory.select(FitTab.Nutrition) },
                        accentColor = neonCyan
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.fit_sources_tab),
                        isSelected = selectedTab == FitTab.Sources,
                        onClick = { tabHistory.select(FitTab.Sources) },
                        accentColor = neonOrange
                    )
                }

                if (selectedTab == FitTab.Sources) {
                    FitSourcesPane(
                        healthConnectAvailable = isHealthConnectAvailable,
                        healthConnectSynced = healthConnectSynced,
                        needsPermission = needsHealthPermission,
                        cycleTrackerEnabled = cycleTrackerEnabled,
                        onToggleCycleTracker = { viewModel.setCycleTrackerEnabled(it) },
                        onRequestHealthConnect = {
                            permissionLauncher.launch(FitHealthHub.readPermissions)
                        },
                        onOpenHealthConnect = { FitHealthHub.openHealthConnectSettings(context) },
                        onOpenVendor = { pkg -> FitHealthHub.openApp(context, pkg) },
                    )
                } else if (selectedTab == FitTab.Dashboard) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (cycleTrackerEnabled) {
                            item {
                                CycleTrackerCard(
                                    lastPeriodDateMillis = lastPeriodDateMillis,
                                    cycleLengthDays = cycleLengthDays,
                                    onLogPeriodStart = { viewModel.logPeriodStart() }
                                )
                            }
                        }
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(borderColor = neonGreen),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(stringResource(I18nR.string.fit_steps_motion), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(stringResource(I18nR.string.fit_hardware_sensor), style = MaterialTheme.typography.bodySmall, color = neonGreen)
                                    }
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceAround
                                    ) {
                                        TelosRadialGauge(
                                            progress = steps / 10000f,
                                            valueText = "$steps",
                                            labelText = stringResource(I18nR.string.fit_steps_short),
                                            accentColor = neonGreen,
                                            size = 110.dp
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            MetricRow(
                                                icon = "🔥",
                                                label = stringResource(I18nR.string.fit_calories),
                                                value = calories?.let { "$it kcal" } ?: "—",
                                            )
                                            MetricRow(
                                                icon = "📍",
                                                label = stringResource(I18nR.string.fit_distance),
                                                value = distanceKm?.let { "%.1f km".format(it) } ?: "—",
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Water Intake Card
                        item {
                            val waterGoal = goals.waterMl.takeIf { it > 0 } ?: FitGoals().waterMl
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(borderColor = Color(0xFF00B0FF)),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(stringResource(I18nR.string.fit_hydration_tracker), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("$waterIntake / $waterGoal ${stringResource(I18nR.string.unit_milliliter_symbol)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00B0FF))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = (waterIntake.toFloat() / waterGoal).coerceIn(0f, 1f),
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                        color = Color(0xFF00B0FF),
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(onClick = { viewModel.addWater(250, context) }, modifier = Modifier.weight(1f)) { Text("+250ml", fontSize = 10.sp) }
                                        Button(onClick = { viewModel.addWater(500, context) }, modifier = Modifier.weight(1f)) { Text("+500ml", fontSize = 10.sp) }
                                        OutlinedButton(onClick = { viewModel.undoWater(context) }, modifier = Modifier.weight(1f)) { Text(stringResource(I18nR.string.fit_water_undo), fontSize = 10.sp) }
                                    }
                                }
                            }
                        }

                        // BMI & Weight Card
                        item {
                            val w = weight ?: return@item
                            val height = heightCm?.takeIf { it > 0 } ?: return@item
                            val hM = height / 100f
                            val bmi = w / (hM * hM)
                            val bmiCategory = if (bmi < 18.5f) stringResource(I18nR.string.fit_bmi_underweight)
                                else if (bmi < 25f) stringResource(I18nR.string.fit_bmi_normal)
                                else if (bmi < 30f) stringResource(I18nR.string.fit_bmi_overweight)
                                else stringResource(I18nR.string.fit_bmi_obese)

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(borderColor = neonOrange),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(stringResource(I18nR.string.fit_bmi_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(stringResource(I18nR.string.fit_bmi_value, bmi), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = neonOrange)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        stringResource(I18nR.string.fit_bmi_status, bmiCategory, w.toString(), height.toString()),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        // Medication & Vitamin Reminders
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(borderColor = neonMagenta),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(stringResource(I18nR.string.fit_medication_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(8.dp))
                                    medications.forEach { item: MedicationItem ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable { viewModel.toggleMedication(item.id) },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Checkbox(checked = item.taken, onCheckedChange = { viewModel.toggleMedication(item.id) })
                                                Column {
                                                    Text(item.name, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                    Text("${item.dosage} • ${item.time}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            if (item.taken) {
                                                Text(stringResource(I18nR.string.fit_taken), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = neonGreen)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .telosTechCard(borderColor = neonMagenta),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(stringResource(I18nR.string.fit_heart_rate), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(verticalAlignment = Alignment.Bottom) {
                                            Text(heartRate?.toString() ?: "—", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = neonMagenta)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("bpm", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                                        }
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .telosTechCard(borderColor = neonCyan),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(stringResource(I18nR.string.fit_sleep), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val sleep = sleepHours
                                        val sleepMinutes = sleep?.let { kotlin.math.round(it * 60f).toInt() }
                                        Row(verticalAlignment = Alignment.Bottom) {
                                            Text(
                                                sleepMinutes?.let { "${it / 60}h" } ?: "—",
                                                fontSize = 28.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = neonCyan,
                                            )
                                            if (sleepMinutes != null && sleepMinutes % 60 != 0) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    "${sleepMinutes % 60}m",
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(bottom = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    FitNutritionPane(viewModel, barcode, neonCyan, neonGreen, neonOrange)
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

@Composable
private fun MacroBadge(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MetricRow(icon: String, label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(icon, fontSize = 16.sp)
        Column {
            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

