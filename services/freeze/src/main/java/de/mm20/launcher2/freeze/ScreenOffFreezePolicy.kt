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

/** Elapsed deadlines are only meaningful in their original boot. */
internal fun autoFreezeSnoozeDeadline(now: Long, deadline: Long, savedBoot: Int, currentBoot: Int): Long =
    if (savedBoot == currentBoot && deadline > now && deadline - now <= 60L * 60L * 1000L) deadline else 0L

/** Do not mistake a successfully posted Island request for a successful freeze. */
internal data class BackgroundFreezeResult(val frozen: Set<String> = emptySet(), val islandRequested: Int = 0)

/** A snooze arriving during preflight must not consume the existing screen-off deadlines. */
internal fun screenOffPendingAfterAttempt(
    pending: Map<String, Long>, due: Set<String>, snoozeDeadline: Long, now: Long,
): Map<String, Long> = if (autoFreezeSnoozeActive(now, snoozeDeadline)) pending else pending - due

/** Explicit manual actions clear the old snooze before execution. A fresh snooze arriving
 * during preflight must still stop that work. Play update maintenance always wins. */
internal fun freezeRequestMayProceed(
    requireAutoEnabled: Boolean, autoEnabled: Boolean, snoozed: Boolean,
    requireScreenOff: Boolean, screenOn: Boolean, playUpdatePaused: Boolean,
): Boolean = !playUpdatePaused && !snoozed &&
    (!requireAutoEnabled || autoEnabled) && (!requireScreenOff || !screenOn)

/** A protected companion must not block other eligible companions or be frozen in their place.
 * Role data is scoped to the current user, so another profile is never inferred safe. */
internal fun automaticFreezeTargets(
    packages: List<String>, currentUser: Boolean, critical: Set<String>, held: Set<String>,
): List<String> = if (!currentUser) emptyList() else packages.distinct().filterNot { it in critical || it in held }
