package de.mm20.launcher2.services.health

import android.content.Context
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.mm20.launcher2.permissions.HealthConnectAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId

data class FitImportedWorkout(
    val recordId: String,
    val origin: String,
    val clientId: String?,
    val day: String,
    val title: String?,
    val minutes: Double,
)

data class FitWeekWorkout(val day: String, val title: String?, val minutes: Double, val imported: Boolean)

enum class FitWeekReadIssue { Unavailable, Permission, Slow, Failed }
data class FitWeekHealth(
    val records: List<FitImportedWorkout> = emptyList(),
    val minutes: Map<String, Double> = emptyMap(),
    val issue: FitWeekReadIssue? = null,
)

object FitWeeklyWorkouts {
    fun canRead(health: FitHealthState): Boolean =
        health.connection == FitConnection.Connected && health.sdkAvailable && FitMetric.Exercise in health.grantedMetrics

    suspend fun fetch(context: Context, first: LocalDate, today: LocalDate): FitWeekHealth =
        withContext(Dispatchers.IO) { attempt { read(context, first, today) } }

    suspend fun attempt(read: suspend () -> FitWeekHealth): FitWeekHealth =
        try {
            withTimeoutOrNull(6_000L) { read() } ?: FitWeekHealth(issue = FitWeekReadIssue.Slow)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            FitWeekHealth(issue = FitWeekReadIssue.Permission)
        } catch (_: Exception) {
            FitWeekHealth(issue = FitWeekReadIssue.Failed)
        }

    // Keep journal and priority-resolved Health Connect totals distinct; overlap is unknown.
    fun dailyMinutes(day: String, local: Map<String, List<FitSharedExercise>>, health: FitWeekHealth,
        connected: Boolean, source: Int): Double? =
        if (source == 0) local[day]?.takeIf { it.isNotEmpty() }?.sumOf { it.minutes }?.toDouble()
        else if (connected && health.issue == null) health.minutes[day] else null

    private suspend fun read(context: Context, first: LocalDate, today: LocalDate): FitWeekHealth {
        val client = HealthConnectAccess.clientOrNull(context)
            ?: return FitWeekHealth(issue = FitWeekReadIssue.Unavailable)
        if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) !in
            client.permissionController.getGrantedPermissions()
        ) return FitWeekHealth(issue = FitWeekReadIssue.Permission)
        val zone = ZoneId.systemDefault()
        val start = first.atStartOfDay(zone).toInstant()
        val now = Instant.now()
        if (!now.isAfter(start)) return FitWeekHealth()
        val range = TimeRangeFilter.between(start, now)
        val result = mutableListOf<FitImportedWorkout>()
        var token: String? = null
        val seenTokens = hashSetOf<String>()
        var pages = 0
        do {
            val page = client.readRecords(ReadRecordsRequest(
                ExerciseSessionRecord::class, timeRangeFilter = range, pageToken = token,
            ))
            page.records.mapNotNullTo(result) { record ->
                val day = record.endTime.minusNanos(1).atZone(zone).toLocalDate()
                if (day !in first..today) return@mapNotNullTo null
                val minutes = Duration.between(record.startTime, record.endTime).seconds / 60.0
                if (!minutes.isFinite() || minutes < 0) return@mapNotNullTo null
                FitImportedWorkout(
                    record.metadata.id, record.metadata.dataOrigin.packageName, record.metadata.clientRecordId,
                    day.toString(), record.title?.takeIf(String::isNotBlank)?.take(160),
                    minutes,
                )
            }
            token = page.pageToken
            // A repeating token or an unbounded provider must not loop until the timeout.
        } while (token != null && seenTokens.add(token) && ++pages < 50)
        // Health Connect resolves overlapping Activity records using the user's app priorities.
        val end = LocalDateTime.now()
        val begin = first.atStartOfDay()
        val minutes = if (!end.isAfter(begin)) emptyMap() else client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL),
                TimeRangeFilter.between(begin, end), Period.ofDays(1),
            ),
        ).mapNotNull { bucket ->
            bucket.result[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.let {
                val value = it.toMillis() / 60_000.0
                if (value.isFinite() && value >= 0) bucket.startTime.toLocalDate().toString() to value else null
            }
        }.toMap()
        return FitWeekHealth(distinctRecords(result), minutes)
    }

    // INVARIANT: Provider reads are snapshots, never journal writes. Only explicit IDs
    // identify a repeated provider record or a mirror of a local Fit workout.
    fun byDay(
        local: List<FitSharedExercise>,
        provider: List<FitImportedWorkout>,
        ownPackage: String,
        health: FitHealthState,
    ): Map<String, List<FitWeekWorkout>> {
        val sharedIds = local.mapTo(hashSetOf()) {
            FitShareEvent.clientId(FitShareEvent.EXERCISE_OUT, it.id)
        }
        val external = if (canRead(health)) distinctRecords(provider).asSequence()
            .filterNot { it.origin == ownPackage && it.clientId in sharedIds }
            .map { FitWeekWorkout(it.day, it.title, it.minutes, imported = true) }
        else emptySequence()
        return (local.asSequence().map { FitWeekWorkout(it.day, it.name, it.minutes.toDouble(), imported = false) } +
            external).groupBy { it.day }
    }

    fun minutes(workouts: List<FitWeekWorkout>?): Double? =
        workouts?.takeIf { it.isNotEmpty() }?.sumOf { it.minutes }

    // Blank provider IDs are not an identity: distinct records must not collapse into one.
    internal fun distinctRecords(records: List<FitImportedWorkout>): List<FitImportedWorkout> {
        val seen = hashSetOf<String>()
        return records.filter { it.recordId.isBlank() || seen.add(it.recordId) }
    }
}
