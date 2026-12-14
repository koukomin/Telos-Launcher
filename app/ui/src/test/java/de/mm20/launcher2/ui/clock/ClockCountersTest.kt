package de.mm20.launcher2.ui.clock

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockCountersTest {
    @Test
    fun countdownAccountsForTimeAwayAndPausesAtTheTap() {
        val running = ClockCountdown(60_000).toggle(1_000, duration = 60_000)
        val paused = running.toggle(11_050, duration = 60_000)
        assertEquals(49_950L, paused.remainingAt(72_000))
        val resumed = paused.toggle(72_000, duration = 60_000)
        assertEquals(49L, resumed.remainingAt(121_901))
        assertEquals(0L, resumed.remainingAt(121_950))
        assertEquals(60_000L, resumed.toggle(122_000, duration = 60_000).remainingAt(122_000))
    }

    @Test
    fun unsupportedMinutesDoNotStartAndLargeValuesDoNotOverflow() {
        listOf("", "0", "-3", "abc", "2147483648").forEach { input ->
            assertEquals(ClockCountdown(0), ClockCountdown(0).toggle(123, countdownDuration(input)))
        }
        assertEquals(Int.MAX_VALUE * 60_000L, countdownDuration(Int.MAX_VALUE.toString()))
    }

    @Test
    fun stopwatchAccumulatesOnlyRunningTimeAcrossPauses() {
        val start = ClockStopwatch().toggle(1_000)
        val pause = start.toggle(17_003)
        assertEquals(16_003L, pause.elapsedAt(90_000))
        assertEquals(21_008L, pause.toggle(90_000).elapsedAt(95_005))
    }
}
