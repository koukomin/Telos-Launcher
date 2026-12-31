package de.mm20.launcher2.ui.sync

import android.app.Application
import androidx.work.Configuration
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class SyncEnqueueTest {
    @Test fun previewsAreQueuedBehindExistingWorkWhileTransfersRemainDeduplicated() {
        val context = RuntimeEnvironment.getApplication()
        WorkManager.initialize(context, Configuration.Builder().build())
        val manager = WorkManager.getInstance(context)
        val job = SyncJob(name = "Photos", local = "/storage/emulated/0/DCIM", remote = "cloud:photos")
        val name = "telos-sync-${job.id}"
        val existing = OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(1, TimeUnit.DAYS).build()
        try {
            manager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, existing).result.get(10, TimeUnit.SECONDS)

            val preview = enqueue(context, job, true)
            val duplicateTransfer = enqueue(context, job, false)

            assertEquals(WorkInfo.State.BLOCKED, manager.getWorkInfoById(preview).get(10, TimeUnit.SECONDS)?.state)
            assertNull(manager.getWorkInfoById(duplicateTransfer).get(10, TimeUnit.SECONDS))
            assertEquals(WorkInfo.State.ENQUEUED, manager.getWorkInfoById(existing.id).get(10, TimeUnit.SECONDS)?.state)
        } finally {
            manager.cancelUniqueWork(name).result.get(10, TimeUnit.SECONDS)
        }
    }
}
