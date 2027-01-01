package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Test

class FitCfitHelpersTest {

    @Test
    fun reminderMinuteIsClampedToTheDay() {
        assertEquals(0, fitReminderMinuteOfDay(-30))
        assertEquals(8 * 60, fitReminderMinuteOfDay(8 * 60))
        assertEquals(23 * 60 + 59, fitReminderMinuteOfDay(24 * 60))
        assertEquals(23 * 60 + 59, fitReminderMinuteOfDay(Int.MAX_VALUE))
    }

    @Test
    fun fastingHoursNeverGoNegative() {
        val start = 1_700_000_000_000L
        assertEquals(0, fitFastingElapsedHours(start, start - 3_600_000L))
        assertEquals(0, fitFastingElapsedHours(start, start))
        assertEquals(2, fitFastingElapsedHours(start, start + 2 * 3_600_000L + 59_000L))
    }
}
