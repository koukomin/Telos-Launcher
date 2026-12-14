package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Test

class FitDaySelectionTest {
    @Test
    fun viewingTodayFollowsTheCalendar() {
        assertEquals("2026-12-15", fitDayAfterDateChange("2026-12-14", "2026-12-14", "2026-12-15"))
    }

    @Test
    fun chosenPastDaySurvivesADateChange() {
        assertEquals("2026-12-10", fitDayAfterDateChange("2026-12-10", "2026-12-14", "2026-12-15"))
    }

    @Test
    fun viewingTodayAlsoFollowsTimeZoneChangesBackwards() {
        assertEquals("2026-12-13", fitDayAfterDateChange("2026-12-14", "2026-12-14", "2026-12-13"))
    }
}
