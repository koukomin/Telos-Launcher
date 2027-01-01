package de.mm20.launcher2.ui.fit

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.VirtualAppAppearance
import de.mm20.launcher2.i18n.R as I18nR

/**
 * One inexact alarm at the next fasting transition (fast end, then eating
 * window end), mirroring [FitMedicationReminder]. Delivery reuses the
 * already-registered [FitReminderReceiver], so no manifest change is needed.
 * Notification text stays generic: no plan, times or health details on the
 * lock screen.
 */
internal object FitFastingReminder {
    internal const val ACTION = "de.mm20.launcher2.FIT_FASTING_REMINDER"
    private const val CHANNEL = "fit_fasting_reminders"
    private const val REQUEST = 1188
    private const val KEY_NEXT_ALARM = "fasting_next_alarm"
    private const val KEY_NOTIFIED_FOR = "fasting_notified_for"

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, FitReminderReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)?.importance !=
            NotificationManager.IMPORTANCE_NONE

    /**
     * (Re)schedules from stored state. Safe to call on boot/time-change and
     * after every start/end/adjust; [deliverDue] is true only when our own
     * alarm fired, so rescheduling never posts a stale notification.
     */
    fun schedule(context: Context, deliverDue: Boolean = false, nowMillis: Long = System.currentTimeMillis()) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        val prefs = FitDiary.prefs(context)
        val config = FitFastingStore.loadConfig(context)
        val session = FitFastingStore.loadSession(context)
        if (!config.reminderEnabled || session == null) {
            manager.cancel(pending)
            prefs.edit().remove(KEY_NEXT_ALARM).apply()
            return
        }
        val previouslyScheduled = prefs.getLong(KEY_NEXT_ALARM, Long.MAX_VALUE)
        if (deliverDue && previouslyScheduled <= nowMillis &&
            prefs.getLong(KEY_NOTIFIED_FOR, 0L) != previouslyScheduled && canNotify(context)
        ) {
            if (runCatching { post(context) }.isSuccess) {
                prefs.edit().putLong(KEY_NOTIFIED_FOR, previouslyScheduled).apply()
            }
        }
        val next = FitFastingMath.nextTransitionMillis(session, nowMillis)
        if (next == null) {
            manager.cancel(pending)
            prefs.edit().remove(KEY_NEXT_ALARM).apply()
            return
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
        prefs.edit().putLong(KEY_NEXT_ALARM, next).apply()
    }

    private fun post(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(I18nR.string.fit_fasting_reminder_channel), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        val launch = PendingIntent.getActivity(
            context, REQUEST, SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reminder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(de.mm20.launcher2.base.R.drawable.ic_glyph_fit)
            .setContentTitle(context.getString(I18nR.string.fit_fasting_reminder_title))
            .setContentText(context.getString(I18nR.string.fit_fasting_reminder_body))
            .setContentIntent(launch).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_SECRET)
        manager.notify(REQUEST, VirtualAppAppearance.decorate(reminder, context, SettingsDeepLinkContract.ROUTE_FIT).build())
    }

    fun isDelivery(intent: Intent): Boolean = intent.action == ACTION
}
