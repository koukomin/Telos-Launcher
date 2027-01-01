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
}
