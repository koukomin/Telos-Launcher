package de.mm20.launcher2.ui.weather

import de.mm20.launcher2.weather.Forecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        val points = weatherTrendPoints(listOf(sample(24, 9.0), sample(2, null), sample(0, 0.0), sample(4, 3.0))) { it.uvIndex }
        assertEquals(listOf(0L, 7_200_000L, 14_400_000L), points.map { it.timestamp })
        assertEquals(listOf(0.0, null, 3.0), points.map { it.value })
    }

    @Test fun pressureUsesTheLocalRangeWhileProbabilityAndUvKeepComparableAxes() {
        assertEquals(990.0..1012.0, WeatherTrendMetric.Pressure.range(listOf(990.4, 1011.9)))
        assertEquals(-5.0..-4.0, WeatherTrendMetric.Temperature.range(listOf(-5.0, -5.0)))
        assertEquals(0.0..100.0, WeatherTrendMetric.Chance.range(listOf(2.0, 4.0)))
        assertEquals(0.0..12.0, WeatherTrendMetric.Ultraviolet.range(listOf(0.0, 2.0)))
    }

    @Test fun rainAmountDoesNotSubstituteProbabilityForMissingRain() {
        val report = Forecast(
            timestamp = 0L,
            temperature = 280.0,
            precipitation = null,
            precipProbability = 75,
            icon = Forecast.RAIN,
            condition = "Rain",
            location = "Sample city",
            provider = "fixture",
            updateTime = 0L,
        )
        assertNull(WeatherTrendMetric.RainAmount.value(report, imperial = true))
        assertEquals(75.0, requireNotNull(WeatherTrendMetric.Chance.value(report, imperial = true)), 0.0)
        val measured = report.copy(precipitation = 25.4)
        assertEquals(1.0, requireNotNull(WeatherTrendMetric.RainAmount.value(measured, imperial = true)), 0.001)
        assertEquals(25.4, requireNotNull(WeatherTrendMetric.RainAmount.value(measured, imperial = false)), 0.001)
    }
}
