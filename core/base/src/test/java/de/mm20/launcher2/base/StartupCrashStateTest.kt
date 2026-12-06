package de.mm20.launcher2.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupCrashStateTest {
    @Test
    fun twoEarlyCrashesWithinThirtySecondsEnableSafeMode() {
        val first = StartupCrashState().crash(1_000L, 10_000L)
        assertFalse(first.safeMode)
        assertTrue(first.crash(14_999L, 40_000L).safeMode)
        assertFalse(first.crash(1_000L, 40_001L).safeMode)
        assertEquals(first, first.crash(15_000L, 11_000L))
    }

    @Test
    fun cleanBootResetsTheStreakButKeepsSafeModeActive() {
        val first = StartupCrashState().crash(1_000L, 10_000L)
        assertFalse(first.healthyBoot().crash(1_000L, 11_000L).safeMode)
        assertTrue(first.crash(1_000L, 11_000L).healthyBoot().safeMode)
    }

    @Test
    fun manualExitClearsSafeModeAndCrashHistory() {
        val safe = StartupCrashState().crash(1_000L, 10_000L).crash(1_000L, 11_000L)
        assertEquals(StartupCrashState(), safe.exitSafeMode())
        assertFalse(safe.exitSafeMode().crash(1_000L, 12_000L).safeMode)
    }
}
