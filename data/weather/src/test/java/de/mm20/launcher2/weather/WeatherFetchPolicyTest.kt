package de.mm20.launcher2.weather

import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.preferences.ProviderSettings
import de.mm20.launcher2.preferences.weather.WeatherLocation
import de.mm20.launcher2.preferences.weather.WeatherSettingsData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherFetchPolicyTest {
    @Test fun manualRefreshBypassesFreshnessWithoutResettingTimestamp() {
        assertFalse(shouldFetchWeather(false, lastUpdate = 1_000, now = 2_000, interval = 5_000))
        assertTrue(shouldFetchWeather(true, lastUpdate = 1_000, now = 2_000, interval = 5_000))
        assertTrue(shouldFetchWeather(false, lastUpdate = 0, now = 2_000, interval = 5_000))
        assertTrue(shouldFetchWeather(false, lastUpdate = 2_500, now = 2_000, interval = 5_000))
    }

    @Test fun bookkeepingDoesNotChangeForecastTarget() {
        val auto = WeatherSettingsData()
        assertEquals(auto.forecastTarget, auto.copy(lastLocation = LatLon(37.9, 23.7), lastUpdate = 1000).forecastTarget)
        assertNotEquals(auto.forecastTarget, auto.copy(provider = "openmeteo").forecastTarget)
        val athens = auto.copy(autoLocation = false, locationName = "Athens", location = LatLon(37.9, 23.7))
        val thessaloniki = athens.copy(locationName = "Thessaloniki", location = LatLon(40.6, 22.9))
        assertNotEquals(athens.forecastTarget, thessaloniki.forecastTarget)
    }

    @Test fun managedProviderDoesNotRequestDeviceLocation() {
        val target = WeatherSettingsData(
            provider = "plugin",
            autoLocation = true,
            providerSettings = mapOf("plugin" to ProviderSettings(managedLocation = true)),
        ).forecastTarget
        assertFalse(target.useDeviceLocation)
        assertEquals(WeatherLocation.Managed, target.location)
    }
}
