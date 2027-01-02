package de.mm20.launcher2.freeze

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.notifications.NotificationRepository
import de.mm20.launcher2.preferences.RefreezeSessionRecord
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns refreeze sessions: when Telos itself unfreezes an app (assistant chooser), the app gets
 * its per-app minimum grace and then refreezes only once idle (not foreground, no ongoing
 * notification), even with the screen off. State is persisted in DataStore with epoch deadlines,
 * so it survives process death and reboot (the boot receiver reschedules the alarms).
 * Apps Telos did not unfreeze never get a session and are never auto-refrozen by this engine.
 */
class RefreezeSessionManager internal constructor(
    private val context: Context,
    private val freezeManager: FreezeManager,
    private val settings: FreezeSettings,
    private val usageStats: AppUsageStatsProvider,
    private val notificationRepository: NotificationRepository,
) {
    private val mutex = Mutex()
    val sessions get() = settings.refreezeSessions

    /**
     * Record a session for [packageName] that Telos just unfroze from [priorState].
     * Returns null (and records nothing) when the app was not frozen before.
     */
    suspend fun beginSession(
        packageName: String,
        priorState: AppFreezeState,
        reason: String = "assistant",
    ): RefreezeSessionRecord? = mutex.withLock {
        if (!RefreezeSessionPolicy.shouldStartSession(priorState)) return@withLock null
        val now = System.currentTimeMillis()
        val grace = RefreezeSessionPolicy.graceMinutes(settings.refreezeGraceMinutes.first(), packageName)
        val idle = RefreezeSessionPolicy.idleMinutes(settings.refreezeIdleMinutes.first(), packageName)
        val record = RefreezeSessionRecord(
            packageName = packageName,
            priorState = priorState.name,
            reason = reason,
            startedAtEpochMs = now,
            deadlineEpochMs = RefreezeSessionPolicy.deadlineEpochMs(now, grace),
            graceMinutes = grace,
            idleMinutes = idle,
        )
        settings.saveRefreezeSession(record)
        schedule(record)
        notifySession(record)
        record
    }

    suspend fun extend(packageName: String, addMinutes: Int) = mutex.withLock {
        val record = settings.refreezeSessions.first()[packageName] ?: return@withLock
        val updated = RefreezeSessionPolicy.extended(record, System.currentTimeMillis(), addMinutes)
        settings.saveRefreezeSession(updated)
        schedule(updated)
        notifySession(updated)
    }

    /** Explicit user action from the session card/notification: freeze now, idle or not. */
    suspend fun freezeNow(packageName: String): Boolean = mutex.withLock {
        val record = settings.refreezeSessions.first()[packageName] ?: return@withLock false
        refreezeLocked(record)
    }

    /** Drop a session without freezing (user took over the app manually). */
    suspend fun cancelSession(packageName: String) = mutex.withLock {
        settings.removeRefreezeSession(packageName)
        cancelAlarm(packageName)
        cancelNotification(packageName)
    }

    /** Alarm/boot entry point: evaluate every due session, reschedule the rest. */
    suspend fun dispatch() = mutex.withLock {
        val now = System.currentTimeMillis()
        for (record in settings.refreezeSessions.first().values) {
            when (RefreezeSessionPolicy.decide(
                record, now, isForeground(record.packageName), hasOngoingNotification(record.packageName),
            )) {
                RefreezeSessionPolicy.Decision.Never -> notifySession(record)
                RefreezeSessionPolicy.Decision.Wait -> { schedule(record); notifySession(record) }
                RefreezeSessionPolicy.Decision.PostponeIdle -> {
                    val updated = record.copy(
                        deadlineEpochMs = RefreezeSessionPolicy.postponedDeadline(now, record.idleMinutes),
                    )
                    settings.saveRefreezeSession(updated)
                    schedule(updated)
                    notifySession(updated, postponed = true)
                }
                RefreezeSessionPolicy.Decision.Refreeze -> {
                    if (!refreezeLocked(record)) {
                        // Backend unavailable right now: retry shortly instead of dropping the
                        // session (dropping it would leave the app thawed forever, silently).
                        val retry = record.copy(deadlineEpochMs = now + RETRY_MS)
                        settings.saveRefreezeSession(retry)
                        schedule(retry)
                        notifySession(retry, failed = true)
                    }
                }
            }
        }
    }

    /** Reschedule alarms + notifications after boot or process recreation. */
    suspend fun restore() = dispatch()

    private suspend fun refreezeLocked(record: RefreezeSessionRecord): Boolean {
        val pkg = record.packageName
        if (freezeManager.isFrozen(pkg)) {
            settings.removeRefreezeSession(pkg)
            cancelAlarm(pkg)
            cancelNotification(pkg)
            return true
        }
        val frozen = freezeManager.refreezeSession(pkg, RefreezeSessionPolicy.priorState(record))
        if (frozen) {
            settings.removeRefreezeSession(pkg)
            cancelAlarm(pkg)
            cancelNotification(pkg)
        }
        return frozen
    }

    private fun isForeground(packageName: String): Boolean {
        val current = usageStats.currentForegroundPackage()
        if (current == packageName) return true
        return current == null && usageStats.lastForegroundPackage() == packageName &&
            context.getSystemService<android.os.PowerManager>()?.isInteractive != false
    }

    private suspend fun hasOngoingNotification(packageName: String): Boolean =
        notificationRepository.notifications.first().any {
            it.packageName == packageName && !it.isGroupSummary &&
                it.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0
        }

    private fun alarmIntent(packageName: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_BASE,
        Intent(context, RefreezeSessionReceiver::class.java)
            .setAction(ACTION_REFREEZE_DUE)
            .setData(sessionUri(packageName))
            .putExtra(EXTRA_PACKAGE, packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(record: RefreezeSessionRecord) {
        val alarmManager = context.getSystemService<AlarmManager>() ?: return
        if (record.deadlineEpochMs == 0L) {
            alarmManager.cancel(alarmIntent(record.packageName))
            return
        }
        // setAndAllowWhileIdle: fires in Doze/screen-off, which is exactly the point.
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, record.deadlineEpochMs, alarmIntent(record.packageName),
        )
    }

    private fun cancelAlarm(packageName: String) {
        context.getSystemService<AlarmManager>()?.cancel(alarmIntent(packageName))
    }

    // Intent extras are not part of PendingIntent identity. A unique data URI prevents a
    // hash collision from replacing another app's alarm or notification action.
    private fun sessionUri(packageName: String): Uri =
        Uri.Builder().scheme("telos-refreeze").authority("session").appendPath(packageName).build()

    private fun cancelNotification(packageName: String) {
        context.getSystemService<NotificationManager>()?.cancel(packageName, NOTIFICATION_BASE)
    }

    private fun actionIntent(packageName: String, action: String, requestOffset: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_BASE + 0x400 + requestOffset,
            Intent(context, RefreezeSessionReceiver::class.java)
                .setAction(action)
                .setData(sessionUri(packageName))
                .putExtra(EXTRA_PACKAGE, packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    @SuppressLint("MissingPermission")
    private fun notifySession(
        record: RefreezeSessionRecord,
        postponed: Boolean = false,
        failed: Boolean = false,
    ) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(I18nR.string.refreeze_session_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val label = runCatching {
            context.packageManager.getApplicationInfo(
                record.packageName,
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
            ).loadLabel(context.packageManager).toString()
        }.getOrDefault(record.packageName)
        val now = System.currentTimeMillis()
        val remaining = RefreezeSessionPolicy.remainingMinutes(record, now)
        val text = when {
            failed -> context.getString(I18nR.string.refreeze_session_failed, label)
            remaining == null -> context.getString(I18nR.string.refreeze_session_never, label)
            postponed -> context.getString(I18nR.string.refreeze_session_postponed, label, remaining)
            else -> context.getString(I18nR.string.refreeze_session_countdown, label, remaining)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(context.getString(I18nR.string.refreeze_session_title, label))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_lock_idle_alarm,
                context.getString(I18nR.string.refreeze_session_extend_15),
                actionIntent(record.packageName, ACTION_EXTEND_15, 0),
            )
            .addAction(
                android.R.drawable.ic_lock_idle_alarm,
                context.getString(I18nR.string.refreeze_session_extend_60),
                actionIntent(record.packageName, ACTION_EXTEND_60, 0x400),
            )
            .addAction(
                android.R.drawable.ic_lock_idle_lock,
                context.getString(I18nR.string.refreeze_session_freeze_now),
                actionIntent(record.packageName, ACTION_FREEZE_NOW, 0x800),
            )
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            runCatching {
                NotificationManagerCompat.from(context).notify(record.packageName, NOTIFICATION_BASE, builder.build())
            }
        }
    }

    companion object {
        const val ACTION_REFREEZE_DUE = "de.mm20.launcher2.freeze.ACTION_REFREEZE_DUE"
        const val ACTION_EXTEND_15 = "de.mm20.launcher2.freeze.ACTION_REFREEZE_EXTEND_15"
        const val ACTION_EXTEND_60 = "de.mm20.launcher2.freeze.ACTION_REFREEZE_EXTEND_60"
        const val ACTION_FREEZE_NOW = "de.mm20.launcher2.freeze.ACTION_REFREEZE_FREEZE_NOW"
        const val EXTRA_PACKAGE = "package"
        private const val CHANNEL_ID = "refreeze_session"
        private const val NOTIFICATION_BASE = 4910
        private const val REQUEST_BASE = 49100
        private const val RETRY_MS = 5L * 60L * 1000L
    }
}
