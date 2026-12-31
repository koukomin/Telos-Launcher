package de.mm20.launcher2.compat

import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

/**
 * Single entry point for Shizuku / HiddenApiBypass access.
 *
 * Stage 3 of docs/dev-notes/app-ui-split-plan.md: the raw libraries are
 * `implementation()` dependencies of `:core:compat`, so UI code talks to
 * this bridge instead of importing `rikka.shizuku.*` /
 * `org.lsposed.hiddenapibypass.*` directly. Methods are thin delegates;
 * callers keep their existing `runCatching` guards where they had them.
 */
object ShizukuBridge {

    fun pingBinder(): Boolean = Shizuku.pingBinder()

    fun isPreV11(): Boolean = Shizuku.isPreV11()

    fun hasPermission(): Boolean =
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    fun requestPermission(requestCode: Int) {
        Shizuku.requestPermission(requestCode)
    }

    fun getUid(): Int = Shizuku.getUid()

    /**
     * Registers binder-received (sticky), binder-dead and
     * permission-result listeners that all invoke [onChanged].
     * Returns a function that unregisters all three.
     */
    fun registerConnectionListeners(onChanged: () -> Unit): () -> Unit {
        val received = Shizuku.OnBinderReceivedListener { onChanged() }
        val dead = Shizuku.OnBinderDeadListener { onChanged() }
        val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> onChanged() }
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
        return {
            Shizuku.removeBinderReceivedListener(received)
            Shizuku.removeBinderDeadListener(dead)
            Shizuku.removeRequestPermissionResultListener(permission)
        }
    }

    /**
     * Requests Shizuku permission for [requestCode] and reports the grant
     * result to [onResult] exactly once (also on request failure, as
     * `false`). Returns a function that unregisters the listener, for
     * cancellation.
     */
    fun requestPermission(requestCode: Int, onResult: (Boolean) -> Unit): () -> Unit {
        var delivered = false
        lateinit var listener: Shizuku.OnRequestPermissionResultListener
        listener = Shizuku.OnRequestPermissionResultListener { code, grantResult ->
            if (code != requestCode || delivered) return@OnRequestPermissionResultListener
            delivered = true
            Shizuku.removeRequestPermissionResultListener(listener)
            onResult(grantResult == PackageManager.PERMISSION_GRANTED)
        }
        Shizuku.addRequestPermissionResultListener(listener)
        try {
            Shizuku.requestPermission(requestCode)
        } catch (_: Exception) {
            Shizuku.removeRequestPermissionResultListener(listener)
            if (!delivered) {
                delivered = true
                onResult(false)
            }
        }
        return { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    /** Requires Android P or newer. Lookup failures propagate to the caller. */
    fun hiddenMethod(clazz: Class<*>, name: String, vararg parameters: Class<*>) =
        HiddenApiBypass.getDeclaredMethod(clazz, name, *parameters)

    /** Hidden-API reflective invoke; `null` below Android P or on failure. */
    fun hiddenInvoke(clazz: Class<*>, target: Any?, method: String, vararg args: Any?): Any? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching { HiddenApiBypass.invoke(clazz, target, method, *args) }.getOrNull()
    }

    fun addHiddenApiExemptions(vararg prefixes: String) {
        HiddenApiBypass.addHiddenApiExemptions(*prefixes)
    }

    /** System-service binder wrapped so calls run with the Shizuku identity. */
    fun wrappedSystemService(name: String): IBinder =
        ShizukuBinderWrapper(SystemServiceHelper.getSystemService(name))
}
