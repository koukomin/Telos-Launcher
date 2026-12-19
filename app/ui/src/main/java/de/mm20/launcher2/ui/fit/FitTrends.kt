package de.mm20.launcher2.ui.fit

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.permissions.HealthConnectAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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

    const val historyPermission = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    fun dates(today: LocalDate, days: Int): List<LocalDate> =
        (days - 1 downTo 0).map { today.minusDays(it.toLong()) }

    // Do not draw a line through unmeasured days or silently turn missing data into zero.
    fun adjacent(values: List<Double?>): List<Pair<Int, Int>> =
        (0 until (values.size - 1).coerceAtLeast(0)).filter { values[it] != null && values[it + 1] != null }.map { it to it + 1 }

    suspend fun fetch(context: Context, metric: FitTrendMetric, start: LocalDate, today: LocalDate): FitTrendHistory =
        withContext(Dispatchers.IO) {
            val result = try {
                withTimeoutOrNull(6_000L) { read(context, metric, start, today) }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { FitTrendHistory(failed = true) }
            result ?: FitTrendHistory(slow = true)
        }

    private suspend fun read(context: Context, metric: FitTrendMetric, start: LocalDate, today: LocalDate): FitTrendHistory {
        val client = HealthConnectAccess.clientOrNull(context) ?: return FitTrendHistory()
        val type = when (metric) {
            FitTrendMetric.Steps -> StepsRecord::class
            FitTrendMetric.Sleep -> SleepSessionRecord::class
            FitTrendMetric.Weight -> WeightRecord::class
            else -> return FitTrendHistory()
        }
        val grants = client.permissionController.getGrantedPermissions()
        if (HealthPermission.getReadPermission(type) !in grants) return FitTrendHistory(needsPermission = true)
        val canReadHistory = historyPermission in grants &&
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        // A 28-day start leaves room for the previous noon of the first night and local time offsets.
        val from = if (canReadHistory) start else maxOf(start, today.minusDays(27))
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        suspend fun <T : Any> aggregate(
            counter: AggregateMetric<T>, fromTime: LocalDateTime, until: LocalDateTime,
            dayShift: Long = 0, convert: (T) -> Double,
        ): Map<LocalDate, Double> {
            if (!until.isAfter(fromTime)) return emptyMap()
            return client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(setOf(counter), TimeRangeFilter.between(fromTime, until), Period.ofDays(1)),
            ).mapNotNull { bucket ->
                bucket.result[counter]?.let { bucket.startTime.toLocalDate().plusDays(dayShift) to convert(it) }
            }.toMap()
        }
        val values = when (metric) {
            FitTrendMetric.Steps -> aggregate(StepsRecord.COUNT_TOTAL, from.atStartOfDay(), now) { it.toDouble() }
            FitTrendMetric.Sleep -> aggregate(
                SleepSessionRecord.SLEEP_DURATION_TOTAL, from.minusDays(1).atTime(12, 0),
                minOf(now, today.atTime(12, 0)), dayShift = 1,
            ) { it.toMinutes() / 60.0 }
            FitTrendMetric.Weight -> {
                val points = mutableMapOf<LocalDate, WeightRecord>()
                var token: String? = null
                do {
                    val page = client.readRecords(ReadRecordsRequest(
                        WeightRecord::class, timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), now), pageToken = token,
                    ))
                    page.records.forEach { row ->
                        val date = row.time.atZone(zone).toLocalDate()
                        if (points[date]?.time?.isAfter(row.time) != true) points[date] = row
                    }
                    token = page.pageToken
                } while (token != null)
                points.mapValues { (_, row) -> row.weight.inKilograms }
            }
            else -> emptyMap()
        }
        return FitTrendHistory(values, limited = from != start)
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
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var weightEntry by rememberSaveable { mutableStateOf<String?>(null) }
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
                    nutrition[index]?.takeIf { it.complete }?.total
                else -> history.values[date] ?: local[date]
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
    fun format(number: Double): String = (if (metric == FitTrendMetric.Steps) "%,.0f" else "%,.1f").format(number) + " $unit"
    val formatter = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    weightEntry?.let { current ->
        val amount = FitServing.amount(current, max = 750.0)
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { weightEntry = null },
            title = { Text(stringResource(I18nR.string.fit_weight)) },
            text = {
                OutlinedTextField(current, { weightEntry = it.take(9) }, label = { Text("kg") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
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
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        if (observed > 0) item {
            val all = values.filterNotNull()
            Text(stringResource(I18nR.string.fit_daily_average, format(all.average())))
            FitTrendChart(values)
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

@Composable
private fun FitTrendChart(values: List<Double?>) {
    val points = remember(values) { values.filterNotNull() }
    val adjacent = remember(values) { FitTrendData.adjacent(values) }
    val min = points.minOrNull() ?: return
    val spread = ((points.maxOrNull() ?: min) - min).coerceAtLeast(0.1)
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().heightIn(min = 136.dp)) {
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
