package de.mm20.launcher2.weather

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DailyWeatherNotificationTest {
    private val zone = ZoneId.of("America/New_York")

    @Test
    fun nextRunUsesLocalTimeBeforeAndAfterTheScheduledMinute() {
        val now = ZonedDateTime.of(2026, 12, 14, 7, 0, 0, 0, zone)
        assertEquals(now.withHour(8), nextDailyForecast(now, 480))
        assertEquals(now.plusDays(1).withHour(8), nextDailyForecast(now.withHour(8), 480))
    }

    @Test
    fun dailyTimeDoesNotDriftWhenTheClocksChange() {
        val beforeChange = ZonedDateTime.of(2026, 3, 7, 8, 1, 0, 0, zone)
        val first = nextDailyForecast(beforeChange, 8 * 60)
        assertEquals(8, first.hour)
        assertEquals(8, first.dayOfMonth)
        assertEquals(-4 * 3600, first.offset.totalSeconds)
    }
}
