package de.mm20.launcher2.weather

import android.content.Context
import de.mm20.launcher2.preferences.weather.WeatherLocation
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt

internal class NationalWeatherProvider(context: Context) : GeocoderWeatherProvider(context) {
    override suspend fun getWeatherData(location: WeatherLocation): List<Forecast>? {
        val point = location as? WeatherLocation.LatLon ?: return null
        return fetch(point.lat, point.lon, point.name)
    }

    override suspend fun getWeatherData(lat: Double, lon: Double): List<Forecast>? =
        fetch(lat, lon, null)

    private suspend fun fetch(lat: Double, lon: Double, name: String?): List<Forecast>? {
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        fun round(value: Double) = (value * 10_000).roundToInt() / 10_000.0
        return try {
            val grid = nwsClient.get("https://api.weather.gov/points/${round(lat)},${round(lon)}") {
                header("User-Agent", "Telos-Launcher (https://github.com/koukomin/Telos-Launcher)")
                header("Accept", "application/geo+json")
            }.body<NwsPoint>().properties
            if (grid.gridId.length != 3 || !grid.gridId.all { it in 'A'..'Z' }) return null
            val locationName = name ?: grid.relativeLocation?.properties?.let { "${it.city}, ${it.state}" }
                ?: "${round(lat)}, ${round(lon)}"
            val forecast = nwsClient
                .get("https://api.weather.gov/gridpoints/${grid.gridId}/${grid.gridX},${grid.gridY}/forecast/hourly") {
                    parameter("units", "si")
                    header("User-Agent", "Telos-Launcher (https://github.com/koukomin/Telos-Launcher)")
                    header("Accept", "application/geo+json")
                }.body<NwsHourly>()
            val updatedAt = System.currentTimeMillis()
            forecast.properties.periods.mapNotNull { it.toForecast(locationName, updatedAt) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val Id = "national_weather_service"
        const val Label = "National Weather Service (US)"
    }
}

@Serializable
private data class NwsPoint(val properties: NwsGrid)

@Serializable
private data class NwsGrid(
    val gridId: String,
    val gridX: Int,
    val gridY: Int,
    val relativeLocation: NwsPlace? = null,
)

@Serializable
private data class NwsPlace(val properties: NwsCity)

@Serializable
private data class NwsCity(val city: String, val state: String)

@Serializable
internal data class NwsHourly(val properties: NwsPeriods)

@Serializable
internal data class NwsPeriods(val periods: List<NwsHour>)

@Serializable
internal data class NwsAmount(val value: Double? = null)

@Serializable
internal data class NwsHour(
    val startTime: String,
    val isDaytime: Boolean,
    val temperature: Double,
    val temperatureUnit: String,
    val probabilityOfPrecipitation: NwsAmount? = null,
    val relativeHumidity: NwsAmount? = null,
    val windSpeed: String? = null,
    val windDirection: String? = null,
    val shortForecast: String,
) {
    fun toForecast(location: String, updatedAt: Long): Forecast? {
        val timestamp = try {
            OffsetDateTime.parse(startTime).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            return null
        }
        val celsius = when (temperatureUnit) {
            "C" -> temperature
            "F" -> (temperature - 32) / 1.8
            else -> return null
        }
        val speed = windSpeed?.let { NWS_SPEED.matchEntire(it.trim()) }?.let { match ->
            val (low, high, unit) = match.destructured
            val mean = (low.toDouble() + (high.toDoubleOrNull() ?: low.toDouble())) / 2
            if (unit == "mph") mean * 0.44704 else mean / 3.6
        }
        return Forecast(
            timestamp = timestamp,
            temperature = celsius + 273.15,
            condition = shortForecast,
            icon = nwsIcon(shortForecast),
            humidity = relativeHumidity?.value?.takeIf { it in 0.0..100.0 },
            windSpeed = speed,
            windDirection = windDirection?.let { direction -> NWS_COMPASS.indexOf(direction).takeIf { it >= 0 } }?.times(22.5),
            night = !isDaytime,
            location = location,
            provider = NationalWeatherProvider.Label,
            providerUrl = "https://www.weather.gov/",
            precipProbability = probabilityOfPrecipitation?.value?.takeIf { it in 0.0..100.0 }?.roundToInt(),
            updateTime = updatedAt,
        )
    }
}

private val NWS_SPEED = Regex("""(\d+)(?: to (\d+))? (mph|km/h)""")
private val NWS_COMPASS = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

private fun nwsIcon(condition: String): Int = condition.lowercase().let {
    when {
        "thunder" in it -> Forecast.THUNDERSTORM
        "sleet" in it || "freezing rain" in it -> Forecast.SLEET
        "snow" in it -> Forecast.SNOW
        "heavy rain" in it -> Forecast.HEAVY_RAIN
        "light rain" in it || "drizzle" in it -> Forecast.LIGHT_RAIN
        "rain" in it || "shower" in it -> Forecast.RAIN
        "fog" in it -> Forecast.FOG
        "cloudy" in it && ("partly" in it || "mostly sunny" in it) -> Forecast.PARTLY_CLOUDY
        "cloud" in it || "overcast" in it -> Forecast.OVERCAST
        "sunny" in it || "clear" in it -> Forecast.CLEAR
        "wind" in it -> Forecast.WIND
        else -> Forecast.UNKNOWN
    }
}
