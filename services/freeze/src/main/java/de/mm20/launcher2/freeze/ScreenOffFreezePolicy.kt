package de.mm20.launcher2.freeze

/** Per-app timing overrides the profile only for screen-off/idle triggers. */
internal fun screenOffFreezeDelays(
    candidates: Set<String>, overrides: Map<String, Int>, screenOff: Boolean,
    idle: Boolean, idleMinutes: Int,
): Map<String, Long> = candidates.mapNotNull { pkg ->
    val minutes = overrides[pkg]?.coerceIn(0, 1440)
        ?: if (screenOff) 0 else if (idle) idleMinutes.coerceIn(1, 1440) else null
    minutes?.let { pkg to it * 60_000L }
}.toMap()

internal fun screenOffPlanIsValid(interactive: Boolean, enabled: Boolean, savedBoot: Int, currentBoot: Int): Boolean =
    !interactive && enabled && savedBoot == currentBoot

/** Snooze from the "ready to freeze" notification: auto triggers and the notification stay quiet until [snoozeUntilMillis]. */
internal fun autoFreezeSnoozeActive(nowMillis: Long, snoozeUntilMillis: Long): Boolean =
    snoozeUntilMillis > nowMillis

/** Outcome of one freeze attempt, for the result notification. [frozen] is verified state, never intent. */
internal data class FreezeAttemptResult(val attempted: Int, val frozen: Int) {
    val failed: Int get() = (attempted - frozen).coerceAtLeast(0)
}

internal fun freezeAttemptResult(attempted: Int, frozen: Int): FreezeAttemptResult =
    FreezeAttemptResult(attempted.coerceAtLeast(0), frozen.coerceIn(0, attempted.coerceAtLeast(0)))
