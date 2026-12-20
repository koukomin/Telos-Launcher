package de.mm20.launcher2.weather

import de.mm20.launcher2.base.R as BaseR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherNotificationLayoutTest {
    @Test fun rangeUsesTheWholeLocalDayButNotTomorrowOrOtherLocations() {
        val time = java.time.Instant.parse("2026-12-17T21:00:00Z").toEpochMilli()
        val now = Forecast(time, 280.0, icon = Forecast.CLEAR, condition = "", location = "Athens",
            provider = "", updateTime = 5L)
        val early = now.copy(timestamp = time - 18 * 3600000L, temperature = 275.0)
        val tomorrow = now.copy(timestamp = time + 3600000L, temperature = 270.0)
        val readings = listOf(early, now, tomorrow, now.copy(location = "Paris"), now.copy(updateTime = 1L))
        assertEquals(listOf(early, now), notificationDay(readings, now, java.time.ZoneId.of("Europe/Athens")))
    }

    @Test fun providerBoundsAreRetainedWhenOnlySomeHoursAreAvailable() {
        val time = java.time.Instant.parse("2026-12-17T12:00:00Z").toEpochMilli()
        val forecast = Forecast(time, 280.0, minTemp = 274.0, maxTemp = 289.0, icon = Forecast.CLEAR,
            condition = "", location = "Athens", provider = "", updateTime = 5L)
        val otherCity = forecast.copy(location = "Paris", minTemp = 265.0, maxTemp = 295.0)
        assertEquals(274.0 to 289.0, notificationTemperatureRange(listOf(forecast, otherCity), forecast, java.time.ZoneOffset.UTC))
    }

    @Test fun columnsShrinkForLargeTextAndStayBounded() {
        assertEquals(5, notificationHourCount(360, 1f))
        assertEquals(6, notificationHourCount(400, 1f))
        assertEquals(2, notificationHourCount(360, 2f))
        assertEquals(6, notificationHourCount(1200, 1f))
        assertTrue(notificationHourCount(0, Float.NaN) in 2..6)
    }

    @Test fun clearNightUsesTheMoonAndRainUsesTheRainIcon() {
        assertEquals(BaseR.drawable.dark_mode_24px, notificationWeatherIcon(Forecast.CLEAR, true))
        assertEquals(BaseR.drawable.sunny_20px, notificationWeatherIcon(Forecast.CLEAR, false))
        assertEquals(BaseR.drawable.rainy_20px, notificationWeatherIcon(Forecast.RAIN, false))
    }
}
