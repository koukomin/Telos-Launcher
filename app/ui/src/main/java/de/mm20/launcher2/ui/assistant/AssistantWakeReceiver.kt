package de.mm20.launcher2.ui.assistant

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.mm20.launcher2.freeze.AppFreezeState
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.freeze.RefreezeSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Scheduled wake: unfreeze an assistant at a chosen time and start a refreeze
 * session, so it is ready (and can finish background work) without the user
 * opening it. Does not launch the app UI.
 */
class AssistantWakeReceiver : BroadcastReceiver(), KoinComponent {
    private val freezeManager: FreezeManager by inject()
    private val refreezeSessions: RefreezeSessionManager by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prior = freezeManager.freezeState(pkg)
                if (prior != AppFreezeState.Normal &&
                    freezeManager.unfreezeForSession(pkg)
                ) {
                    refreezeSessions.beginSession(pkg, prior, reason = "scheduled-wake")
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "de.mm20.launcher2.assistant.WAKE_PACKAGE"

        fun schedule(context: Context, packageName: String, atEpochMs: Long) {
            val intent = Intent(context, AssistantWakeReceiver::class.java)
                .putExtra(EXTRA_PACKAGE, packageName)
            val pending = PendingIntent.getBroadcast(
                context,
                packageName.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            // Inexact is fine for a wake-up and needs no exact-alarm permission.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpochMs, pending)
        }
    }
}
