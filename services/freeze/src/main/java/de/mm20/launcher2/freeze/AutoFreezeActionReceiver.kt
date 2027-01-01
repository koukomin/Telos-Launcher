package de.mm20.launcher2.freeze

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/**
 * Manifest-declared (non-exported) target for the "ready to freeze" notification actions.
 * Manifest declaration is the point: when Android has killed the launcher process, a
 * dynamically registered receiver no longer exists and the notification tap would do nothing;
 * this receiver recreates the process (Application onCreate starts Koin) and handles the action.
 */
class AutoFreezeActionReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(AutoFreezeController.ACTION_FREEZE_NOW, AutoFreezeController.ACTION_SNOOZE,
                AutoFreezeController.ACTION_SNOOZE_EXPIRED)) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val controller = get<AutoFreezeController>()
                when (action) {
                    AutoFreezeController.ACTION_FREEZE_NOW -> controller.freezeNowWithFeedback(fromNotification = true)
                    AutoFreezeController.ACTION_SNOOZE -> controller.snoozeAutoFreeze()
                    AutoFreezeController.ACTION_SNOOZE_EXPIRED -> controller.refreshReadyNotification()
                }
            } catch (error: Exception) {
                android.util.Log.w("AutoFreezeAction", "Action $action failed", error)
            } finally {
                pending.finish()
            }
        }
    }
}
