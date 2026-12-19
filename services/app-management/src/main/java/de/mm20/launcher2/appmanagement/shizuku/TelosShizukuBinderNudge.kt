package de.mm20.launcher2.appmanagement.shizuku

import android.app.Application
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process

/**
 * Short-lived `:shizuku_nudge` process so a running Shizuku server's `BinderSender.ProcessObserver`
 * observes a new PID and resends the binder. Exits its own isolated process shortly after stopping
 * so it never lingers as a cached PID that would be ignored on the next reconnect nudge.
 */
class TelosShizukuBinderNudge : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        if (Build.VERSION.SDK_INT >= 28 && Application.getProcessName().endsWith(":shizuku_nudge")) {
            Handler(Looper.getMainLooper()).postDelayed(
                { Process.killProcess(Process.myPid()) },
                300L,
            )
        }
    }

    companion object {
        fun poke(context: Context) {
            runCatching {
                context.startService(Intent(context, TelosShizukuBinderNudge::class.java))
            }
        }
    }
}
