package de.mm20.launcher2.appmanagement.shizuku

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shizako & Shevery style Automation Broadcast Receiver for Tasker, MacroDroid and automation apps:
 * Actions:
 * - `de.mm20.launcher2.action.SHIZUKU_START`
 * - `de.mm20.launcher2.action.SHIZUKU_STOP`
 */
class TelosShizukuAutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        // INVARIANT: Explicit broadcasts bypass intent filters, so only start and stop are accepted here.
        if (action != ACTION_START && action != ACTION_STOP) return
        val app = context.applicationContext
        Log.i(TAG, "Automation broadcast received: $action")

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_START -> TelosShizukuHost.start(app, TelosShizukuHost.StartMethod.Auto)
                    ACTION_STOP -> TelosShizukuHost.stop(app)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Automation action failed: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "TelosShizukuAutomation"
        const val ACTION_START = "de.mm20.launcher2.action.SHIZUKU_START"
        const val ACTION_STOP = "de.mm20.launcher2.action.SHIZUKU_STOP"
    }
}
