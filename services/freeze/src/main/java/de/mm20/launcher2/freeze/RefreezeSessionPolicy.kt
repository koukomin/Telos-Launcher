package de.mm20.launcher2.freeze

import de.mm20.launcher2.preferences.REFREEZE_DEFAULT_GRACE_MINUTES
import de.mm20.launcher2.preferences.REFREEZE_DEFAULT_IDLE_MINUTES
import de.mm20.launcher2.preferences.REFREEZE_NEVER
import de.mm20.launcher2.preferences.RefreezeSessionRecord

/**
 * Pure decisions for refreeze sessions: apps Telos itself unfroze (e.g. an assistant picked in
 * the chooser) get a minimum grace, then refreeze only once idle. Kept Android-free for tests.
 */
object RefreezeSessionPolicy {
    const val MAX_GRACE_MINUTES = 10080 // one week
    const val MAX_IDLE_MINUTES = 1440
    /** Grace at/above this (or never) earns a battery warning in the session card. */
    const val BATTERY_WARNING_GRACE_MINUTES = 240

    fun graceMinutes(overrides: Map<String, Int>, packageName: String): Int =
        when (val value = overrides[packageName]) {
            null -> REFREEZE_DEFAULT_GRACE_MINUTES
            REFREEZE_NEVER -> REFREEZE_NEVER
            else -> value.coerceIn(0, MAX_GRACE_MINUTES)
        }

    fun idleMinutes(overrides: Map<String, Int>, packageName: String): Int =
        overrides[packageName]?.coerceIn(0, MAX_IDLE_MINUTES) ?: REFREEZE_DEFAULT_IDLE_MINUTES

    /**
     * A session exists only when Telos unfroze a package that was actually frozen. An app that
     * was already thawed (manually, by another tool, never frozen) is never auto-refrozen.
     */
    fun shouldStartSession(priorState: AppFreezeState): Boolean = priorState != AppFreezeState.Normal

    fun deadlineEpochMs(nowEpochMs: Long, graceMinutes: Int): Long =
        if (graceMinutes == REFREEZE_NEVER) 0L else nowEpochMs + graceMinutes.coerceAtLeast(0) * 60_000L

    fun batteryWarning(graceMinutes: Int): Boolean =
        graceMinutes == REFREEZE_NEVER || graceMinutes >= BATTERY_WARNING_GRACE_MINUTES

    enum class Decision { Wait, PostponeIdle, Refreeze, Never }

    /**
     * At/after the deadline: refreeze only when the app is neither foreground nor holding an
     * ongoing notification. While it is active, postpone by the idle window (at least a minute
     * so a zero idle setting still re-checks instead of busy-looping; idle 0 means the user
     * opted out of idle protection, so activity does not postpone).
     */
    fun decide(
        record: RefreezeSessionRecord,
        nowEpochMs: Long,
        foreground: Boolean,
        ongoingNotification: Boolean,
    ): Decision {
        if (record.deadlineEpochMs == 0L) return Decision.Never
        if (nowEpochMs < record.deadlineEpochMs) return Decision.Wait
        val active = foreground || ongoingNotification
        return if (active && record.idleMinutes > 0) Decision.PostponeIdle else Decision.Refreeze
    }

    fun postponedDeadline(nowEpochMs: Long, idleMinutes: Int): Long =
        nowEpochMs + idleMinutes.coerceIn(1, MAX_IDLE_MINUTES) * 60_000L

    fun extended(record: RefreezeSessionRecord, nowEpochMs: Long, addMinutes: Int): RefreezeSessionRecord {
        val base = maxOf(record.deadlineEpochMs, nowEpochMs)
        return record.copy(deadlineEpochMs = base + addMinutes.coerceIn(1, MAX_GRACE_MINUTES) * 60_000L)
    }

    /** Prior frozen state to restore; anything unrecognised falls back to Suspended. */
    fun priorState(record: RefreezeSessionRecord): AppFreezeState =
        AppFreezeState.entries.firstOrNull { it.name == record.priorState && it != AppFreezeState.Normal }
            ?: AppFreezeState.Suspended

    /** Recents-removal delay for one app: per-app grace wins, never = do not freeze, else global. */
    fun recentsDelayMs(graceOverrides: Map<String, Int>, packageName: String, globalGraceMs: Long): Long? =
        when (val value = graceOverrides[packageName]) {
            null -> globalGraceMs.coerceAtLeast(0L)
            REFREEZE_NEVER -> null
            else -> value.coerceIn(0, MAX_GRACE_MINUTES) * 60_000L
        }

    fun remainingMinutes(record: RefreezeSessionRecord, nowEpochMs: Long): Long? =
        if (record.deadlineEpochMs == 0L) null
        else ((record.deadlineEpochMs - nowEpochMs).coerceAtLeast(0L) + 59_999L) / 60_000L
}
