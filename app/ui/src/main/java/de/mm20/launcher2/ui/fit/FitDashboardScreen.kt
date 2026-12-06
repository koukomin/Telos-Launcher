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

    LaunchedEffect(Unit) {
        viewModel.loadHealthConnectData(context)
    }

    val selectedTab by viewModel.selectedTab
    val steps by viewModel.steps.collectAsStateWithLifecycle()
    val heartRate by viewModel.heartRate.collectAsStateWithLifecycle()
    val sleepHours by viewModel.sleepHours.collectAsStateWithLifecycle()
    val waterIntake by viewModel.waterIntake.collectAsStateWithLifecycle()
    val weight by viewModel.weight.collectAsStateWithLifecycle()
    val heightCm by viewModel.heightCm.collectAsStateWithLifecycle()
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val meals by viewModel.loggedMeals.collectAsStateWithLifecycle()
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

    var showFoodSearch by remember(barcode) { mutableStateOf(barcode.isNotBlank()) }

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
                                        isHealthConnectAvailable -> stringResource(I18nR.string.fit_status_partial)
                                        else -> stringResource(I18nR.string.fit_hardware_sensor_active)
                                    },
                                    fontSize = 9.sp,
                                    color = neonGreen
                                )
                            }
                        }
                    },
                    actions = {
                        if (selectedTab == FitTab.Nutrition) {
                            IconButton(onClick = { showFoodSearch = true }) {
                                Icon(painterResource(BaseR.drawable.search_24px), contentDescription = stringResource(I18nR.string.fit_add_food))
                            }
                        }
                    }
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
                        onClick = { viewModel.selectedTab.value = FitTab.Dashboard },
                        accentColor = neonGreen
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.fit_nutrition),
                        isSelected = selectedTab == FitTab.Nutrition,
                        onClick = { viewModel.selectedTab.value = FitTab.Nutrition },
                        accentColor = neonCyan
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.fit_sources_tab),
                        isSelected = selectedTab == FitTab.Sources,
                        onClick = { viewModel.selectedTab.value = FitTab.Sources },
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
                                                value = calories?.let { "$it kcal" } ?: "420 kcal",
                                            )
                                            MetricRow(
                                                icon = "📍",
                                                label = stringResource(I18nR.string.fit_distance),
                                                value = distanceKm?.let { "%.1f km".format(it) } ?: "4.8 km",
                                            )
                                            MetricRow(icon = "⏱️", label = stringResource(I18nR.string.fit_active_time), value = "42 min")
                                        }
                                    }
                                }
                            }
                        }

                        // Water Intake Card
                        item {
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
                                        Text("$waterIntake / 2500 ml", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00B0FF))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = (waterIntake / 2500f).coerceIn(0f, 1f),
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                        color = Color(0xFF00B0FF),
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(onClick = { viewModel.addWater(250) }, modifier = Modifier.weight(1f)) { Text("+250ml", fontSize = 10.sp) }
                                        Button(onClick = { viewModel.addWater(500) }, modifier = Modifier.weight(1f)) { Text("+500ml", fontSize = 10.sp) }
                                        OutlinedButton(onClick = { viewModel.resetWater() }, modifier = Modifier.weight(1f)) { Text(stringResource(I18nR.string.reset), fontSize = 10.sp) }
                                    }
                                }
                            }
                        }

                        // BMI & Weight Card
                        item {
                            val w = weight ?: 74.5f
                            val hM = heightCm / 100f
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
                                        stringResource(I18nR.string.fit_bmi_status, bmiCategory, w.toString(), heightCm.toString()),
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
                                            Text(heartRate?.toString() ?: "72", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = neonMagenta)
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
                                                sleepMinutes?.let { "${it / 60}h" } ?: "7h",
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
                    // Nutrition Tab
                    val calorieGoal by viewModel.calorieGoal.collectAsStateWithLifecycle()
                    val totalCalories = meals.sumOf { it.calories }
                    val totalProtein = meals.sumOf { it.protein.toDouble() }.toFloat()
                    val totalCarbs = meals.sumOf { it.carbs.toDouble() }.toFloat()
                    val totalFat = meals.sumOf { it.fat.toDouble() }.toFloat()

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(borderColor = neonCyan),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(modifier = Modifier.padding(20.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(stringResource(I18nR.string.fit_nutrition_hud), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text("$totalCalories / $calorieGoal kcal", style = MaterialTheme.typography.bodySmall, color = neonCyan)
                                    }
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceAround
                                    ) {
                                        MacroBadge(label = stringResource(I18nR.string.fit_protein), value = "${totalProtein.toInt()}g", color = neonGreen)
                                        MacroBadge(label = stringResource(I18nR.string.fit_carbs), value = "${totalCarbs.toInt()}g", color = neonCyan)
                                        MacroBadge(label = stringResource(I18nR.string.fit_fat), value = "${totalFat.toInt()}g", color = neonOrange)
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(I18nR.string.fit_meals), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                FilledTonalButton(onClick = { showFoodSearch = true }) {
                                    Text(stringResource(I18nR.string.fit_add_food))
                                }
                            }
                        }

                        items(items = meals, key = { it.id }) { meal ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(borderColor = MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(meal.name, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${mealTypeLabel(meal.category)} • ${meal.grams} g • P: ${meal.protein.toInt()}g | C: ${meal.carbs.toInt()}g | F: ${meal.fat.toInt()}g",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text("${meal.calories} kcal", fontWeight = FontWeight.Bold, color = neonCyan)
                                    IconButton(onClick = { viewModel.removeMeal(meal.id, context) }) {
                                        Icon(
                                            painterResource(BaseR.drawable.delete_24px),
                                            contentDescription = stringResource(I18nR.string.fit_remove_food),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFoodSearch) {
        FoodSearchDialog(
            initialQuery = barcode,
            onDismiss = { showFoodSearch = false },
            onSelectMeal = { meal ->
                viewModel.addMeal(meal, context)
                showFoodSearch = false
            }
        )
    }
}

@Composable
private fun CycleTrackerCard(
    lastPeriodDateMillis: Long,
    cycleLengthDays: Int,
    onLogPeriodStart: () -> Unit
) {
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

@Composable
private fun mealTypeLabel(type: String): String {
    val res = when (type) {
        "breakfast" -> I18nR.string.fit_meal_breakfast
        "lunch" -> I18nR.string.fit_meal_lunch
        "dinner" -> I18nR.string.fit_meal_dinner
        else -> I18nR.string.fit_meal_snack
    }
    return stringResource(res)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoodSearchDialog(
    initialQuery: String,
    onDismiss: () -> Unit,
    onSelectMeal: (LoggedMeal) -> Unit
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<FoodProduct>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var mealType by remember { mutableStateOf("snack") }
    var gramsText by remember { mutableStateOf("100") }
    val grams = gramsText.toIntOrNull()?.coerceIn(1, 5000) ?: 100

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        delay(350)
        results = OpenFoodFactsApi.search(trimmed)
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.fit_food_search_title))  } },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(I18nR.string.fit_food_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    items(listOf("breakfast", "lunch", "dinner", "snack"), key = { it }) { type ->
                        TelosTechPill(
                            text = mealTypeLabel(type),
                            isSelected = mealType == type,
                            onClick = { mealType = type },
                            accentColor = TelosCyber.NeonCyan,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = gramsText,
                    onValueChange = { gramsText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text(stringResource(I18nR.string.fit_serving_grams)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(results, key = { it.code ?: it.displayName() }) { product ->
                            val name = product.displayName().ifBlank { stringResource(I18nR.string.fit_unknown_food) }
                            val brand = product.brands.orEmpty()
                            val nutriments = product.nutriments
                            val kcal100 = nutriments?.energyKcal100g ?: 0f
                            val protein100 = nutriments?.proteins100g ?: 0f
                            val carbs100 = nutriments?.carbohydrates100g ?: 0f
                            val fat100 = nutriments?.fat100g ?: 0f
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val scale = grams / 100f
                                        onSelectMeal(
                                            LoggedMeal(
                                                name = if (brand.isNotEmpty()) "$name ($brand)" else name,
                                                calories = (kcal100 * scale).toInt(),
                                                protein = protein100 * scale,
                                                carbs = carbs100 * scale,
                                                fat = fat100 * scale,
                                                category = mealType,
                                                grams = grams,
                                            )
                                        )
                                    },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2)
                                    if (brand.isNotEmpty()) {
                                        Text(brand, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        "${kcal100.toInt()} kcal/100g • P: ${protein100.toInt()}g | C: ${carbs100.toInt()}g | F: ${fat100.toInt()}g",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val name = query.trim().ifBlank { return@TextButton }
                    onSelectMeal(
                        LoggedMeal(
                            name = name,
                            calories = 0,
                            protein = 0f,
                            carbs = 0f,
                            fat = 0f,
                            category = mealType,
                            grams = grams,
                        ),
                    )
                }
            ) {
                Text(stringResource(I18nR.string.fit_custom_food))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(I18nR.string.close))
            }
        }
    )
}
