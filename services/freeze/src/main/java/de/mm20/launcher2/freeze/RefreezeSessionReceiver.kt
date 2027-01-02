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
 * Manifest-declared (non-exported) target for refreeze-session alarms, notification actions and
 * boot restore, so they work after process death and reboot.
 */
class RefreezeSessionReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pkg = intent.getStringExtra(RefreezeSessionManager.EXTRA_PACKAGE)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val manager = get<RefreezeSessionManager>()
                when (action) {
                    RefreezeSessionManager.ACTION_REFREEZE_DUE,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> manager.dispatch()
                    RefreezeSessionManager.ACTION_EXTEND_15 -> pkg?.let { manager.extend(it, 15) }
                    RefreezeSessionManager.ACTION_EXTEND_60 -> pkg?.let { manager.extend(it, 60) }
                    RefreezeSessionManager.ACTION_FREEZE_NOW -> pkg?.let { manager.freezeNow(it) }
                }
            } catch (error: Exception) {
                android.util.Log.w("RefreezeSession", "Action $action failed", error)
            } finally {
                pending.finish()
            }
        }
    }
}
