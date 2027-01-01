package de.mm20.launcher2.ui.media.photos

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class PhotoDayOffsetTest {
    private fun millis(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    @Test fun sameDayIsZeroRegardlessOfHour() {
        assertEquals(0L, photoDayOffset(millis(2026, 12, 31, 23), millis(2026, 12, 31, 1)))
    }

    @Test fun yesterdayAcrossYearBoundary() {
        // DAY_OF_YEAR arithmetic reported this as a huge negative difference.
        assertEquals(1L, photoDayOffset(millis(2027, 1, 1, 1), millis(2026, 12, 31, 23)))
    }

    @Test fun yesterdayAcrossMonthAndLeapDay() {
        assertEquals(1L, photoDayOffset(millis(2026, 3, 1), millis(2026, 2, 28)))
        assertEquals(1L, photoDayOffset(millis(2024, 3, 1), millis(2024, 2, 29)))
        assertEquals(2L, photoDayOffset(millis(2024, 3, 1), millis(2024, 2, 28)))
    }

    @Test fun futureDatesAreNegative() {
        assertEquals(-1L, photoDayOffset(millis(2026, 12, 31), millis(2027, 1, 1)))
    }
}
