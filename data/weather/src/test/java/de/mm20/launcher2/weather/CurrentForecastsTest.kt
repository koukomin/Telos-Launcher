package de.mm20.launcher2.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentForecastsTest {
    private fun forecast(timestamp: Long) = Forecast(timestamp = timestamp, temperature = 273.15, icon = Forecast.CLEAR,
        condition = "clear", location = "fixture", provider = "fixture", updateTime = 0)

    @Test fun startsAtCurrentHourBeforeApplyingTheLimit() {
        val data = listOf(forecast(3_000), forecast(1_000), forecast(2_000), forecast(4_000))
        assertEquals(listOf(2_000L, 3_000L), currentForecastWindow(data, 2_500, 2).map { it.timestamp })
        assertEquals(listOf(3_000L), currentForecastWindow(data, 3_000, 1).map { it.timestamp })
    }

    @Test fun handlesOnlyFutureOnlyPastAndEmptyForecasts() {
        val data = listOf(forecast(1_000), forecast(2_000))
        assertEquals(listOf(1_000L, 2_000L), currentForecastWindow(data, 500).map { it.timestamp })
        assertEquals(listOf(2_000L), currentForecastWindow(data, 3_000).map { it.timestamp })
        assertTrue(currentForecastWindow(emptyList(), 1_000).isEmpty())
        assertTrue(currentForecastWindow(data, 1_000, 0).isEmpty())
    }
}
