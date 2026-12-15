package de.mm20.launcher2.appmanagement.shizuku

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.jvm.Volatile

/**
 * Shizuku-Next style `adb_wifi_enabled` Observer:
 * Observes `Settings.Global.adb_wifi_enabled`. When the user or system enables Wireless Debugging,
 * Telos Shizuku automatically starts without requiring manual button clicks in the UI.
 */
object TelosAdbWifiObserver {
    private const val TAG = "TelosAdbWifiObserver"
    private var observer: ContentObserver? = null
    @Volatile private var registered = false

    fun register(context: Context) {
        if (registered) return
        val app = context.applicationContext
        val uri: Uri = Settings.Global.getUriFor("adb_wifi_enabled") ?: return

        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, changeUri: Uri?) {
                val enabled = kotlin.runCatching {
                    Settings.Global.getInt(app.contentResolver, "adb_wifi_enabled", 0) == 1
                }.getOrDefault(false)
                Log.i(TAG, "adb_wifi_enabled changed: $enabled")
                if (enabled && !TelosShizukuHost.status.value.running) {
                    CoroutineScope(Dispatchers.IO).launch {
                        TelosShizukuHost.startAutomatically(app, TelosShizukuHost.StartMethod.Wireless)
                    }
                }
            }
        }

        kotlin.runCatching {
            app.contentResolver.registerContentObserver(uri, false, observer!!)
            registered = true
            Log.i(TAG, "Registered adb_wifi_enabled observer")
        }.onFailure { err: Throwable ->
            Log.w(TAG, "Failed to register adb_wifi_enabled observer: ${err.message}")
        }
    }

    fun unregister(context: Context) {
        if (!registered) return
        val app = context.applicationContext
        val obs = observer
        if (obs != null) {
            kotlin.runCatching { app.contentResolver.unregisterContentObserver(obs) }
        }
        observer = null
        registered = false
    }
}
