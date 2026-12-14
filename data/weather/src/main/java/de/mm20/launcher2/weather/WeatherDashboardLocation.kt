package de.mm20.launcher2.weather

import de.mm20.launcher2.preferences.LatLon
import de.mm20.launcher2.preferences.weather.WeatherLocation
import de.mm20.launcher2.preferences.weather.WeatherSettingsData
import de.mm20.launcher2.weather.breezy.BreezyWeatherProvider
import de.mm20.launcher2.weather.openmeteo.OpenMeteoProvider

data class DashboardLocation(val coordinates: LatLon, val forecast: Forecast, val openMeteo: Boolean)

/** The previous forecast stays on screen while a new location or provider is loading. */
fun weatherDashboardLocation(settings: WeatherSettingsData, forecast: Forecast?): DashboardLocation? {
    if (forecast == null || settings.lastUpdate <= 0L || settings.provider == BreezyWeatherProvider.Id) return null
    // The worker records its completion after writing the forecast. Never use settings
    // coordinates for a queued request or before its weather data has been confirmed.
    if (settings.lastUpdate - forecast.updateTime !in 0L..120_000L) return null
    val target = settings.forecastTarget
    val coordinates = if (target.useDeviceLocation) {
        settings.lastLocation
    } else {
        val location = target.location as? WeatherLocation.LatLon
        location?.takeIf { it.name == forecast.location }?.let { LatLon(it.lat, it.lon) }
    } ?: return null
    if (coordinates.lat !in -90.0..90.0 || coordinates.lon !in -180.0..180.0) return null
    return DashboardLocation(
        coordinates, forecast,
        settings.provider == OpenMeteoProvider.Id && forecast.providerUrl == "https://open-meteo.com/",
    )
}
