package de.mm20.launcher2.appmanagement.battery

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Observe actual user data preference for the same default data SIM, not connectivity (Wi-Fi/VPN
 * can be connected when data is off). Never write airplane mode or Wi-Fi. Android's svc data
 * command routes through the telephony service; a bare global-setting write does not reliably
 * control the actual data subscription on dual-SIM devices.
 *
 * The Android public API has no compare-and-set or origin attribution for this preference.
 * Check fresh state, default subscription and observer events before writes. An unknown/readback
 * mismatch or detected manual change relinquishes ownership instead of guessing or replaying.
 */
internal class AndroidMobileDataPort(private val context: Context) : MobileDataPort, AutoCloseable {
    private val subId = runCatching { SubscriptionManager.getDefaultDataSubscriptionId() }.getOrDefault(-1)
    private val invalidated = AtomicBoolean(false)
    private val changing = AtomicBoolean(false)
    private data class DataState(val enabled: Boolean, val global: String?, val perSim: String?)
    @Volatile private var expected: DataState? = readActual()
    private var registered = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!changing.get() && readActual() != expected) invalidated.set(true)
        }
    }

    init {
        if (expected != null) {
            val resolver = context.contentResolver
            registered = runCatching {
                listOf("mobile_data", "mobile_data$subId", "multi_sim_data_call", Settings.Global.AIRPLANE_MODE_ON).forEach {
                    resolver.registerContentObserver(Settings.Global.getUriFor(it), false, observer)
                }
                true
            }.getOrElse {
                runCatching { resolver.unregisterContentObserver(observer) }
                false
            }
        }
    }

    private fun readActual(): DataState? = runCatching {
        if (subId < 0 || SubscriptionManager.getDefaultDataSubscriptionId() != subId) return null
        // This is the AOSP default-data subscription setting. If an OEM does not expose
        // an unambiguous matching value, do not issue a default-SIM shell operation.
        if (Settings.Global.getString(context.contentResolver, "multi_sim_data_call") != subId.toString()) return null
        if (Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, -1) != 0) return null
        val telephony = context.getSystemService(TelephonyManager::class.java) ?: return null
        val enabled = telephony.createForSubscriptionId(subId).isDataEnabled
        val global = Settings.Global.getString(context.contentResolver, "mobile_data")
        val perSim = Settings.Global.getString(context.contentResolver, "mobile_data$subId")
        // The raw flags let the observer and shell detect a preference change even
        // before TelephonyManager reports its asynchronous new state.
        if (global !in listOf(null, "0", "1") || perSim !in listOf(null, "0", "1")) return null
        if ((if (enabled) "1" else "0") !in listOf(global, perSim)) return null
        DataState(enabled, global, perSim)
    }.getOrNull()

    override fun read(): Boolean? {
        if (!registered || invalidated.get()) return null
        val actual = readActual()
        if (actual != expected) invalidated.set(true)
        return actual?.enabled.takeUnless { invalidated.get() }
    }

    override suspend fun change(expected: Boolean, enabled: Boolean): Boolean {
        if (read() != expected || enabled == expected) return false
        if (!enabled && context.getSystemService(PowerManager::class.java)?.isInteractive != false) return false
        changing.set(true)
        try {
            // Validate both the current default SIM and the current data state again before
            // dispatch, and guard against a default-SIM switch within the shell itself.
            val before = this.expected ?: return false
            if (invalidated.get() || readActual() != before || before.enabled != expected) return false
            val result = TelosShellEngine.execArgsResult(
                mobileDataCommand(subId, before.global, before.perSim, enabled),
                timeoutMs = 5_000L,
                maxOutputBytes = 2_048,
                retryAfterFailure = false,
            )
            if (!result.isSuccess) {
                invalidated.set(true)
                Log.w("BatteryPolicy", "Mobile data request failed; no automatic retry")
                return false
            }
            var verified: DataState? = null
            repeat(8) {
                val after = readActual()
                if (after?.enabled == enabled && (after.global != before.global || after.perSim != before.perSim)) {
                    if (verified == after) {
                        this.expected = after
                        return true
                    }
                    verified = after
                } else verified = null
                delay(200L)
            }
            invalidated.set(true)
            Log.w("BatteryPolicy", "Mobile data change could not be verified; no automatic retry")
            return false
        } finally {
            changing.set(false)
        }
    }

    override fun close() {
        if (registered) runCatching { context.contentResolver.unregisterContentObserver(observer) }
        registered = false
    }
}
