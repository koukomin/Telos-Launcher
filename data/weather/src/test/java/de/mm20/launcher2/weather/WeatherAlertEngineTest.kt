package de.mm20.launcher2.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherAlertEngineTest {

    private fun sampleForecast(
        tempC: Double = 20.0,
        icon: Int = Forecast.CLEAR,
        condition: String = "Clear",
        precipProb: Int? = 0,
        precipMm: Double? = 0.0,
        windMs: Double? = 3.0,
    ) = Forecast(
        timestamp = 1_700_000_000_000L,
        condition = condition,
        temperature = tempC + 273.15,
        location = "Athens",
        provider = "Open-Meteo",
        icon = icon,
        precipProbability = precipProb,
        precipitation = precipMm,
        windSpeed = windMs,
        updateTime = 1_700_000_000_000L,
    )

    @Test
    fun evaluateAlerts_detectsHeatwaveAndHighWind() {
        val alerts = WeatherAlertEngine.evaluateAlerts(
            listOf(sampleForecast(tempC = 39.0, windMs = 18.0))
        )
        assertTrue(alerts.any { it.type == SevereWeatherAlertType.HEATWAVE })
        assertTrue(alerts.any { it.type == SevereWeatherAlertType.HIGH_WIND })
    }

    @Test
    fun evaluateAlerts_detectsThunderstormAndHail() {
        val alerts = WeatherAlertEngine.evaluateAlerts(
            listOf(sampleForecast(icon = Forecast.HEAVY_THUNDERSTORM, condition = "Thunderstorm with hail"))
        )
        assertEquals(SevereWeatherAlertSeverity.SEVERE, alerts.first().severity)
        assertTrue(alerts.any { it.type == SevereWeatherAlertType.HAIL })
        assertTrue(alerts.any { it.type == SevereWeatherAlertType.THUNDERSTORM })
    }

    @Test
    fun evaluateAlerts_detectsRainAndSnow() {
        val rainAlerts = WeatherAlertEngine.evaluateAlerts(
            listOf(sampleForecast(precipProb = 78, icon = Forecast.RAIN))
        )
        assertTrue(rainAlerts.any { it.type == SevereWeatherAlertType.RAIN || it.type == SevereWeatherAlertType.HEAVY_RAIN })

        val snowAlerts = WeatherAlertEngine.evaluateAlerts(
            listOf(sampleForecast(tempC = -2.0, icon = Forecast.SNOW))
        )
        assertTrue(snowAlerts.any { it.type == SevereWeatherAlertType.SNOW })
        assertTrue(snowAlerts.any { it.type == SevereWeatherAlertType.FREEZE })
    }

    @Test
    fun evaluateAlerts_returnsEmptyForCalmWeather() {
        val alerts = WeatherAlertEngine.evaluateAlerts(listOf(sampleForecast()))
        assertTrue(alerts.isEmpty())
    }
}
