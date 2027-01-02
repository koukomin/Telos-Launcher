package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitSharedExercise

import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.services.health.FitConnection
import de.mm20.launcher2.services.health.FitMetric
import de.mm20.launcher2.services.health.FitWeeklyWorkouts
import de.mm20.launcher2.services.health.FitWeekHealth
import de.mm20.launcher2.services.health.FitWeekReadIssue

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitStrengthProgress(repository: FitJournalRepository, onDismiss: () -> Unit) {
    val history by remember(repository) { repository.observeTraining() }.collectAsStateWithLifecycle(emptyList())
    val moves = remember(history) { history.flatMap { it.sets }.distinctBy(FitStrength::key).sortedBy { it.name } }
    var movement by rememberSaveable { mutableStateOf<String?>(null) }
    var metric by rememberSaveable { mutableIntStateOf(0) }
    var a by rememberSaveable { mutableStateOf<String?>(null) }
    var b by rememberSaveable { mutableStateOf<String?>(null) }
    val first = moves.firstOrNull()
    val active = movement ?: first?.let(FitStrength::key)
    val points = remember(history, active) { active?.let { FitStrength.points(history, it) }.orEmpty() }
    val sessions = remember(history, active) {
        history.filter { workout -> workout.sets.any { FitStrength.key(it) == active } }
    }
    fun value(p: FitLiftPoint) = when (metric) { 0 -> p.bestReps.toDouble(); 1 -> p.topKg; else -> p.volumeKg }
    val metricLabel = when (metric) { 0 -> I18nR.string.fit_reps; 1 -> I18nR.string.fit_weight; else -> I18nR.string.fit_volume }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_training) + " · " + stringResource(I18nR.string.fit_trends)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (moves.isEmpty()) item { Text(stringResource(I18nR.string.at_a_glance_no_data)) }
                else {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            moves.forEach { move ->
                                val key = FitStrength.key(move)
                                FilterChip(active == key, { movement = key; a = null; b = null }, { Text(move.name) })
                            }
                        }
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(I18nR.string.fit_reps, I18nR.string.fit_weight, I18nR.string.fit_volume).forEachIndexed { i, label ->
                                FilterChip(metric == i, { metric = i }, { Text(stringResource(label)) })
                            }
                        }
                        val unitSuffix = when (metric) { 0 -> ""; 1 -> " kg"; else -> " kg" }
                        points.maxOfOrNull(::value)?.let {
                            FitSummaryValue(I18nR.string.fit_record, FitServing.display(it) + unitSuffix)
                        }
                        val barValues = points.take(12).asReversed().map(::value)
                        FitBars(
                            barValues,
                            stringResource(
                                I18nR.string.fit_chart_summary,
                                stringResource(metricLabel),
                                barValues.joinToString(", ") { FitServing.display(it) + unitSuffix },
                            ),
                        )
                        Text(stringResource(metricLabel))
                    }
                    item {
                        val firstSession = sessions.firstOrNull { it.id == a } ?: sessions.firstOrNull()
                        val otherSessions = sessions.filter { candidate ->
                            candidate.id != firstSession?.id && if (firstSession?.routineId != null)
                                candidate.routineId == firstSession.routineId else candidate.title == firstSession?.title
                        }
                        val second = otherSessions.firstOrNull { it.id == b } ?: otherSessions.firstOrNull()
                        if (firstSession != null && second != null) {
                            Text(stringResource(I18nR.string.fit_compare), style = MaterialTheme.typography.titleMedium)
                            // A comparison uses sessions of the same routine title and the same movement.
                            listOf(firstSession, second).forEach { session ->
                                val p = points.firstOrNull { it.id == session.id } ?: return@forEach
                                Text("${session.title} · ${session.day}: ${FitServing.display(value(p))}")
                            }
                        }
                        points.take(12).forEach { p ->
                            TextButton(onClick = { if (a == null || b != null || otherSessions.none { it.id == p.id }) { a = p.id; b = null } else if (a != p.id) b = p.id }) {
                                Text((if (p.id == a || p.id == b) "✓ " else "") + "${p.day} · ${FitServing.display(value(p))}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun FitBars(values: List<Double?>, description: String) {
    val accent = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        Modifier.fillMaxWidth().height(66.dp)
            .clearAndSetSemantics { contentDescription = description }
    ) {
        if (values.isEmpty()) return@Canvas
        val max = (values.filterNotNull().filter { it.isFinite() }.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
        val step = size.width / values.size
        drawLine(line, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f))
        values.forEachIndexed { index, v ->
            if (v != null && v.isFinite()) {
                val height = (size.height * (v.coerceAtLeast(0.0) / max).toFloat()).coerceAtLeast(2f)
                drawRect(accent, Offset(step * (index + 0.2f), size.height - height), Size(step * 0.6f, height))
            }
        }
    }
}

internal object FitWeek {
    fun average(samples: List<Double?>): Pair<Double?, Int> {
        val present = samples.filterNotNull()
        return (present.takeIf { it.isNotEmpty() }?.average()) to present.size
    }
}

@Composable
internal fun FitWeeklyReview(repository: FitJournalRepository, health: FitHealthState, goals: FitGoals, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val today = LocalDate.now()
    val dates = remember(today) { (13 downTo 0).map { today.minusDays(it.toLong()) } }
    val meals by remember(repository, today) { repository.observeMealRange(dates.first().toString(), today.toString()) }
        .collectAsStateWithLifecycle(emptyMap())
    val workouts by remember(repository, today) { repository.observeExerciseRange(dates.first().toString(), today.toString()) }
        .collectAsStateWithLifecycle(emptyList())
    val canReadWorkouts = FitWeeklyWorkouts.canRead(health)
    var workoutSource by rememberSaveable { mutableIntStateOf(0) }
    var retryWorkouts by remember { mutableIntStateOf(0) }
    val imported by key(context, today, canReadWorkouts, health.metricSources[FitMetric.Exercise], retryWorkouts) {
        produceState(FitWeekHealth()) {
            if (canReadWorkouts) value = FitWeeklyWorkouts.fetch(context, dates.first(), today)
        }
    }
    val localWorkouts = remember(workouts) {
        workouts.groupBy { it.day }
    }
    val ext by produceState(emptyMap<FitTrendMetric, FitTrendHistory>(), health.grantedMetrics, today) {
        value = if (!health.sdkAvailable) emptyMap() else coroutineScope {
            val steps = async { FitTrendData.fetch(context, FitTrendMetric.Steps, dates.first(), today) }
            val sleep = async { FitTrendData.fetch(context, FitTrendMetric.Sleep, dates.first(), today) }
            mapOf(FitTrendMetric.Steps to steps.await(), FitTrendMetric.Sleep to sleep.await())
        }
    }
    val localSteps by produceState(emptyMap<LocalDate, Int>(), today) {
        value = withContext(Dispatchers.IO) {
            val prefs = FitDiary.prefs(context)
            dates.mapNotNull { day ->
                if (!prefs.contains("steps_$day")) null else day to FitDiary.loadSteps(context, day.toString())
            }.toMap()
        }
    }
    var metric by rememberSaveable { mutableIntStateOf(0) }
    var day by rememberSaveable { mutableStateOf(today.toString()) }
    val signals = remember(meals, localWorkouts, imported, canReadWorkouts, workoutSource, ext, localSteps, metric, dates, goals.useKj) {
        dates.map { date ->
            when (metric) {
                0 -> ext[FitTrendMetric.Steps]?.values?.get(date) ?: localSteps[date]?.toDouble()
                1 -> meals[date.toString()]?.takeIf(FitNutritionFacts::caloriesComplete)
                    ?.let { FitNutritionFacts.totals(it)["kcal"]?.toDouble() }
                    ?.let { if (goals.useKj) it * 4.184 else it }
                2 -> ext[FitTrendMetric.Sleep]?.values?.get(date)
                else -> FitWeeklyWorkouts.dailyMinutes(date.toString(), localWorkouts.mapValues { (_, v) -> v.map { FitSharedExercise(it.id, it.name, it.minutes, it.day, it.kind, it.endedAt) } }, imported, canReadWorkouts, workoutSource)
            }
        }
    }
    val label = listOf(I18nR.string.fit_steps, I18nR.string.fit_calories, I18nR.string.au_music_sleep, I18nR.string.fit_training)
    val unit = when (metric) { 0 -> ""; 1 -> FitEnergy.unitLabel(goals.useKj); 2 -> "h"; else -> "min" }
    val locale = LocalConfiguration.current.locales[0] ?: java.util.Locale.getDefault()
    val dayFormat = remember(locale) {
        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            .withLocale(locale)
    }
    val chipFormat = remember(locale) {
        java.time.format.DateTimeFormatter.ofPattern("EEE d", locale)
    }
    // Steps/energy averages are whole numbers; 3 fraction digits implied
    // precision the source data does not have.
    fun formatValue(v: Double): String {
        val format = java.text.NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = if (metric == 2) 1 else 0
        }
        return (format.format(v) + " " + unit).trim()
    }
    val active = signals.takeLast(7)
    val previous = signals.take(7)
    val goal = goals.stepGoal.toDouble().takeIf { metric == 0 }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_weekly_review)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        label.forEachIndexed { i, resource -> FilterChip(metric == i, { metric = i }, { Text(stringResource(resource)) }) }
                    }
                    if (metric == 3) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(workoutSource == 0, { workoutSource = 0 }, { Text("Telos Fit") })
                            FilterChip(workoutSource == 1, { workoutSource = 1 }, {
                                Text(stringResource(I18nR.string.fit_source_health_connect))
                            })
                        }
                        Text(stringResource(I18nR.string.fit_workout_totals_separate))
                        if (workoutSource == 1) {
                            when {
                                health.connection == FitConnection.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                health.connection == FitConnection.Slow -> Text(stringResource(I18nR.string.fit_health_slow))
                                health.connection in setOf(FitConnection.Error, FitConnection.Unavailable, FitConnection.UpdateRequired) ->
                                    Text(stringResource(I18nR.string.fit_health_read_error))
                                !canReadWorkouts -> Text(stringResource(I18nR.string.fit_source_grant))
                                imported.issue == FitWeekReadIssue.Slow -> Text(stringResource(I18nR.string.fit_health_slow))
                                imported.issue == FitWeekReadIssue.Permission -> Text(stringResource(I18nR.string.fit_source_grant))
                                imported.issue != null -> Text(stringResource(I18nR.string.fit_health_read_error))
                            }
                            if (canReadWorkouts && imported.issue != null) {
                                TextButton(onClick = { retryWorkouts++ }) { Text(stringResource(I18nR.string.dl_retry)) }
                            }
                        }
                    }
                    FitBars(
                        active,
                        stringResource(
                            I18nR.string.fit_chart_summary,
                            stringResource(label[metric]),
                            active.joinToString(", ") { it?.let(::formatValue) ?: "—" },
                        ),
                    )
                    listOf(previous, active).forEachIndexed { i, samples ->
                        val (mean, logged) = FitWeek.average(samples)
                        val week = if (i == 0) dates.take(7) else dates.takeLast(7)
                        Text(
                            week.first().format(dayFormat) + " – " + week.last().format(dayFormat),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(stringResource(I18nR.string.fit_trend_coverage, logged, 7))
                        Text(stringResource(I18nR.string.fit_daily_average, mean?.let(::formatValue) ?: "—"))
                    }
                    if (goal != null) Text(stringResource(
                        I18nR.string.fit_weekly_goal_days,
                        "${active.count { it != null && it >= goal }} / ${active.count { it != null }}",
                    ))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        dates.takeLast(7).forEach { d ->
                            FilterChip(day == d.toString(), { day = d.toString() }, { Text(d.format(chipFormat)) })
                        }
                    }
                }
                item {
                    val i = dates.indexOfFirst { it.toString() == day }
                    Text(
                        runCatching { LocalDate.parse(day).format(dayFormat) }.getOrDefault(day),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FitSummaryValue(label[metric], signals.getOrNull(i)?.let(::formatValue))
                    if (metric == 1) meals[day].orEmpty().forEach { Text(it.name) }
                    if (metric == 3 && workoutSource == 0) localWorkouts[day].orEmpty().forEach { Text(it.name) }
                    if (metric == 3 && workoutSource == 1 && canReadWorkouts) {
                        imported.records.filter { it.day == day }.distinctBy { it.recordId }.forEach { workout ->
                            Text((workout.title ?: stringResource(I18nR.string.fit_training)) + " · " + workout.origin)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}
