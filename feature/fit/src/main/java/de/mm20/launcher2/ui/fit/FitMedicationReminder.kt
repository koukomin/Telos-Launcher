package de.mm20.launcher2.ui.fit

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.VirtualAppAppearance
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import de.mm20.launcher2.i18n.R as I18nR

internal enum class FitMedOutcome { Taken, Skipped }
internal data class FitMedEvent(
    val medicationId: String,
    val name: String,
    val day: String,
    val outcome: FitMedOutcome,
)

internal object FitMedicationReminder {
    internal const val ACTION = "de.mm20.launcher2.FIT_MEDICATION_REMINDER"
    private const val CHANNEL = "fit_medication_reminders"
    private const val REQUEST = 1187

    internal fun next(now: Instant, zone: ZoneId, minuteOfDay: Int): Instant {
        val time = LocalTime.ofSecondOfDay(minuteOfDay.coerceIn(0, 1439) * 60L)
        val date = now.atZone(zone).toLocalDate()
        val today = date.atTime(time).atZone(zone).toInstant()
        return if (today > now) today else date.plusDays(1).atTime(time).atZone(zone).toInstant()
    }

    // One inexact alarm is enough for the earliest enabled daily reminder.
    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, FitReminderReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)?.importance !=
            NotificationManager.IMPORTANCE_NONE

    fun schedule(context: Context, deliverDue: Boolean = false) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        val prefs = FitDiary.medicationPrefs(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val date = now.atZone(zone).toLocalDate()
        val items = FitDiary.loadMedications(context)
            .filter { it.reminderMinute != null && it.reminderMinute in 0..1439 }
        if (items.isEmpty()) {
            manager.cancel(pending)
            prefs.edit().remove("next_alarm").apply()
            return
        }
        val previouslyScheduled = prefs.getLong("next_alarm", Long.MAX_VALUE)
        var dueBlocked = false
        if (deliverDue || previouslyScheduled <= now.toEpochMilli()) {
            val events = FitDiary.loadMedEvents(context).filter { it.day == date.toString() }.mapTo(hashSetOf()) { it.medicationId }
            val occurred = prefs.getStringSet("notified_ids", emptySet()).orEmpty().takeIf {
                prefs.getString("notified_day", null) == date.toString()
            }.orEmpty()
            val due = items.filter { item ->
                val time = LocalTime.ofSecondOfDay(requireNotNull(item.reminderMinute) * 60L)
                val target = date.atTime(time).atZone(zone).toInstant()
                item.id !in events && item.id !in occurred && item.takenDay != date.toString() &&
                    !target.isAfter(now) && target.isAfter(now.minusSeconds(4 * 3600L))
            }
            if (due.isNotEmpty()) {
                if (!canNotify(context)) {
                    // Keep next_alarm in the past so granting notifications
                    // later today can still deliver within the catch-up window.
                    dueBlocked = true
                } else if (runCatching { post(context) }.getOrDefault(false)) {
                    prefs.edit().putString("notified_day", date.toString())
                        .putStringSet("notified_ids", occurred + due.map { it.id }).apply()
                }
            }
        }
        val next = items.minOf { next(now, zone, requireNotNull(it.reminderMinute)) }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), pending)
        if (!dueBlocked) prefs.edit().putLong("next_alarm", next.toEpochMilli()).apply()
    }

    private fun post(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(I18nR.string.fit_med_reminder), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        val launch = PendingIntent.getActivity(
            context, REQUEST, SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Keep personal details out of the alarm, notification text and lock screen.
        val reminder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(de.mm20.launcher2.base.R.drawable.ic_glyph_fit)
            .setContentTitle(context.getString(I18nR.string.fit_med_reminder))
            .setContentText(context.getString(I18nR.string.fit_medication_title))
            .setContentIntent(launch).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_SECRET)
        manager.notify(REQUEST, VirtualAppAppearance.decorate(reminder, context, SettingsDeepLinkContract.ROUTE_FIT).build())
        return true
    }

    fun isDelivery(intent: Intent): Boolean = intent.action == ACTION
}

class FitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Explicit broadcasts are not constrained by the receiver's manifest filters.
        if (intent.action != FitMedicationReminder.ACTION &&
            intent.action != FitFastingReminder.ACTION &&
            intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_TIME_CHANGED &&
            intent.action != Intent.ACTION_TIMEZONE_CHANGED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        val pending = goAsync()
        Thread {
            try {
                runCatching { FitMedicationReminder.schedule(context.applicationContext, FitMedicationReminder.isDelivery(intent)) }
                // Fasting shares this receiver so no new manifest entry is needed.
                runCatching { FitFastingReminder.schedule(context.applicationContext, FitFastingReminder.isDelivery(intent)) }
            } finally { pending.finish() }
        }.start()
    }
}
