package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.weather.DailyForecast
import de.mm20.launcher2.weather.Forecast
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherDailyWindowTest {
    @Test fun nightPeriodsStaySeparateAroundDaylight() {
        val dawn = Forecast(1L, 275.0, icon = 0, condition = "", night = true,
            location = "", provider = "", updateTime = 0L)
        val day = dawn.copy(timestamp = 2L, night = false)
        val evening = dawn.copy(timestamp = 3L)
        val late = dawn.copy(timestamp = 4L)
        assertEquals(listOf(listOf(dawn), listOf(day), listOf(evening, late)),
            forecastPeriods(listOf(evening, day, late, dawn)))
        assertTrue(forecastPeriods(emptyList()).isEmpty())
    }

    private fun day(instant: String) = DailyForecast(Instant.parse(instant).toEpochMilli(), 270.0, 290.0, emptyList(), 0)

    @Test fun currentDayIncludesEarlierReadingsAndDropsOlderDays() {
        val older = day("2026-12-16T08:00:00Z")
        val today = day("2026-12-17T01:00:00Z")
        val later = day("2026-12-18T01:00:00Z")
        val now = Instant.parse("2026-12-17T20:00:00Z").toEpochMilli()
        assertEquals(listOf(today, later), dailyForecastWindow(listOf(later, older, today), now, ZoneId.of("UTC")))
    }

    @Test fun dateComparisonUsesTheDeviceTimeZoneAndRequiresACurrentForecast() {
        val lateUtc = day("2026-12-16T23:00:00Z")
        val now = Instant.parse("2026-12-17T20:00:00Z").toEpochMilli()
        assertEquals(listOf(lateUtc), dailyForecastWindow(listOf(lateUtc), now, ZoneId.of("Europe/Athens")))
        assertTrue(dailyForecastWindow(listOf(lateUtc), null, ZoneId.of("UTC")).isEmpty())
    }
}
