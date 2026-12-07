package de.mm20.launcher2.appmanagement.shizuku

/**
 * INVARIANT: After a Telos process restart, do not kill shizuku_server.
 * Restart the server only after a reboot, a newer server in a Telos update, or a manual start.
 */
internal object TelosShizukuBinderLease {
    fun rebooted(savedElapsed: Long, nowElapsed: Long): Boolean =
        savedElapsed > 0L && nowElapsed + 30_000L < savedElapsed

    fun shouldReplaceServer(apkVersion: Int, savedVersion: Int): Boolean =
        savedVersion > 0 && apkVersion > savedVersion
}
