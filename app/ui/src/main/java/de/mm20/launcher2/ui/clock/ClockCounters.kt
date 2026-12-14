package de.mm20.launcher2.ui.clock

// INVARIANT: Values are derived from a monotonic clock, never from the number of UI ticks.
internal data class ClockCountdown(
    val pausedMillis: Long,
    val deadline: Long? = null,
) {
    fun remainingAt(now: Long): Long = deadline?.let { (it - now).coerceAtLeast(0L) } ?: pausedMillis

    fun toggle(now: Long, duration: Long): ClockCountdown {
        val remaining = remainingAt(now)
        if (deadline != null && remaining > 0L) return ClockCountdown(remaining)
        val next = remaining.takeIf { it > 0 } ?: duration
        return if (next > 0) ClockCountdown(next, now + next) else ClockCountdown(0)
    }
}

internal fun countdownDuration(minutes: String): Long =
    minutes.toIntOrNull()?.takeIf { it > 0 }?.times(60_000L) ?: 0L

internal data class ClockStopwatch(
    val pausedMillis: Long = 0L,
    val startedAt: Long? = null,
) {
    fun elapsedAt(now: Long): Long = pausedMillis + (startedAt?.let { (now - it).coerceAtLeast(0L) } ?: 0L)

    fun toggle(now: Long): ClockStopwatch =
        if (startedAt == null) copy(startedAt = now) else ClockStopwatch(elapsedAt(now))
}
