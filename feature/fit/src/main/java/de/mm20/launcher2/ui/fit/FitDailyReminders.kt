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
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.search.VirtualAppAppearance
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Water / meal / weigh-in reminders. Same inexact-alarm pattern as
 * [FitMedicationReminder] and bedtime: one alarm for the earliest trigger,
 * generic notification text (no health data on the lock screen), rescheduled
 * on boot / time / timezone / package-replaced via the manifest receiver.
 * Config lives in its own prefs file so diary storage is untouched.
 */
object FitDailyReminders {
    internal const val ACTION = "de.mm20.launcher2.FIT_DAILY_REMINDER"
    internal const val ACTION_ADD_WATER = "de.mm20.launcher2.FIT_ADD_WATER_250"
    private const val CHANNEL = "fit_daily_reminders"
    private const val REQUEST = 1191
    private const val NOTIFY_BASE = 1192
    private const val PREFS = "fit_daily_reminders"
    private const val KEY_CONFIGS = "configs"
    private const val KEY_NEXT = "next_alarm"
    private const val KEY_NOTIFIED_DAY = "notified_day"
    private const val KEY_NOTIFIED = "notified_kinds"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<FitReminderConfig> =
        FitReminderConfig.decode(prefs(context).getString(KEY_CONFIGS, null))

    fun save(context: Context, configs: List<FitReminderConfig>) {
        prefs(context).edit().putString(KEY_CONFIGS, FitReminderConfig.encode(configs)).apply()
        schedule(context)
    }

    fun permissionState(context: Context): FitNotifyPermission {
        val channelOff = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        return FitNotifyPermissionResolver.resolve(
            sdkInt = Build.VERSION.SDK_INT,
            runtimeGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED,
            notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            channelImportanceNone = channelOff,
        )
    }

    fun canNotify(context: Context): Boolean =
        FitNotifyPermissionResolver.canDeliver(permissionState(context))

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST,
        Intent(context, FitDailyReminderReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun schedule(context: Context, deliverDue: Boolean = false) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        val configs = load(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val next = FitReminderMath.nextTrigger(configs, now, zone)
        if (next == null) {
            manager.cancel(pending)
            prefs(context).edit().remove(KEY_NEXT).apply()
            return
        }
        var dueBlocked = false
        val previouslyScheduled = prefs(context).getLong(KEY_NEXT, Long.MAX_VALUE)
        if (deliverDue || previouslyScheduled <= now.toEpochMilli()) {
            val day = now.atZone(zone).toLocalDate().toString()
            val already = prefs(context).getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
                .takeIf { prefs(context).getString(KEY_NOTIFIED_DAY, null) == day }.orEmpty()
            val due = FitReminderMath.dueKinds(configs, now, zone)
                .filter { it.name !in already }
            if (due.isNotEmpty()) {
                if (!canNotify(context)) {
                    // Keep next_alarm in the past: granting permission later
                    // today can still deliver inside the catch-up window.
                    dueBlocked = true
                } else {
                    due.forEach { post(context, it) }
                    prefs(context).edit().putString(KEY_NOTIFIED_DAY, day)
                        .putStringSet(KEY_NOTIFIED, already + due.map { it.name }).apply()
                }
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second.toEpochMilli(), pending)
        if (!dueBlocked) {
            prefs(context).edit().putLong(KEY_NEXT, next.second.toEpochMilli()).apply()
        }
    }

    private fun titleRes(kind: FitReminderKind): Int = when (kind) {
        FitReminderKind.WATER -> I18nR.string.fit_reminder_water_title
        FitReminderKind.MEAL -> I18nR.string.fit_reminder_meal_title
        FitReminderKind.WEIGH_IN -> I18nR.string.fit_reminder_weigh_title
    }

    private fun post(context: Context, kind: FitReminderKind) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(I18nR.string.fit_reminders_title),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val launchIntent = SettingsDeepLinkContract
            .virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT)
            .putExtra(
                FitQuickAction.EXTRA,
                when (kind) {
                    FitReminderKind.WATER -> FitQuickAction.ADD_WATER_250.extraValue
                    FitReminderKind.MEAL -> FitQuickAction.LOG_MEAL.extraValue
                    FitReminderKind.WEIGH_IN -> FitQuickAction.WEIGH_IN.extraValue
                },
            )
        val launch = PendingIntent.getActivity(
            context, NOTIFY_BASE + kind.ordinal, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(de.mm20.launcher2.base.R.drawable.ic_glyph_fit)
            .setContentTitle(context.getString(titleRes(kind)))
            .setContentText(context.getString(I18nR.string.fit_reminder_generic_text))
            .setContentIntent(launch)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (kind == FitReminderKind.WATER) {
            val addWater = PendingIntent.getBroadcast(
                context, REQUEST + 1,
                Intent(context, FitDailyReminderReceiver::class.java).setAction(ACTION_ADD_WATER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, context.getString(I18nR.string.fit_widget_water), addWater)
        }
        manager.notify(
            NOTIFY_BASE + kind.ordinal,
            VirtualAppAppearance.decorate(builder, context, SettingsDeepLinkContract.ROUTE_FIT).build(),
        )
    }

    /**
     * Dynamic launcher shortcuts (long-press). Call once from app start or when
     * Fit first opens (integration step). All three open Fit carrying [FitQuickAction.EXTRA];
     * consuming the extra at the Fit entry point is the integration step.
     */
    fun publishShortcuts(context: Context) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        fun shortcut(id: String, labelRes: Int, action: FitQuickAction, rank: Int): ShortcutInfo {
            // Shortcuts must launch an activity; one-tap water lives on the
            // widget and the notification action instead.
            val intent = SettingsDeepLinkContract
                .virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT)
                .putExtra(FitQuickAction.EXTRA, action.extraValue)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return ShortcutInfo.Builder(context, id)
                .setShortLabel(context.getString(labelRes))
                .setLongLabel(context.getString(labelRes))
                .setIcon(
                    Icon.createWithResource(
                        context, de.mm20.launcher2.base.R.drawable.ic_glyph_fit,
                    ),
                )
                .setIntent(intent)
                .setRank(rank)
                .build()
        }
        runCatching {
            manager.dynamicShortcuts = listOf(
                shortcut("fit_water", I18nR.string.fit_quick_water, FitQuickAction.ADD_WATER_250, 0),
                shortcut("fit_meal", I18nR.string.fit_quick_meal, FitQuickAction.LOG_MEAL, 1),
                shortcut("fit_weigh", I18nR.string.fit_quick_weigh, FitQuickAction.WEIGH_IN, 2),
            )
        }
    }
}

class FitDailyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            FitDailyReminders.ACTION_ADD_WATER -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        runCatching {
                            FitJournalRepository.get(appContext)
                                .changeWater(FitDiary.today(), 250)
                        }
                        FitHomeWidgetProvider.refresh(appContext)
                    } finally {
                        pending.finish()
                    }
                }
            }
            FitDailyReminders.ACTION,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                val pending = goAsync()
                Thread {
                    try {
                        runCatching {
                            FitDailyReminders.schedule(
                                appContext,
                                deliverDue = intent.action == FitDailyReminders.ACTION,
                            )
                        }
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
            else -> Unit
        }
    }
}
