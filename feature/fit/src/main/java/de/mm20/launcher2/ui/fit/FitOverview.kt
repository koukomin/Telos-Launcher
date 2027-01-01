package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.services.health.FitConnection

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.AdaptiveNavigationBar
import de.mm20.launcher2.ui.component.AdaptiveNavigationItem
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosRadialGauge
import de.mm20.launcher2.ui.component.telosTechCard
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

internal fun fitProgress(value: Number?, goal: Int): Float =
    if (goal > 0) value?.toFloat()?.takeIf { it.isFinite() }?.div(goal)?.coerceIn(0f, 1f) ?: 0f else 0f

@Composable
internal fun FitNavigation(current: FitTab, onSelect: (FitTab) -> Unit) {
    BoxWithConstraints {
        val fontScale = LocalConfiguration.current.fontScale
        // Use a scrollable bar when four labels cannot reasonably wrap in the available width.
        val scroll = maxWidth < (360 * fontScale.coerceAtLeast(1f)).dp
        val width = if (scroll) (78 * fontScale.coerceAtLeast(1f)).dp else null
        val tabs = FitTab.entries.filterNot { it == FitTab.Sources }
        AdaptiveNavigationBar(scrollFrom = if (scroll) 0 else null) {
            tabs.forEach { tab ->
                val (label, icon) = when (tab) {
                    FitTab.Dashboard -> I18nR.string.date_today to BaseR.drawable.home_24px
                    FitTab.Activity -> I18nR.string.fit_exercise to BaseR.drawable.fitness_center_24px
                    FitTab.Nutrition -> I18nR.string.fit_nutrition to BaseR.drawable.restaurant_24px
                    FitTab.Trends -> I18nR.string.fit_trends to BaseR.drawable.show_chart_24px
                    FitTab.Sources -> I18nR.string.fit_sources_tab to BaseR.drawable.link_24px
                }
                val requester = remember { BringIntoViewRequester() }
                if (scroll && current == tab) LaunchedEffect(requester) {
                    withFrameNanos { }
                    requester.bringIntoView()
                }
                AdaptiveNavigationItem(
                    selected = current == tab, fixedWidth = width,
                    modifier = Modifier.bringIntoViewRequester(requester),
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp)) },
                    label = { Text(stringResource(label)) },
                )
            }
        }
    }
}

@Composable
internal fun FitOverview(
    day: LocalDate,
    health: FitHealthState,
    steps: Int,
    weight: Float?,
    height: Float?,
    goals: FitGoals,
    meals: List<LoggedMeal>,
    exercises: List<LoggedExercise>,
    water: Int,
    history: FitScoresHistory = FitScoresHistory(),
    localReady: Boolean,
    journalError: Boolean,
    onOpenActivity: () -> Unit,
    onAddFood: () -> Unit,
    onOpenNutrition: () -> Unit,
    onOpenTrends: (FitTrendMetric) -> Unit,
    onOpenSleep: () -> Unit,
    onOpenWellness: () -> Unit,
    onOpenWeek: () -> Unit,
    onOpenSources: () -> Unit,
    onMedications: () -> Unit,
    onWater: (Int) -> Unit,
    onUndoWater: () -> Unit,
    onRetry: () -> Unit,
    cycle: (@Composable () -> Unit)?,
    reminders: @Composable () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0] ?: java.util.Locale.getDefault()
    val dateLabel = remember(day, locale) {
        day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
    }
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val decimals = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }
    val displaySteps = steps.takeIf { steps > 0 || health.day.steps != null }
    val knownCalories = remember(meals) { FitNutritionFacts.totals(meals)["kcal"]?.roundToInt() }
    val complete = remember(meals) { FitNutritionFacts.caloriesComplete(meals) }
    val coverage = remember(meals) { FitNutritionFacts.coverage(meals)["kcal"] ?: 0 }
    fun energy(value: Int) = numbers.format(FitEnergy.toDisplay(value, goals.useKj)) + " " + FitEnergy.unitLabel(goals.useKj)
    val waterGoal = goals.waterMl.takeIf { it > 0 } ?: 2500
    val (layout, changeLayout) = rememberFitTodayLayout()
    var customize by rememberSaveable { mutableStateOf(false) }
    if (customize) FitTodaySettings(layout, changeLayout, onDismiss = { customize = false })
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
    LazyColumn(
        // Cap the column on landscape/tablet widths instead of stretching cards.
        modifier = Modifier.fillMaxHeight().widthIn(max = 840.dp).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("today") {
            Text(stringResource(I18nR.string.date_today), style = MaterialTheme.typography.headlineLarge)
            Text(dateLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (journalError) item("journal-error") {
            FitSummaryCard(I18nR.string.pdft_error_title, TelosCyber.NeonOrange) {
                OutlinedButton(onClick = onRetry) { Text(stringResource(I18nR.string.dl_retry)) }
            }
        } else if (!localReady) item("journal-loading") {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        item("today-settings") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { customize = true }) { Text(stringResource(I18nR.string.fit_today_customize)) }
                TextButton(onClick = onOpenWeek, enabled = localReady) { Text(stringResource(I18nR.string.fit_weekly_review)) }
                TextButton(onClick = onOpenWellness) { Text(stringResource(I18nR.string.fit_bedtime)) }
            }
        }
        item("reminders") { reminders() }
        if (localReady) item("scores") {
            FitScoresCard(
                day = day, health = health, steps = displaySteps, goals = goals,
                exercises = exercises, water = water, history = history,
                numbers = numbers, decimals = decimals,
            )
        }
        for (card in layout.order) {
            if (card in layout.hidden) continue
            when (card) {
                FitTodayCard.Activity -> item("activity") {
                    FitSummaryCard(I18nR.string.fit_steps_motion, TelosCyber.NeonGreen) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.Center) {
                            val gaugeDescription = stringResource(
                                I18nR.string.fit_progress_description,
                                stringResource(I18nR.string.fit_steps),
                                displaySteps?.let(numbers::format) ?: "—",
                                numbers.format(goals.stepGoal),
                            )
                            TelosRadialGauge(
                                progress = fitProgress(displaySteps, goals.stepGoal),
                                valueText = displaySteps?.let(numbers::format) ?: "—",
                                labelText = stringResource(I18nR.string.fit_steps_short),
                                accentColor = TelosCyber.NeonGreen, size = 116.dp,
                                modifier = Modifier.clearAndSetSemantics {
                                    contentDescription = gaugeDescription
                                },
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    (displaySteps?.let(numbers::format) ?: "—") + " / " + numbers.format(goals.stepGoal),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                // Steps are max(sensor, Health Connect) in the ViewModel,
                                // so equality cannot prove the source. Show progress to
                                // the goal instead of a possibly false attribution.
                                if (displaySteps != null) Text(
                                    if (displaySteps >= goals.stepGoal && goals.stepGoal > 0)
                                        stringResource(I18nR.string.fit_steps_goal_reached)
                                    else stringResource(
                                        I18nR.string.fit_steps_remaining,
                                        numbers.format((goals.stepGoal - displaySteps).coerceAtLeast(0)),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FitSummaryValue(I18nR.string.fit_distance, health.day.distanceMeters
                                    ?.takeIf { it.isFinite() && it >= 0 }
                                    ?.let { if (it < 1000.0) numbers.format(it.toLong()) + " m" else decimals.format(it / 1000.0) + " km" })
                                FitSummaryValue(I18nR.string.fit_active_time, health.day.exerciseMinutes?.let { fitMinutesText(it) })
                                // Local sessions may already be in Health Connect; never add them to its total.
                                if (exercises.isNotEmpty()) FitSummaryValue(I18nR.string.fit_training, fitMinutesText(exercises.sumOf { it.minutes.toLong() }))
                                FitSummaryValue(I18nR.string.fit_calories, health.day.caloriesKcal?.let {
                                    numbers.format(FitEnergy.toDisplay(it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), goals.useKj)) + " " + FitEnergy.unitLabel(goals.useKj)
                                })
                            }
                        }
                        Button(onClick = onOpenActivity) { Text(stringResource(I18nR.string.fit_exercise)) }
                    }
                }
                FitTodayCard.Food -> if (localReady) item("food") {
                        FitSummaryCard(I18nR.string.fit_nutrition, TelosCyber.NeonOrange) {
                            Text((knownCalories?.let(::energy) ?: "—") + " / " + energy(goals.calories), style = MaterialTheme.typography.titleLarge)
                            if (!complete) FitCalorieUncertainty(coverage, meals.size)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onAddFood) { Text(stringResource(I18nR.string.fit_add_food)) }
                                TextButton(onClick = onOpenNutrition) { Text(stringResource(I18nR.string.dl_details)) }
                            }
                        }
                    }
                FitTodayCard.Water -> if (localReady) item("water") {
                        FitSummaryCard(I18nR.string.fit_water, TelosCyber.NeonCyan) {
                            Text("${numbers.format(water)} / ${numbers.format(waterGoal)} ml", style = MaterialTheme.typography.titleLarge)
                            val waterDescription = stringResource(
                                I18nR.string.fit_progress_description,
                                stringResource(I18nR.string.fit_water),
                                numbers.format(water) + " ml", numbers.format(waterGoal) + " ml",
                            )
                            LinearProgressIndicator(
                                progress = { fitProgress(water, waterGoal) },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentDescription = waterDescription
                                },
                            )
                            FitScores.water(water, waterGoal)?.let { progress ->
                                Text(
                                    if (progress.remainingMl > 0) stringResource(
                                        I18nR.string.fit_water_remaining,
                                        numbers.format(progress.remainingMl),
                                        progress.glasses250Remaining,
                                        progress.percent,
                                    ) else stringResource(
                                        I18nR.string.fit_water_goal_reached, progress.percent,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { onWater(250) }) { Text("+250 ml") }
                                FilledTonalButton(onClick = { onWater(500) }) { Text("+500 ml") }
                                TextButton(onClick = onUndoWater, enabled = water > 0) { Text(stringResource(I18nR.string.fit_water_undo)) }
                            }
                        }
                    }
                FitTodayCard.Sleep -> item("sleep") {
                    FitSummaryCard(I18nR.string.au_music_sleep, TelosCyber.NeonCyan) {
                        Text(
                            health.day.sleepHours?.takeIf { it.isFinite() && it >= 0f }
                                ?.let { fitMinutesText(kotlin.math.round(it * 60f).toLong()) } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (health.day.sleepHours == null) Text(
                            stringResource(I18nR.string.fit_no_sleep_data),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val sleepScore = fitSleepScoreOf(health)
                        sleepScore.score?.let { score ->
                            Text(
                                stringResource(I18nR.string.fit_sleep_score, score.value),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            FitScoreBreakdown(score)
                        }
                        if (sleepScore.coaching != FitSleepCoaching.NoData) Text(
                            stringResource(
                                when (sleepScore.coaching) {
                                    FitSleepCoaching.ShortDuration -> I18nR.string.fit_sleep_coach_short
                                    FitSleepCoaching.LongDuration -> I18nR.string.fit_sleep_coach_long
                                    FitSleepCoaching.HighAwake -> I18nR.string.fit_sleep_coach_awake
                                    FitSleepCoaching.StageBalance -> I18nR.string.fit_sleep_coach_stages
                                    else -> I18nR.string.fit_sleep_coach_balanced
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(I18nR.string.fit_sleep_score_formula),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (health.day.sleepStages != null) TextButton(onClick = onOpenSleep) { Text(stringResource(I18nR.string.dl_details)) }
                            TextButton(onClick = { onOpenTrends(FitTrendMetric.Sleep) }) { Text(stringResource(I18nR.string.fit_trends)) }
                            TextButton(onClick = onOpenWellness) { Text(stringResource(I18nR.string.fit_bedtime)) }
                        }
                    }
                }
                FitTodayCard.Body -> item("body") {
                    FitSummaryCard(I18nR.string.fit_weight, TelosCyber.NeonOrange) {
                        FitSummaryValue(I18nR.string.fit_weight, weight?.takeIf { it.isFinite() && it > 0f }?.let { decimals.format(it) + " kg" })
                        // The snapshot value is BPM_AVG for the day, not a live reading.
                        FitSummaryValue(I18nR.string.fit_heart_rate_average, health.day.heartRateBpm?.takeIf { it > 0 }?.let { numbers.format(it) + " bpm" })
                        if (weight == null && health.day.heartRateBpm == null && health.day.bodyFatPercent == null) Text(
                            stringResource(I18nR.string.fit_no_body_data),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        health.day.bodyFatPercent?.let { fat ->
                            val measured = health.day.bodyFatAt?.atZone(ZoneId.systemDefault())?.toLocalDate()
                                ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
                            FitSummaryValue(I18nR.string.fit_body_fat, listOfNotNull(decimals.format(fat) + "%", measured).joinToString(" · "))
                        }
                        // Sanity bounds only: a mistyped height (e.g. metres in a cm
                        // field) must not produce an absurd BMI category.
                        if (weight != null && height != null && weight.isFinite() && height.isFinite() &&
                            weight in 20f..500f && height in 50f..250f) {
                            val bmi = weight / ((height / 100f) * (height / 100f))
                            val category = when {
                                bmi < 18.5f -> I18nR.string.fit_bmi_underweight
                                bmi < 25f -> I18nR.string.fit_bmi_normal
                                bmi < 30f -> I18nR.string.fit_bmi_overweight
                                else -> I18nR.string.fit_bmi_obese
                            }
                            FitSummaryValue(I18nR.string.fit_bmi_title, decimals.format(bmi) + " · " + stringResource(category))
                            Text(
                                stringResource(I18nR.string.fit_bmi_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val weightTrend = FitScores.weightTrend(
                            history.weightByDay, day,
                            goals.weightGoalKg.toDouble().takeIf { it > 0.0 },
                        )
                        weightTrend.average7Kg?.let { average ->
                            FitSummaryValue(
                                I18nR.string.fit_weight_average7_label,
                                decimals.format(average) + " kg",
                            )
                        }
                        if (weightTrend.goalKg != null && weightTrend.remainingKg != null) Text(
                            stringResource(
                                I18nR.string.fit_weight_goal_remaining,
                                decimals.format(kotlin.math.abs(weightTrend.remainingKg)),
                                decimals.format(weightTrend.goalKg),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { onOpenTrends(FitTrendMetric.Weight) }) { Text(stringResource(I18nR.string.fit_trends)) }
                    }
                }
                FitTodayCard.Medications -> if (localReady) item("medications") {
                    FitSummaryCard(I18nR.string.fit_medication_title, TelosCyber.NeonMagenta) {
                        FilledTonalButton(onClick = onMedications) { Text(stringResource(I18nR.string.fit_medication_title)) }
                    }
                }
                FitTodayCard.Cycle -> if (cycle != null) item("cycle") { cycle() }
                FitTodayCard.Sources -> item("sources") {
                    FitSummaryCard(I18nR.string.fit_sources_tab, TelosCyber.NeonCyan) {
                        val status = when (health.connection) {
                            FitConnection.Connected -> I18nR.string.fit_health_connected
                            FitConnection.Checking -> null
                            FitConnection.Slow -> I18nR.string.fit_health_slow
                            FitConnection.Error -> I18nR.string.fit_health_read_error
                            FitConnection.PermissionRequired -> I18nR.string.fit_source_grant
                            FitConnection.UpdateRequired -> I18nR.string.fit_health_install_update
                            FitConnection.Unavailable -> I18nR.string.fit_source_health_connect
                        }
                        if (status == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else Text(stringResource(status), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onOpenSources) { Text(stringResource(I18nR.string.fit_sources_tab)) }
                    }
                }
            }
        }
    }
    }
}

@Composable
internal fun FitSummaryCard(
    @StringRes title: Int,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = accent),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(title), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
internal fun FitSummaryValue(@StringRes label: Int, value: String?) {
    // Read label and value as one item instead of two separate stops.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center,
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "—", style = MaterialTheme.typography.bodyMedium)
    }
}

/** "45 min" / "1 h 30 min" instead of decimal hours or raw minute totals. */
internal fun fitMinutesText(totalMinutes: Long): String {
    val minutes = totalMinutes.coerceAtLeast(0L)
    return if (minutes < 60L) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}
