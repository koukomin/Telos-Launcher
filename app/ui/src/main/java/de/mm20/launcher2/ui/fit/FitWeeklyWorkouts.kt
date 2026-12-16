package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.mm20.launcher2.permissions.HealthConnectAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class FitImportedWorkout(
    val recordId: String,
    val origin: String,
    val clientId: String?,
    val day: String,
    val title: String?,
    val minutes: Double,
)

internal data class FitWeekWorkout(val day: String, val title: String?, val minutes: Double, val imported: Boolean)

internal object FitWeeklyWorkouts {
    fun canRead(health: FitHealthState): Boolean =
        health.connection == FitConnection.Connected && health.sdkAvailable && FitMetric.Exercise in health.grantedMetrics

    suspend fun fetch(context: Context, first: LocalDate, today: LocalDate): List<FitImportedWorkout> =
        withContext(Dispatchers.IO) {
            try {
                withTimeoutOrNull(6_000L) { read(context, first, today) }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A denied or interrupted provider read has no effect on the journal.
                emptyList()
            }
        }

    private suspend fun read(context: Context, first: LocalDate, today: LocalDate): List<FitImportedWorkout> {
        val client = HealthConnectAccess.clientOrNull(context) ?: return emptyList()
        if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) !in
            client.permissionController.getGrantedPermissions()
        ) return emptyList()
        val zone = ZoneId.systemDefault()
        val start = first.atStartOfDay(zone).toInstant()
        val now = Instant.now()
        if (!now.isAfter(start)) return emptyList()
        val range = TimeRangeFilter.between(start, now)
        val result = mutableListOf<FitImportedWorkout>()
        var token: String? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(
                ExerciseSessionRecord::class, timeRangeFilter = range, pageToken = token,
            ))
            page.records.mapNotNullTo(result) { record ->
                val day = record.endTime.minusNanos(1).atZone(zone).toLocalDate()
                if (day !in first..today) return@mapNotNullTo null
                FitImportedWorkout(
                    record.metadata.id, record.metadata.dataOrigin.packageName, record.metadata.clientRecordId,
                    day.toString(), record.title?.takeIf(String::isNotBlank),
                    Duration.between(record.startTime, record.endTime).seconds / 60.0,
                )
            }
            token = page.pageToken
        } while (token != null)
        return result
    }

    // INVARIANT: Provider reads are snapshots, never journal writes. Only explicit IDs
    // identify a repeated provider record or a mirror of a local Fit workout.
    fun byDay(
        local: List<LoggedExercise>,
        provider: List<FitImportedWorkout>,
        ownPackage: String,
        health: FitHealthState,
    ): Map<String, List<FitWeekWorkout>> {
        val sharedIds = local.mapTo(hashSetOf()) {
            FitShareEvent.clientId(FitJournalRepository.EXERCISE_OUT, it.id)
        }
        val external = if (canRead(health)) provider.asSequence()
            .distinctBy { it.recordId }
            .filterNot { it.origin == ownPackage && it.clientId in sharedIds }
            .map { FitWeekWorkout(it.day, it.title, it.minutes, imported = true) }
        else emptySequence()
        return (local.asSequence().map { FitWeekWorkout(it.day, it.name, it.minutes.toDouble(), imported = false) } +
            external).groupBy { it.day }
    }

    fun minutes(workouts: List<FitWeekWorkout>?): Double? =
        workouts?.takeIf { it.isNotEmpty() }?.sumOf { it.minutes }
}
