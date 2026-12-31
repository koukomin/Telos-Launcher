package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.mm20.launcher2.services.health.FitHealthSharing
import kotlinx.coroutines.CancellationException

// WorkManager uses this public constructor when the process is recreated.
// The worker stays in :app:ui because it constructs the Fit journal
// repository, which implements the FitShareQueue outbox interface.
class FitHealthShareWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        val repository = FitJournalRepository.get(applicationContext)
        FitHealthSharing.flush(applicationContext, repository)
        if (repository.pendingShares().isEmpty()) Result.success() else Result.retry()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}
