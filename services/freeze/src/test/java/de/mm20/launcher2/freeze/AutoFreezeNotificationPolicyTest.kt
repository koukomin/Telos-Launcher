package de.mm20.launcher2.freeze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoFreezeNotificationPolicyTest {
    @Test fun snoozeIsActiveOnlyUntilItsDeadline() {
        assertTrue(autoFreezeSnoozeActive(nowMillis = 1_000L, snoozeUntilMillis = 2_000L))
        assertFalse(autoFreezeSnoozeActive(nowMillis = 2_000L, snoozeUntilMillis = 2_000L))
        assertFalse(autoFreezeSnoozeActive(nowMillis = 3_000L, snoozeUntilMillis = 2_000L))
        assertFalse(autoFreezeSnoozeActive(nowMillis = 1_000L, snoozeUntilMillis = 0L))
    }

    @Test fun resultCountsVerifiedFrozenAndFailed() {
        val result = freezeAttemptResult(attempted = 8, frozen = 6)
        assertEquals(8, result.attempted)
        assertEquals(6, result.frozen)
        assertEquals(2, result.failed)
    }

    @Test fun resultNeverReportsMoreFrozenThanAttempted() {
        // Island/no-backend paths report zero verified; a buggy caller must not inflate success.
        assertEquals(0, freezeAttemptResult(attempted = 8, frozen = 0).frozen)
        assertEquals(8, freezeAttemptResult(attempted = 8, frozen = 0).failed)
        assertEquals(3, freezeAttemptResult(attempted = 3, frozen = 99).frozen)
        assertEquals(0, freezeAttemptResult(attempted = -1, frozen = -1).attempted)
    }

    @Test fun elapsedSnoozeSurvivesProcessRecreationButNotAnotherBoot() {
        val deadline = 3_601_000L
        assertEquals(deadline, autoFreezeSnoozeDeadline(1_000L, deadline, 14, 14))
        assertEquals(deadline, autoFreezeSnoozeDeadline(123_000L, deadline, 14, 14))
        assertEquals(0L, autoFreezeSnoozeDeadline(deadline, deadline, 14, 14))
        assertEquals(0L, autoFreezeSnoozeDeadline(1_000L, deadline, 14, 15))
        // An impossible/corrupt deadline cannot keep auto-freeze snoozed indefinitely.
        assertEquals(0L, autoFreezeSnoozeDeadline(1_000L, Long.MAX_VALUE, 14, 14))
    }

    @Test fun islandPendingIsDistinctFromVerifiedFreeze() {
        val pending = BackgroundFreezeResult(islandRequested = 3)
        assertTrue(pending.frozen.isEmpty())
        assertEquals(3, pending.islandRequested)
        val unavailable = BackgroundFreezeResult()
        assertTrue(unavailable.frozen.isEmpty())
        assertEquals(0, unavailable.islandRequested)
    }

    @Test fun snoozeDuringPreflightRetainsScreenOffDeadlines() {
        val pending = mapOf("com.example.first" to 1_000L, "com.example.later" to 5_000L)
        val due = setOf("com.example.first")
        assertEquals(pending, screenOffPendingAfterAttempt(pending, due, 3_601_000L, 2_000L))
        assertEquals(mapOf("com.example.later" to 5_000L),
            screenOffPendingAfterAttempt(pending, due, 2_000L, 2_000L))
    }

    @Test fun staleNotificationCannotFreezeWhenAutoPolicyDisabled() {
        assertFalse(freezeRequestMayProceed(true, false, false, false, true, false))
        // The explicitly tapped manual widget/QS action is independent of auto enablement;
        // it cleared the old snooze first. A later snooze revokes the in-flight preflight.
        assertTrue(freezeRequestMayProceed(false, false, false, false, true, false))
        assertFalse(freezeRequestMayProceed(false, false, true, false, true, false))
    }

    @Test fun automaticSweepCannotBypassSnoozeScreenWakeOrPlayMaintenance() {
        assertFalse(freezeRequestMayProceed(true, true, true, true, false, false))
        assertFalse(freezeRequestMayProceed(true, true, false, true, true, false))
        assertFalse(freezeRequestMayProceed(false, true, false, false, false, true))
        assertTrue(freezeRequestMayProceed(true, true, false, true, false, false))
    }

    @Test fun automaticCompanionRestoreSkipsNewCriticalRoleAndKeepsEligibleSibling() {
        val siblings = listOf("com.example.keyboard", "com.example.vpn", "com.example.mail", "com.example.mail",
            "com.example.install", "com.example.foreground")
        val critical = setOf("com.example.keyboard", "com.example.vpn")
        val held = setOf("com.example.install", "com.example.foreground")
        assertEquals(listOf("com.example.mail"), automaticFreezeTargets(siblings, true, critical, held))
        assertTrue(automaticFreezeTargets(siblings, false, critical, held).isEmpty())
    }
}
