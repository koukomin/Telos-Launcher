package de.mm20.launcher2.base

internal const val STARTUP_WINDOW_MS = 15_000L

internal data class StartupCrashState(
    val lastCrashAt: Long? = null,
    val safeMode: Boolean = false,
) {
    fun crash(uptime: Long, now: Long): StartupCrashState {
        if (safeMode || uptime !in 0 until STARTUP_WINDOW_MS) return this
        return StartupCrashState(now, lastCrashAt?.let { now - it in 0..30_000L } == true)
    }

    fun healthyBoot() = if (safeMode) this else StartupCrashState()

    fun exitSafeMode() = StartupCrashState()
}
