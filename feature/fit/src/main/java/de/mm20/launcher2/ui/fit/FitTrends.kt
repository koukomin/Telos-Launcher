package de.mm20.launcher2.ui.fit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.services.health.FitConnection

import de.mm20.launcher2.ui.component.virtualAppPopup
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.services.health.HealthTrendMetric
import de.mm20.launcher2.services.health.HealthTrendRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

internal enum class FitTrendMetric { Energy, Protein, Weight, Steps, Sleep }
internal data class FitTrendHistory(
    val values: Map<LocalDate, Double> = emptyMap(),
    val limited: Boolean = false,
    val slow: Boolean = false,
    val failed: Boolean = false,
    val needsPermission: Boolean = false,
)

internal data class FitNutritionDay(val total: Double?, val reported: Int, val entries: Int) {
    val complete: Boolean get() = entries > 0 && reported == entries
}

internal object FitTrendData {
    // INVARIANT: An average may use a nutrition day only when every entry reports the nutrient.
    fun nutritionDay(meals: List<LoggedMeal>?, nutrient: String, multiplier: Double = 1.0): FitNutritionDay? {
        if (meals.isNullOrEmpty()) return null
        val reported = FitNutritionFacts.coverage(meals)[nutrient] ?: 0
        val total = FitNutritionFacts.totals(meals)[nutrient]?.toDouble()?.times(multiplier)
        return FitNutritionDay(total, reported, meals.size)
    }

    val historyPermission: String = HealthTrendRepository.historyPermission

    fun dates(today: LocalDate, days: Int): List<LocalDate> =
        (days - 1 downTo 0).map { today.minusDays(it.toLong()) }

    // Do not draw a line through unmeasured days or silently turn missing data into zero.
    fun adjacent(values: List<Double?>): List<Pair<Int, Int>> =
        (0 until (values.size - 1).coerceAtLeast(0)).filter { values[it] != null && values[it + 1] != null }.map { it to it + 1 }

    suspend fun fetch(context: Context, metric: FitTrendMetric, start: LocalDate, today: LocalDate): FitTrendHistory {
        val healthMetric = when (metric) {
            FitTrendMetric.Steps -> HealthTrendMetric.Steps
            FitTrendMetric.Sleep -> HealthTrendMetric.Sleep
            FitTrendMetric.Weight -> HealthTrendMetric.Weight
            else -> return FitTrendHistory()
        }
        val history = HealthTrendRepository.fetch(context, healthMetric, start, today)
        return FitTrendHistory(
            values = history.values,
            limited = history.limited,
            slow = history.slow,
            failed = history.failed,
            needsPermission = history.needsPermission,
        )
    }
}

@Composable
internal fun FitTrendsPane(
    repository: FitJournalRepository,
    health: FitHealthState,
    goals: FitGoals,
    metric: FitTrendMetric,
    onMetricChange: (FitTrendMetric) -> Unit,
    onHistoryPermission: () -> Unit,
    onRead: () -> Unit,
    openWeightEntry: Boolean = false,
    onWeightEntryOpened: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var weightEntry by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(openWeightEntry) {
        if (openWeightEntry) {
            onWeightEntryOpened()
            weightEntry = ""
        }
    }
    var weightRevision by remember { mutableIntStateOf(0) }
    val today = LocalDate.now()
    var count by rememberSaveable { mutableIntStateOf(7) }
    var showTable by rememberSaveable { mutableStateOf(false) }
    val dates = remember(today, count) { FitTrendData.dates(today, count) }
    val food by remember(repository, dates) { repository.observeMealRange(dates.first().toString(), dates.last().toString()) }
        .collectAsStateWithLifecycle(emptyMap())
    val localState = key(metric, dates, weightRevision) { produceState(emptyMap<LocalDate, Double>()) {
        value = withContext(Dispatchers.IO) {
            when (metric) {
                FitTrendMetric.Weight -> FitDiary.loadWeightLog(context).mapNotNull { (day, kg) ->
                    runCatching { LocalDate.parse(day) }.getOrNull()?.takeIf { it in dates.first()..today }?.let { date ->
                        kg.toDouble().takeIf { it.isFinite() && it > 0 }?.let { date to it }
                    }
                }.toMap()
                FitTrendMetric.Steps -> dates.mapNotNull { day ->
                    FitDiary.prefs(context).getInt("steps_$day", -1).takeIf { it >= 0 }?.let { day to it.toDouble() }
                }.toMap()
                else -> emptyMap()
            }
        }
    } }
    val local by localState
    val isHealth = metric in setOf(FitTrendMetric.Steps, FitTrendMetric.Weight, FitTrendMetric.Sleep)
    val historyState = key(metric, dates, health.connection, health.historyGranted) {
        produceState(FitTrendHistory()) {
            value = if (isHealth && health.sdkAvailable && health.connection != FitConnection.Checking) {
                FitTrendData.fetch(context, metric, dates.first(), today)
            } else FitTrendHistory()
        }
    }
    val history by historyState
    val nutrition = remember(metric, dates, food, goals.useKj) {
        dates.map { date ->
            when (metric) {
                FitTrendMetric.Energy -> FitTrendData.nutritionDay(food[date.toString()], "kcal", if (goals.useKj) 4.184 else 1.0)
                FitTrendMetric.Protein -> FitTrendData.nutritionDay(food[date.toString()], "protein")
                else -> null
            }
        }
    }
    val values = remember(metric, dates, nutrition, local, history) {
        dates.mapIndexed { index, date ->
            when (metric) {
                FitTrendMetric.Energy, FitTrendMetric.Protein ->
                    nutrition[index]?.takeIf { it.complete }?.total?.takeIf { it.isFinite() && it >= 0.0 }
                else -> (history.values[date] ?: local[date])?.takeIf { it.isFinite() && it >= 0.0 }
            }
        }
    }
    val unit = when (metric) {
        FitTrendMetric.Energy -> FitEnergy.unitLabel(goals.useKj)
        FitTrendMetric.Protein -> "g"
        FitTrendMetric.Weight -> "kg"
        FitTrendMetric.Sleep -> "h"
        FitTrendMetric.Steps -> ""
    }
    val observed = values.count { it != null }
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val numberFormat = remember(locale, metric) {
        java.text.NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = if (metric == FitTrendMetric.Steps) 0 else 1
            minimumFractionDigits = if (metric == FitTrendMetric.Steps) 0 else 1
        }
    }
    fun format(number: Double): String =
        (numberFormat.format(number) + " " + unit).trim()
    val formatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale)
    }
    val metricTitle = stringResource(when (metric) {
        FitTrendMetric.Energy -> I18nR.string.fit_calories
        FitTrendMetric.Protein -> I18nR.string.fit_protein
        FitTrendMetric.Weight -> I18nR.string.fit_weight
        FitTrendMetric.Steps -> I18nR.string.fit_steps
        FitTrendMetric.Sleep -> I18nR.string.au_music_sleep
    })
    weightEntry?.let { current ->
        val amount = FitServing.amount(current, max = 500.0)?.takeIf { it >= 1.0 }
        TelosDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { weightEntry = null },
            title = { Text(stringResource(I18nR.string.fit_weight)) },
            text = {
                OutlinedTextField(
                    current, { weightEntry = it.take(9) },
                    label = { Text(stringResource(I18nR.string.fit_weight) + " (kg)") },
                    supportingText = { Text(stringResource(I18nR.string.fit_weight_entry_range)) },
                    isError = current.isNotBlank() && amount == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                )
            },
            confirmButton = {
                TextButton(enabled = amount != null, onClick = {
                    val kg = amount ?: return@TextButton
                    scope.launch {
                        withContext(Dispatchers.IO) { FitDiary.saveWeight(context, kg.toFloat(), today.toString()) }
                        weightEntry = null
                        weightRevision++
                    }
                }) { Text(stringResource(I18nR.string.save)) }
            },
            dismissButton = { TextButton(onClick = { weightEntry = null }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
    LazyColumn(
        Modifier.fillMaxHeight().widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(stringResource(I18nR.string.fit_trends), style = MaterialTheme.typography.headlineSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 30, 90).forEach { days ->
                    FilterChip(selected = count == days, onClick = { count = days },
                        label = { Text("$days ${stringResource(I18nR.string.dl_p3_schedule_days)}") })
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FitTrendMetric.entries.forEach { type ->
                    val title = when (type) {
                        FitTrendMetric.Energy -> I18nR.string.fit_calories
                        FitTrendMetric.Protein -> I18nR.string.fit_protein
                        FitTrendMetric.Weight -> I18nR.string.fit_weight
                        FitTrendMetric.Steps -> I18nR.string.fit_steps
                        FitTrendMetric.Sleep -> I18nR.string.au_music_sleep
                    }
                    FilterChip(selected = metric == type, onClick = { onMetricChange(type) }, label = { Text(stringResource(title)) })
                }
            }
        }
        item {
            if (metric == FitTrendMetric.Energy || metric == FitTrendMetric.Protein) {
                Text(stringResource(I18nR.string.fit_trend_complete_days, observed, count))
                if (nutrition.any { it != null && !it.complete }) Text(stringResource(I18nR.string.fit_facts_known))
            } else Text(stringResource(I18nR.string.fit_trend_coverage, observed, count))
            if (metric == FitTrendMetric.Weight) TextButton(onClick = { weightEntry = local[today]?.let { FitServing.display(it) }.orEmpty() }) {
                Text(stringResource(I18nR.string.hc_add) + " · " + stringResource(I18nR.string.fit_weight))
            }
            if (isHealth && history.limited && health.historyAvailable && !health.historyGranted) {
                TextButton(onClick = onHistoryPermission) { Text(stringResource(I18nR.string.fit_older_health)) }
            }
            if (isHealth && history.needsPermission) TextButton(onClick = onRead) { Text(stringResource(I18nR.string.fit_source_grant)) }
            if (isHealth && history.slow) Text(stringResource(I18nR.string.fit_health_slow))
            if (isHealth && history.failed) Text(stringResource(I18nR.string.fit_health_read_error))
        }
        if (observed == 0) item {
            if (isHealth && health.connection == FitConnection.Checking) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (!history.failed && !history.needsPermission) {
                Text(
                    stringResource(I18nR.string.fit_trend_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (observed > 0) item {
            val all = values.filterNotNull()
            Text(stringResource(I18nR.string.fit_daily_average, format(all.average())))
            // Latest + range: the chart's y-axis is scaled to the data, so the
            // numbers must be visible, not only implied by the line shape.
            values.lastOrNull { it != null }?.let {
                Text(stringResource(I18nR.string.fit_latest_value, format(it)))
            }
            Text(stringResource(
                I18nR.string.fit_range_value,
                format(all.min()), format(all.max()),
            ))
            val chartDescription = stringResource(
                I18nR.string.fit_chart_summary, metricTitle,
                stringResource(I18nR.string.fit_daily_average, format(all.average())) + ". " +
                    stringResource(I18nR.string.fit_range_value, format(all.min()), format(all.max())) + ". " +
                    stringResource(I18nR.string.fit_trend_coverage, observed, count),
            )
            FitTrendChart(values, chartDescription)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dates.first().format(formatter))
                Text(dates.last().format(formatter))
            }
        }
        item { TextButton(onClick = { showTable = !showTable }) { Text(stringResource(I18nR.string.dl_details)) } }
        if (showTable) items(dates.indices.reversed().toList(), key = { dates[it].toString() }) { index ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(dates[index].format(formatter))
                Column {
                    Text((nutrition[index]?.total ?: values[index])?.let(::format)?.trim() ?: "—")
                    nutrition[index]?.takeIf { !it.complete }?.let {
                        Text(stringResource(I18nR.string.fit_reported_entries, it.reported, it.entries))
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun FitTrendChart(values: List<Double?>, description: String) {
    val points = remember(values) { values.filterNotNull().filter { it.isFinite() } }
    val adjacent = remember(values) { FitTrendData.adjacent(values) }
    val min = points.minOrNull() ?: return
    val spread = ((points.maxOrNull() ?: min) - min).coerceAtLeast(0.1)
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        Modifier.fillMaxWidth().heightIn(min = 136.dp)
            .clearAndSetSemantics { contentDescription = description }
    ) {
        fun x(index: Int) = 5.dp.toPx() + (size.width - 10.dp.toPx()) * index / values.lastIndex.coerceAtLeast(1)
        fun y(value: Double) = size.height * (0.9f - 0.8f * ((value - min) / spread).toFloat())
        repeat(3) { line ->
            val level = size.height * (0.1f + line * 0.4f)
            drawLine(grid, Offset(0f, level), Offset(size.width, level))
        }
        adjacent.forEach { (a, b) -> drawLine(color, Offset(x(a), y(values[a]!!)), Offset(x(b), y(values[b]!!)), 2.dp.toPx()) }
        values.forEachIndexed { index, value ->
            if (value != null) drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(x(index), y(value)))
        }
    }
}
