package de.mm20.launcher2.services.health

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Volume
import de.mm20.launcher2.permissions.HealthConnectAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class FitShareEvent(
    val kind: String,
    val id: String,
    val day: String,
    val version: Long,
    val createdAt: Long,
    val entry: String?,
) {
    val clientId get() = clientId(kind, id)

    companion object {
        const val WATER_OUT = "hc_water"
        const val EXERCISE_OUT = "hc_exercise"
        fun clientId(kind: String, id: String) = "telos-fit:$kind:$id"
    }
}

/** Domain view of a logged exercise, so sharing does not depend on the Fit journal types. */
data class FitSharedExercise(
    val id: String,
    val name: String,
    val minutes: Int,
    val day: String,
    val kind: String? = null,
    val endedAt: Long? = null,
)

/** The durable outbox behind Health Connect sharing; implemented by the Fit journal repository. */
interface FitShareQueue {
    val workerClass: Class<out ListenableWorker>
    suspend fun sharingEnabled(): Boolean
    suspend fun pendingShares(): List<FitShareEvent>
    suspend fun isCurrentShare(event: FitShareEvent): Boolean
    suspend fun acknowledgeShare(event: FitShareEvent)
    suspend fun saveShareIssue(issue: FitShareIssue?)
    fun decodeSharedExercise(entry: String): FitSharedExercise
}

enum class FitShareIssue { Provider, Permission, Failed, Slow }

data class FitShareStatus(
    val pending: Int = 0,
    val lastSent: Long? = null,
    val issue: FitShareIssue? = null,
    val sending: Boolean = false,
)

object FitHealthSharing {
    private val active = MutableStateFlow(false)
    val sending = active.asStateFlow()
    private val mutex = Mutex()
    private val waterPermission = HealthPermission.getWritePermission(HydrationRecord::class)
    private val exercisePermission = HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    val permissions = setOf(waterPermission, exercisePermission)

    suspend fun flush(context: Context, repository: FitShareQueue) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pending = repository.pendingShares()
                if (pending.isEmpty()) return@withLock
                active.value = true
                try {
                    // Unacknowledged events survive errors, timeout and permission revocation.
                    val outcome = withTimeoutOrNull(8_000L) {
                        val client = HealthConnectAccess.clientOrNull(context)
                            ?: return@withTimeoutOrNull listOf(FitShareIssue.Provider)
                        val granted = client.permissionController.getGrantedPermissions()
                        val issues = linkedSetOf<FitShareIssue>()
                        for (event in pending) {
                            if (!repository.isCurrentShare(event)) continue
                            val water = event.kind == FitShareEvent.WATER_OUT
                            if ((if (water) waterPermission else exercisePermission) !in granted) {
                                issues += FitShareIssue.Permission
                                continue
                            }
                            try {
                                if (event.entry != null && !isWellFormed(event, repository)) {
                                    // A malformed queued entry can never succeed;
                                    // drop it (with an issue) instead of retrying forever.
                                    issues += FitShareIssue.Failed
                                    repository.acknowledgeShare(event)
                                    continue
                                }
                                if (event.entry == null) {
                                    client.deleteRecords(
                                        if (water) HydrationRecord::class else ExerciseSessionRecord::class,
                                        emptyList(), listOf(event.clientId),
                                    )
                                } else {
                                    val record = if (water) hydration(event) else exercise(event, repository.decodeSharedExercise(requireNotNull(event.entry)))
                                    client.insertRecords(listOf(record))
                                }
                                repository.acknowledgeShare(event)
                            } catch (e: CancellationException) { throw e }
                              catch (_: SecurityException) { issues += FitShareIssue.Permission }
                              catch (_: Exception) { issues += FitShareIssue.Failed }
                        }
                        issues.toList()
                    } ?: listOf(FitShareIssue.Slow)
                    repository.saveShareIssue(outcome.firstOrNull())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SecurityException) {
                    repository.saveShareIssue(FitShareIssue.Permission)
                } catch (_: Exception) {
                    repository.saveShareIssue(FitShareIssue.Failed)
                } finally {
                    active.value = false
                }
            }
        }
    }

    private fun isWellFormed(event: FitShareEvent, repository: FitShareQueue): Boolean = runCatching {
        if (event.kind == FitShareEvent.WATER_OUT) {
            requireNotNull(event.entry).toInt() in 1..100_000 && LocalDate.parse(event.day) != null
        } else {
            val item = repository.decodeSharedExercise(requireNotNull(event.entry))
            item.minutes in 1..1440 && LocalDate.parse(item.day) != null
        }
    }.getOrDefault(false)

    fun hydration(event: FitShareEvent, zone: ZoneId = ZoneId.systemDefault()): HydrationRecord {
        val day = LocalDate.parse(event.day)
        val start = day.atStartOfDay(zone).toInstant()
        val end = Instant.ofEpochMilli(event.createdAt).coerceIn(start.plusMillis(1), day.plusDays(1).atStartOfDay(zone).toInstant())
        return HydrationRecord(
            start, zone.rules.getOffset(start), end, zone.rules.getOffset(end),
            Volume.liters(requireNotNull(event.entry).toInt() / 1000.0),
            Metadata.manualEntry(event.clientId, event.version),
        )
    }

    fun exercise(event: FitShareEvent, item: FitSharedExercise, zone: ZoneId = ZoneId.systemDefault()): ExerciseSessionRecord {
        val day = LocalDate.parse(item.day)
        val startOfDay = day.atStartOfDay(zone).toInstant()
        val endOfDay = day.plusDays(1).atStartOfDay(zone).toInstant()
        val end = Instant.ofEpochMilli(item.endedAt ?: event.createdAt)
            .coerceIn(startOfDay.plusMillis(1), endOfDay)
        val start = end.minus(item.minutes.toLong().coerceIn(1, 1440), ChronoUnit.MINUTES)
        val type = when (item.kind) {
            "walk" -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            "run" -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            "cycle" -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            "weights" -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
            "yoga" -> ExerciseSessionRecord.EXERCISE_TYPE_YOGA
            "swim" -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL
            else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
        }
        return ExerciseSessionRecord(
            startTime = start, startZoneOffset = zone.rules.getOffset(start),
            endTime = end, endZoneOffset = zone.rules.getOffset(end),
            metadata = Metadata.manualEntry(event.clientId, event.version), exerciseType = type,
            title = item.name,
        )
    }

    private const val WORK_NAME = "telos-fit-health-sharing"
    private const val PERIODIC_WORK_NAME = "telos-fit-health-sharing-periodic"

    fun startBackgroundSync(context: Context, workerClass: Class<out ListenableWorker>) {
        val work = PeriodicWorkRequest.Builder(workerClass, 15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, work)
    }

    fun cancelScheduled(context: Context) {
        WorkManager.getInstance(context.applicationContext).apply {
            cancelUniqueWork(WORK_NAME)
            cancelUniqueWork(PERIODIC_WORK_NAME)
        }
    }

    // The queue is committed before scheduling. A fresh request replaces an old one so
    // a new edit arriving as a worker finishes cannot lose its retry.
    private fun schedule(context: Context, workerClass: Class<out ListenableWorker>) {
        val work = OneTimeWorkRequest.Builder(workerClass)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, work)
    }

    suspend fun schedulePending(context: Context, repository: FitShareQueue) {
        if (repository.sharingEnabled()) {
            runCatching { startBackgroundSync(context, repository.workerClass) }
            if (repository.pendingShares().isNotEmpty()) runCatching { schedule(context, repository.workerClass) }
        }
    }

    suspend fun tryFlush(context: Context, repository: FitShareQueue) {
        try {
            schedulePending(context, repository)
            flush(context, repository)
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { /* Keep the durable queue for the next refresh. */ }
    }
}

