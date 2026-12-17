package de.mm20.launcher2.appmanagement.shizuku

/**
 * INVARIANT: After a Telos process restart, do not kill shizuku_server.
 * The running server owns replacement when its code changes. Automatic recovery must preserve
 * an existing server; client API versions do not identify server code.
 */
internal object TelosShizukuBinderLease {
    fun rebooted(savedElapsed: Long, nowElapsed: Long): Boolean =
        savedElapsed > 0L && nowElapsed + 30_000L < savedElapsed

    // INVARIANT: Try to reattach before requesting a preserving automatic start.
    suspend fun reconnectOrStart(reconnect: suspend () -> Boolean, start: suspend () -> Unit) {
        if (!reconnect()) start()
    }
}
