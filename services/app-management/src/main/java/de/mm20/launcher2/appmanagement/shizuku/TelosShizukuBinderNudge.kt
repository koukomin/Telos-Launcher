package de.mm20.launcher2.appmanagement.shizuku

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/** Short-lived process so a running Shizuku server’s BinderSender sees a new pid and resends the binder. */
class TelosShizukuBinderNudge : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        fun poke(context: Context) {
            runCatching {
                context.startService(Intent(context, TelosShizukuBinderNudge::class.java))
            }
        }
    }
}
