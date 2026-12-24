package de.mm20.launcher2.appmanagement.shizuku

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

/** Status notification when the built-in server becomes reachable. */
internal object TelosShizukuStatusNotifier {
    const val CHANNEL = "telos_shizuku_started"
    const val ID = 0x5142

    fun notifyStarted(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    app.getString(I18nR.string.telos_shizuku_started_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setShowBadge(false)
                    description = app.getString(I18nR.string.telos_shizuku_started_text)
                },
            )
        }
        val open = Intent().setClassName(app.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
            .putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_SYSTEM)
            .putExtra(SettingsDeepLinkContract.EXTRA_SYSTEM_TAB, "shizuku")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            app, 6, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(BaseR.drawable.ic_glyph_system)
            .setContentTitle(app.getString(I18nR.string.telos_shizuku_started_title))
            .setContentText(app.getString(I18nR.string.telos_shizuku_started_text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { manager.notify(ID, notification) }
    }
}
