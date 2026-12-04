package de.mm20.launcher2.comms.media

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import de.mm20.launcher2.i18n.R as I18nR
import org.koin.core.context.GlobalContext

internal class MediaSleepTimerNotification(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    @SuppressLint("MissingPermission")
    fun show(countdown: String) {
        if (!manager.areNotificationsEnabled()) return
        val title = context.getString(I18nR.string.hc_sleep_timer)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW))
        val icon = android.R.drawable.ic_lock_idle_alarm
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(countdown)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                context.getText(I18nR.string.hc_cancel), action(CANCEL, 1),
            ).build())
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(context, android.R.drawable.ic_input_add),
                context.getString(I18nR.string.au_video_minutes, 10).let { "+$it" }, action(EXTEND, 2),
            ).build())
            .build()
        runCatching { manager.notify(ID, notification) }
    }

    fun hide() = manager.cancel(ID)

    private fun action(name: String, request: Int): PendingIntent = PendingIntent.getBroadcast(
        context, request, Intent(context, MediaSleepTimerReceiver::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CANCEL = "de.mm20.launcher2.media.sleep.CANCEL"
        const val EXTEND = "de.mm20.launcher2.media.sleep.EXTEND"
        private const val CHANNEL = "telos-media-sleep-timer"
        private const val ID = 0x544C5354
    }
}

class MediaSleepTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val timer = GlobalContext.getOrNull()?.getOrNull<MediaSleepTimerManager>() ?: return
        when (intent.action) {
            MediaSleepTimerNotification.CANCEL -> timer.cancel()
            MediaSleepTimerNotification.EXTEND -> timer.extend()
        }
    }
}
