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
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.search.VirtualAppAppearance

internal object FitWorkoutRest {
    private const val CHANNEL = "fit_workout_rest"
    private const val PREF = "workout_rest_notification"
    private const val REQUEST = 1188

    fun enabled(context: Context): Boolean = FitDiary.prefs(context).getBoolean(PREF, false)
    fun setEnabled(context: Context, enabled: Boolean) {
        FitDiary.prefs(context).edit().putBoolean(PREF, enabled).apply()
        if (!enabled) cancel(context)
    }
    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, FitWorkoutRestReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    fun schedule(context: Context, deadline: Long) {
        if (!enabled(context) || !canNotify(context)) return
        context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, intent(context))
    }
    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intent(context))
        context.getSystemService(NotificationManager::class.java)?.cancel(REQUEST)
    }
    fun deliver(context: Context) {
        val draft = FitWorkoutDraftStore.load(context) ?: return
        if (!enabled(context) || !canNotify(context) || draft.restUntil <= 0) return
        if (System.currentTimeMillis() < draft.restUntil) { schedule(context, draft.restUntil); return }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(I18nR.string.fit_rest_timer), NotificationManager.IMPORTANCE_DEFAULT))
        val launch = PendingIntent.getActivity(
            context, REQUEST, SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(de.mm20.launcher2.base.R.drawable.ic_glyph_fit)
            .setContentTitle(context.getString(I18nR.string.fit_rest_finished))
            .setContentText(draft.routine.title)
            .setContentIntent(launch).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        manager.notify(REQUEST, VirtualAppAppearance.decorate(notification, context, SettingsDeepLinkContract.ROUTE_FIT).build())
    }
}

class FitWorkoutRestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { FitWorkoutRest.deliver(context.applicationContext) }
    }
}
