package de.mm20.launcher2.freeze

import de.mm20.launcher2.preferences.REFREEZE_NEVER
import de.mm20.launcher2.preferences.RefreezeSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreezeSessionPolicyTest {
    private fun record(deadline: Long, idle: Int = 5, grace: Int = 15) = RefreezeSessionRecord(
        packageName = "com.openai.chatgpt",
        priorState = "Suspended",
        deadlineEpochMs = deadline,
        graceMinutes = grace,
        idleMinutes = idle,
    )

    @Test fun onlyFrozenAppsGetSessions() {
        assertTrue(RefreezeSessionPolicy.shouldStartSession(AppFreezeState.Suspended))
        assertTrue(RefreezeSessionPolicy.shouldStartSession(AppFreezeState.Disabled))
        assertTrue(RefreezeSessionPolicy.shouldStartSession(AppFreezeState.Hidden))
        // Manually unfrozen / never frozen: never auto-refrozen by the session engine.
        assertFalse(RefreezeSessionPolicy.shouldStartSession(AppFreezeState.Normal))
    }

    @Test fun graceDefaultsAndNever() {
        assertEquals(15, RefreezeSessionPolicy.graceMinutes(emptyMap(), "a"))
        assertEquals(REFREEZE_NEVER, RefreezeSessionPolicy.graceMinutes(mapOf("a" to -1), "a"))
        assertEquals(0L, RefreezeSessionPolicy.deadlineEpochMs(1_000L, REFREEZE_NEVER))
        assertEquals(1_000L + 30 * 60_000L, RefreezeSessionPolicy.deadlineEpochMs(1_000L, 30))
        assertEquals(5, RefreezeSessionPolicy.idleMinutes(emptyMap(), "a"))
    }

    @Test fun decisionWaitsForGraceThenIdle() {
        val r = record(deadline = 10_000L)
        assertEquals(
            RefreezeSessionPolicy.Decision.Wait,
            RefreezeSessionPolicy.decide(r, 9_999L, foreground = false, ongoingNotification = false),
        )
        assertEquals(
            RefreezeSessionPolicy.Decision.PostponeIdle,
            RefreezeSessionPolicy.decide(r, 10_000L, foreground = true, ongoingNotification = false),
        )
        assertEquals(
            RefreezeSessionPolicy.Decision.PostponeIdle,
            RefreezeSessionPolicy.decide(r, 10_000L, foreground = false, ongoingNotification = true),
        )
        assertEquals(
            RefreezeSessionPolicy.Decision.Refreeze,
            RefreezeSessionPolicy.decide(r, 10_000L, foreground = false, ongoingNotification = false),
        )
    }

    @Test fun zeroIdleOptsOutOfIdleProtection() {
        val r = record(deadline = 10_000L, idle = 0)
        assertEquals(
            RefreezeSessionPolicy.Decision.Refreeze,
            RefreezeSessionPolicy.decide(r, 10_000L, foreground = true, ongoingNotification = true),
        )
    }

    @Test fun neverDeadlineNeverRefreezes() {
        val r = record(deadline = 0L, grace = REFREEZE_NEVER)
        assertEquals(
            RefreezeSessionPolicy.Decision.Never,
            RefreezeSessionPolicy.decide(r, Long.MAX_VALUE / 2, false, false),
        )
        assertNull(RefreezeSessionPolicy.remainingMinutes(r, 0L))
        assertTrue(RefreezeSessionPolicy.batteryWarning(REFREEZE_NEVER))
        assertTrue(RefreezeSessionPolicy.batteryWarning(240))
        assertFalse(RefreezeSessionPolicy.batteryWarning(60))
    }

    @Test fun extendFromDeadlineOrNowWhicheverLater() {
        val r = record(deadline = 10_000L)
        assertEquals(10_000L + 15 * 60_000L, RefreezeSessionPolicy.extended(r, 5_000L, 15).deadlineEpochMs)
        assertEquals(20_000L + 60 * 60_000L, RefreezeSessionPolicy.extended(r, 20_000L, 60).deadlineEpochMs)
    }

    @Test fun priorStateRestoredWithFallback() {
        assertEquals(
            AppFreezeState.Disabled,
            RefreezeSessionPolicy.priorState(record(0L).copy(priorState = "Disabled")),
        )
        assertEquals(
            AppFreezeState.Suspended,
            RefreezeSessionPolicy.priorState(record(0L).copy(priorState = "Normal")),
        )
        assertEquals(
            AppFreezeState.Suspended,
            RefreezeSessionPolicy.priorState(record(0L).copy(priorState = "bogus")),
        )
    }

    @Test fun recentsDelayPerAppWins() {
        assertEquals(123L, RefreezeSessionPolicy.recentsDelayMs(emptyMap(), "a", 123L))
        assertEquals(30 * 60_000L, RefreezeSessionPolicy.recentsDelayMs(mapOf("a" to 30), "a", 123L))
        assertNull(RefreezeSessionPolicy.recentsDelayMs(mapOf("a" to REFREEZE_NEVER), "a", 123L))
    }
}
