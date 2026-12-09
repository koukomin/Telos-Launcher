package de.mm20.launcher2.appmanagement.shizuku

/**
 * INVARIANT: After a Telos process restart, do not kill shizuku_server.
 * The running server owns replacement when its code changes. The launcher can start it
 * after a reboot or by explicit user action; client API versions do not identify server code.
 */
internal object TelosShizukuBinderLease {
    fun rebooted(savedElapsed: Long, nowElapsed: Long): Boolean =
        savedElapsed > 0L && nowElapsed + 30_000L < savedElapsed
}
