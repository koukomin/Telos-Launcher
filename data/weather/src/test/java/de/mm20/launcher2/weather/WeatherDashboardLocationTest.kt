package de.mm20.launcher2.weather

import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.preferences.weather.WeatherSettingsData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherDashboardLocationTest {
    private val athens = LatLon(37.98, 23.72)
    private val forecast = Forecast(
        timestamp = 1_800_000_000_000L, temperature = 288.15, icon = Forecast.CLEAR,
        condition = "Clear", provider = "Open-Meteo", providerUrl = "https://open-meteo.com/",
        location = "Athens", updateTime = 1_800_000_000_000L,
    )
    private val weatherSettings = WeatherSettingsData(
        provider = "openmeteo", autoLocation = false, locationName = "Athens",
        location = athens, lastUpdate = forecast.updateTime + 1000,
    )

    @Test
    fun supplementalReadingsUseCoordinatesOfTheDisplayedForecast() {
        val target = checkNotNull(weatherDashboardLocation(weatherSettings, forecast))
        assertEquals(athens, target.coordinates)
        assertEquals(forecast, target.forecast)
        assertTrue(target.openMeteo)
    }

    @Test
    fun pendingDestinationAndNewForecastBeforeWorkerCompletionHaveNoCoordinates() {
        val pending = weatherSettings.copy(locationName = "Paris", location = LatLon(48.86, 2.35), lastUpdate = 0)
        assertNull(weatherDashboardLocation(pending, forecast))
        assertNull(weatherDashboardLocation(weatherSettings, forecast.copy(updateTime = weatherSettings.lastUpdate + 1)))
        assertNull(weatherDashboardLocation(weatherSettings, forecast.copy(location = "Paris")))
    }

    @Test
    fun automaticLocationUsesLastCompletedFixAndOtherProvidersDoNotRequestExtras() {
        val automatic = weatherSettings.copy(autoLocation = true, lastLocation = athens)
        assertEquals(athens, weatherDashboardLocation(automatic, forecast)?.coordinates)
        assertNull(weatherDashboardLocation(automatic.copy(lastLocation = null), forecast))
        val other = checkNotNull(weatherDashboardLocation(weatherSettings.copy(provider = "metno"), forecast))
        assertFalse(other.openMeteo)
    }
}
