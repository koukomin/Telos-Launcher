package de.mm20.launcher2.appmanagement.battery

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Unknown activity is deliberately not treated as idle. */
internal enum class DataActivity { Active, Quiet, Unknown }

internal data class MobileTraffic(val rx: Long, val tx: Long, val elapsedMs: Long)

/** Only aggregate counters; no packet inspection, UID attribution or traffic history. */
internal class MobileTrafficMonitor(private val minimumWindowMs: Long = 15_000L) {
    private var previous: MobileTraffic? = null

    fun reset() { previous = null }

    fun sample(current: MobileTraffic?): DataActivity {
        if (current == null || current.rx < 0 || current.tx < 0) {
            reset()
            return DataActivity.Unknown
        }
        val before = previous
        if (before == null || current.elapsedMs < before.elapsedMs ||
            current.rx < before.rx || current.tx < before.tx
        ) {
            previous = current
            return DataActivity.Unknown
        }
        if (current.rx > before.rx || current.tx > before.tx) {
            previous = current
            return DataActivity.Active
        }
        if (current.elapsedMs - before.elapsedMs < minimumWindowMs) return DataActivity.Unknown
        previous = current
        return DataActivity.Quiet
    }
}

internal fun dataActivity(downloads: Boolean?, audio: Boolean?, traffic: DataActivity): DataActivity =
    when {
        downloads == true || audio == true || traffic == DataActivity.Active -> DataActivity.Active
        downloads == null || audio == null || traffic == DataActivity.Unknown -> DataActivity.Unknown
        else -> DataActivity.Quiet
    }

/** Bound the privileged command to the observed default SIM and both unchanged user flags. */
internal fun mobileDataCommand(subId: Int, global: String?, perSim: String?, enabled: Boolean): Array<String> {
    require(subId >= 0)
    return arrayOf(
        "sh", "-c",
        "test \"\$(settings get global multi_sim_data_call)\" = \"\$1\" || exit 77; " +
            "test \"\$(settings get global airplane_mode_on)\" = 0 || exit 77; " +
            "test \"\$(settings get global mobile_data)\" = \"\$3\" || exit 77; " +
            "test \"\$(settings get global mobile_data\$1)\" = \"\$4\" || exit 77; " +
            "exec svc data \"\$2\"",
        "telos-mobile-data", subId.toString(), if (enabled) "enable" else "disable",
        global ?: "null", perSim ?: "null",
    )
}

/** A port must compare fresh actual state, issue at most one write and verify its result. */
internal interface MobileDataPort {
    fun read(): Boolean?
    suspend fun change(expected: Boolean, enabled: Boolean): Boolean
}

/**
 * One screen-off session. Never borrow mobile data that was initially off, never replay a
 * failed or ambiguous operation, and stop intervening after a manual/unknown state change.
 * Callers serialize ticks and wake windows, and finish only after those children are joined.
 */
internal class MobileDataSession(
    private val port: MobileDataPort,
    initiallyEnabled: Boolean?,
) {
    private var abandoned = initiallyEnabled != true
    private var ownsOff = false
    private var quietWindows = 0
    val finished: Boolean get() = abandoned

    suspend fun tick(enabled: Boolean, protect: Boolean, hold: Boolean, activity: DataActivity) {
        if (!checkOwnership()) return
        if (!enabled) {
            restoreOwned()
            abandoned = true
            return
        }
        val protected = hold || (protect && activity != DataActivity.Quiet)
        if (protected) {
            quietWindows = 0
            restoreOwned()
            return
        }
        if (ownsOff) return
        if (protect && ++quietWindows < 2) return
        quietWindows = 0
        // Cancellation must not happen between the actual write and recording its ownership.
        withContext(NonCancellable) {
            if (port.change(expected = true, enabled = false)) ownsOff = true
            else abandoned = true
        }
    }

    /** Keep an owned connection awake; never enable a manually disabled connection. */
    suspend fun beginWakeWindow() {
        quietWindows = 0
        if (checkOwnership()) restoreOwned()
    }

    suspend fun finish() {
        if (checkOwnership()) restoreOwned()
        abandoned = true
    }

    private fun checkOwnership(): Boolean {
        if (abandoned) return false
        if (port.read() != !ownsOff) {
            // A manual toggle, subscription change or unavailable state invalidates this session.
            ownsOff = false
            abandoned = true
            return false
        }
        return true
    }

    private suspend fun restoreOwned() {
        if (!ownsOff) return
        withContext(NonCancellable) {
            // Non-cancellable write and readback. Do not retry an uncertain result.
            val restored = port.change(expected = false, enabled = true)
            ownsOff = false
            if (!restored) abandoned = true
        }
    }
}
