package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.weather.Forecast
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherTrendChartsTest {
    @Test fun chartKeepsRealZeroAndMissingReadingsAndStopsAt24Hours() {
        fun sample(hour: Int, uv: Double?) = Forecast(
            timestamp = hour * 3_600_000L,
            temperature = 280.0,
            uvIndex = uv,
            icon = Forecast.CLEAR,
            condition = "Clear",
            location = "Sample city",
            provider = "fixture",
            updateTime = 0L,
        )
        val window = WeatherTrendWindow(listOf(sample(24, 9.0), sample(2, null), sample(0, 0.0), sample(4, 3.0)))
        val points = window.points { it.uvIndex }
        assertEquals(listOf(0L, 7_200_000L, 14_400_000L), points.map { it.timestamp })
        assertEquals(listOf(0.0, null, 3.0), points.map { it.value })
    }
}
