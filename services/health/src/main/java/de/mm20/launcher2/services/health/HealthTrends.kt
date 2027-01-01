package de.mm20.launcher2.services.health

import android.content.Context
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.mm20.launcher2.permissions.HealthConnectAccess
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Health Connect metrics the Fit trends UI can chart, as domain types. */
enum class HealthTrendMetric { Steps, Sleep, Weight }

data class HealthTrendHistory(
    val values: Map<LocalDate, Double> = emptyMap(),
    val limited: Boolean = false,
    val slow: Boolean = false,
    val failed: Boolean = false,
    val needsPermission: Boolean = false,
)

/**
 * Reads daily Health Connect trend values behind domain types, so the Fit
 * UI does not import Health Connect record/aggregate types (stage 3 of
 * docs/dev-notes/app-ui-split-plan.md).
 */
object HealthTrendRepository {

    const val historyPermission = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    suspend fun fetch(
        context: Context,
        metric: HealthTrendMetric,
        start: LocalDate,
        today: LocalDate,
    ): HealthTrendHistory = withContext(Dispatchers.IO) {
        val result = try {
            withTimeoutOrNull(6_000L) { read(context, metric, start, today) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            HealthTrendHistory(failed = true)
        }
        result ?: HealthTrendHistory(slow = true)
    }

    private suspend fun read(
        context: Context,
        metric: HealthTrendMetric,
        start: LocalDate,
        today: LocalDate,
    ): HealthTrendHistory {
        val client = HealthConnectAccess.clientOrNull(context) ?: return HealthTrendHistory()
        val type = when (metric) {
            HealthTrendMetric.Steps -> StepsRecord::class
            HealthTrendMetric.Sleep -> SleepSessionRecord::class
            HealthTrendMetric.Weight -> WeightRecord::class
        }
        val grants = client.permissionController.getGrantedPermissions()
        if (HealthPermission.getReadPermission(type) !in grants) {
            return HealthTrendHistory(needsPermission = true)
        }
        val canReadHistory = historyPermission in grants &&
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        // A 28-day start leaves room for the previous noon of the first night and local time offsets.
        val from = if (canReadHistory) start else maxOf(start, today.minusDays(27))
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        suspend fun <T : Any> aggregate(
            counter: AggregateMetric<T>,
            fromTime: LocalDateTime,
            until: LocalDateTime,
            dayShift: Long = 0,
            convert: (T) -> Double,
        ): Map<LocalDate, Double> {
            if (!until.isAfter(fromTime)) return emptyMap()
            return client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(setOf(counter), TimeRangeFilter.between(fromTime, until), Period.ofDays(1)),
            ).mapNotNull { bucket ->
                bucket.result[counter]?.let { bucket.startTime.toLocalDate().plusDays(dayShift) to convert(it) }
            }.toMap()
        }
        val values = when (metric) {
            HealthTrendMetric.Steps -> aggregate(StepsRecord.COUNT_TOTAL, from.atStartOfDay(), now) { it.toDouble() }
            HealthTrendMetric.Sleep -> aggregate(
                SleepSessionRecord.SLEEP_DURATION_TOTAL, from.minusDays(1).atTime(12, 0),
                minOf(now, today.atTime(12, 0)), dayShift = 1,
            ) { it.toMinutes() / 60.0 }
            HealthTrendMetric.Weight -> {
                val points = mutableMapOf<LocalDate, WeightRecord>()
                var token: String? = null
                val seenTokens = mutableSetOf<String>()
                var pages = 0
                do {
                    val page = client.readRecords(
                        ReadRecordsRequest(
                            WeightRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), now),
                            pageToken = token,
                        ),
                    )
                    page.records.forEach { row ->
                        val date = row.time.atZone(zone).toLocalDate()
                        if (points[date]?.time?.isAfter(row.time) != true) points[date] = row
                    }
                    // Bound pagination: a repeated token must not loop forever
                    // inside the caller's timeout, silently dropping the trend.
                    token = page.pageToken?.takeIf { seenTokens.add(it) && ++pages < 100 }
                } while (token != null)
                points.mapValues { (_, row) -> row.weight.inKilograms }
                    .filterValues { it.isFinite() && it > 0.0 }
            }
        }
        // Never chart NaN/Infinity or negative aggregates from a faulty source.
        return HealthTrendHistory(
            values.filterValues { it.isFinite() && it >= 0.0 },
            limited = from != start,
        )
    }
}
