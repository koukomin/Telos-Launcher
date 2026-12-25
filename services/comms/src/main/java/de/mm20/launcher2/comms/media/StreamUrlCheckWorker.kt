package de.mm20.launcher2.comms.media

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.mm20.launcher2.comms.radio.RadioSettings
import de.mm20.launcher2.comms.radio.RadioUrlUpdater
import de.mm20.launcher2.comms.tv.TvSettings
import de.mm20.launcher2.comms.tv.TvUrlUpdater
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * Periodic background worker that checks whether saved Radio station URLs and TV channel streams
 * have changed or gone offline, updating them automatically when working replacements are found.
 *
 * Respects battery-not-low and connected-network constraints so idle launcher battery is unaffected.
 */
class StreamUrlCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

    private val radioUrlUpdater: RadioUrlUpdater by inject()
    private val tvUrlUpdater: TvUrlUpdater by inject()
    private val tvSettings: TvSettings by inject()

    override suspend fun doWork(): Result {
        val radioSettings = RadioSettings(applicationContext)
        val radioValues = radioSettings.values.value
        val now = System.currentTimeMillis()

        if (radioValues.autoCheckUrls) {
            runCatching {
                val summary = radioUrlUpdater.checkAllFavorites()
                radioSettings.update {
                    it.copy(
                        lastUrlCheckAt = now,
                        lastUrlCheckUpdated = summary.updated,
                    )
                }
            }
        }

        if (tvSettings.autoCheckUrls.value && tvSettings.disclaimerShown.value) {
            runCatching {
                val summary = tvUrlUpdater.checkAll()
                tvSettings.recordUrlCheck(
                    checkedAt = now,
                    updatedCount = summary.updated + if (summary.catalogUpdated && summary.updated == 0) 1 else 0,
                )
            }
        }

        return Result.success()
    }

    companion object {
        const val WORK_NAME = "telos_stream_url_check"

        /** Pure schedule calculation kept Android-free for unit tests. */
        fun computeIntervalHours(
            radioEnabled: Boolean,
            radioIntervalHours: Int,
            tvEnabled: Boolean,
            tvIntervalHours: Int,
        ): Int? {
            val enabled = buildList {
                if (radioEnabled) add(radioIntervalHours.coerceIn(3, 24))
                if (tvEnabled) add(tvIntervalHours.coerceIn(3, 24))
            }
            return enabled.minOrNull()
        }

        fun syncSchedule(context: Context, forceUpdate: Boolean = false) {
            val app = context.applicationContext
            val radioValues = RadioSettings(app).values.value
            val tvSettings = TvSettings(app)
            val intervalHours = computeIntervalHours(
                radioEnabled = radioValues.autoCheckUrls,
                radioIntervalHours = radioValues.urlCheckIntervalHours,
                tvEnabled = tvSettings.autoCheckUrls.value,
                tvIntervalHours = tvSettings.urlCheckIntervalHours.value,
            )
            val wm = WorkManager.getInstance(app)
            if (intervalHours == null) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<StreamUrlCheckWorker>(
                intervalHours.toLong(),
                TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                if (forceUpdate) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
