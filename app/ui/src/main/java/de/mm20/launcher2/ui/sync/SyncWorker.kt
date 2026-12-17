package de.mm20.launcher2.ui.sync

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.*
import androidx.work.*
import de.mm20.launcher2.i18n.R as I18nR
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

internal fun scheduleSync(context: Context, setup: Setup) {
    val work = WorkManager.getInstance(context)
    for (task in listOf("update", "purge")) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.DAYS)
            .setInputData(workDataOf("task" to task))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        work.enqueueUniquePeriodicWork("telos-sync-$task", ExistingPeriodicWorkPolicy.KEEP, request)
    }
    for (job in setup.jobs) {
        val name = "telos-daily-${job.id}"
        if (!job.daily) work.cancelUniqueWork(name) else {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(1, TimeUnit.DAYS).setInputData(workDataOf("job" to job.id, "task" to "schedule")).build()
            work.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
// INVARIANT: Every preview ID returned to the UI must identify enqueued work, even if the job is busy.
internal fun enqueue(context: Context, job: SyncJob, preview: Boolean): java.util.UUID {
    val constraints = Constraints.Builder().setRequiresCharging(job.charging)
        .setRequiredNetworkType(if (!job.requiresNetwork && !job.wifi && job.ssid.isBlank()) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED)
    val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints.build())
        .setInputData(workDataOf("job" to job.id, "preview" to preview)).build()
    val policy = if (preview) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
    WorkManager.getInstance(context).enqueueUniqueWork("telos-sync-${job.id}", policy, request)
    return request.id
}

class SyncControl : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("job") ?: return
        if (id != SyncStore.running.value) return
        paused = intent.action == "pause"
        WorkManager.getInstance(context).cancelUniqueWork("telos-sync-$id")
    }
    companion object { @Volatile var paused = false }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val notificationId = 9381
    private fun notice(job: SyncJob, p: Progress?): Notification {
        val channel = "telos-sync"
        notifications.createNotificationChannel(NotificationChannel(channel, "Telos Sync", NotificationManager.IMPORTANCE_LOW))
        val builder = Notification.Builder(app, channel).setContentTitle(job.name).setOngoing(true).setOnlyAlertOnce(true)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setContentText("${(p?.speed ?: 0.0).toLong()} B/s")
            .setProgress(100, p?.percent ?: 0, p == null || p.totalBytes == 0L)
        listOf("pause", "cancel").forEachIndexed { i, action ->
            val intent = Intent(app, SyncControl::class.java).setAction(action).putExtra("job", job.id)
            builder.addAction(Notification.Action.Builder(null, app.getString(if (i == 0) I18nR.string.dl_pause else I18nR.string.hc_cancel),
                PendingIntent.getBroadcast(app, i, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
        }
        return builder.build()
    }

    @Suppress("DEPRECATION")
    private fun ready(job: SyncJob): Boolean {
        if (job.charging && !app.getSystemService(BatteryManager::class.java).isCharging) return false
        if (job.battery > 0 && app.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) < job.battery) return false
        if (!job.wifi && job.ssid.isBlank()) return true
        val network = app.getSystemService(ConnectivityManager::class.java)
        if (network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return false
        return job.ssid.isBlank() || app.getSystemService(WifiManager::class.java).connectionInfo.ssid.trim('"') == job.ssid
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val cli = AndroidCli(app)
        val watcher = launch { try { awaitCancellation() } finally { cli.cancel() } }
        try {
            SyncStore.lock.withLock {
                val engine = SyncEngine(app, cli)
                when (inputData.getString("task")) {
                    "update" -> cli.update()
                    "purge" -> { cli.detect(); engine.purge() }
                    else -> {
                        val job = SyncStore.load(app).jobs.find { it.id == inputData.getString("job") } ?: return@withLock Result.failure()
                        if (inputData.getString("task") == "schedule") {
                            if (job.daily) enqueue(app, job, false)
                        } else {
                            if (!ready(job)) return@withLock Result.retry()
                            // CONNECTED alone still permits handover from Wi-Fi to mobile data.
                            val lostConstraint = java.util.concurrent.atomic.AtomicBoolean()
                            val monitor = launch {
                                while (isActive) {
                                    delay(1000)
                                    if (!runCatching { ready(job) }.getOrDefault(false)) {
                                        lostConstraint.set(true)
                                        cli.cancel()
                                        break
                                    }
                                }
                            }
                            try {
                                cli.detect()
                                transfer(job, engine)
                            } catch (e: Exception) {
                                val cancelled = isStopped || e is CancellationException
                                engine.status(job, when {
                                    lostConstraint.get() || (cancelled && SyncControl.paused) -> "Ⅱ"
                                    cancelled -> "×"
                                    else -> "⚠:${syncFailure(e).name}"
                                }, preview = inputData.getBoolean("preview", false))
                                if (lostConstraint.get()) return@withLock Result.retry()
                                // rclone already retries transport failures. Never replay an ambiguous write.
                                if (!cancelled) return@withLock Result.failure()
                                throw e
                            } finally { monitor.cancel() }
                        }
                    }
                }
                Result.success()
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
        finally { watcher.cancel() }
    }

    @Suppress("DEPRECATION")
    private suspend fun transfer(job: SyncJob, engine: SyncEngine) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        setForeground(ForegroundInfo(notificationId, notice(job, null), type))
        val wake = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "telos:sync")
        val wifi = app.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "telos:sync")
        SyncControl.paused = false
        SyncStore.running.value = job.id
        try {
            withTransferLocks({ wake.acquire(6 * 3600000L) }, { if (wake.isHeld) wake.release() },
                { wifi.acquire() }, { if (wifi.isHeld) wifi.release() }) {
                engine.transfer(job, inputData.getBoolean("preview", false)) {
                    SyncStore.progress.value = job.id to it
                    runCatching { notifications.notify(notificationId, notice(job, it)) }
                }
            }
        } finally {
            SyncStore.progress.value = null
            SyncStore.running.value = null
        }
    }
}
internal val Progress.percent get() = (100.0 * bytes / totalBytes.coerceAtLeast(1)).toInt().coerceIn(0, 100)
