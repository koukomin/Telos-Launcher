package de.mm20.launcher2.weather.openmeteo

import de.mm20.launcher2.serialization.Json
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.shredzone.commons.suncalc.MoonIllumination
import org.shredzone.commons.suncalc.MoonPhase
import org.shredzone.commons.suncalc.MoonTimes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class WeatherDashboardData(
    val conditions: DashboardConditions?,
    val air: DashboardAirQuality?,
    val sky: DashboardSky?,
    val nextHour: List<DashboardPrecipitation>,
)

data class DashboardPrecipitation(val endingAt: Instant, val millimeters: Double)

@Serializable
data class DashboardConditions(
    @SerialName("apparent_temperature") val feelsLikeCelsius: Double? = null,
    @SerialName("dew_point_2m") val dewPointCelsius: Double? = null,
    val visibility: Double? = null,
    @SerialName("wind_gusts_10m") val gusts: Double? = null,
)

data class DashboardAirQuality(
    val usIndex: Int?,
    val pollen: List<Double?>,
    val pollutants: Pollutants = Pollutants(),
    val daily: List<DailyAir> = emptyList(),
)

data class Pollutants(val fine: Double? = null, val coarse: Double? = null, val ozone: Double? = null)

data class DailyAir(
    val date: LocalDate,
    val index: ClosedFloatingPointRange<Double>?,
    val fine: ClosedFloatingPointRange<Double>?,
    val coarse: ClosedFloatingPointRange<Double>?,
    val ozone: ClosedFloatingPointRange<Double>?,
)

data class DashboardSky(
    val now: ZonedDateTime,
    val sunrise: ZonedDateTime?,
    val sunset: ZonedDateTime?,
    val moonrise: ZonedDateTime?,
    val moonset: ZonedDateTime?,
    val moonIllumination: Double,
    val waxing: Boolean,
    val fullMoon: ZonedDateTime,
    val newMoon: ZonedDateTime,
)

private val dashboardClient by lazy {
    HttpClient {
        expectSuccess = true
        install(HttpTimeout) { requestTimeoutMillis = 12_000 }
        install(ContentNegotiation) { json(Json.Lenient) }
    }
}

/** Only the Weather screen requests these extras, and only when Open-Meteo is selected. */
suspend fun loadWeatherDashboard(latitude: Double, longitude: Double): WeatherDashboardData = coroutineScope {
    val conditions = async {
        weatherRequest {
            dashboardClient.get("https://api.open-meteo.com/v1/forecast") {
                parameter("latitude", latitude)
                parameter("longitude", longitude)
                parameter("current", "apparent_temperature,dew_point_2m,visibility,wind_gusts_10m")
                parameter("daily", "sunrise,sunset")
                parameter("minutely_15", "precipitation")
                parameter("forecast_minutely_15", 6)
                parameter("forecast_days", 1)
                parameter("timezone", "auto")
                parameter("timeformat", "unixtime")
                parameter("wind_speed_unit", "ms")
            }.body<DashboardResponse>()
        }
    }
    val air = async {
        weatherRequest {
            dashboardClient.get("https://air-quality-api.open-meteo.com/v1/air-quality") {
                parameter("latitude", latitude)
                parameter("longitude", longitude)
                parameter("current", "$AIR_FIELDS,$POLLEN_FIELDS")
                parameter("hourly", AIR_FIELDS)
                parameter("forecast_days", 6)
                parameter("timezone", "auto")
                parameter("timeformat", "unixtime")
            }.body<AirResponse>().dashboard()
        }
    }
    val response = conditions.await()
    WeatherDashboardData(
        conditions = response?.current,
        air = air.await(),
        sky = response?.let { weatherRequest { it.sky(latitude, longitude) } },
        nextHour = response?.minutely?.nextHour(Instant.now()).orEmpty(),
    )
}

private suspend fun <T> weatherRequest(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private const val AIR_FIELDS = "us_aqi,pm2_5,pm10,ozone"
private const val POLLEN_FIELDS =
    "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen"

@Serializable
internal data class AirResponse(
    val current: AirReading? = null,
    val hourly: AirHours? = null,
    val timezone: String? = null,
) {
    fun dashboard(): DashboardAirQuality? {
        val zone = timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() }
        val days = if (zone == null) emptyList() else hourly?.byDay(zone).orEmpty()
        return current?.toDashboardAir()?.copy(daily = days)
            ?: days.takeIf { it.isNotEmpty() }?.let { DashboardAirQuality(null, emptyList(), daily = it) }
    }
}

@Serializable
internal data class AirHours(
    val time: List<Long>,
    @SerialName("us_aqi") val index: List<Double?> = emptyList(),
    @SerialName("pm2_5") val fine: List<Double?> = emptyList(),
    val pm10: List<Double?> = emptyList(),
    val ozone: List<Double?> = emptyList(),
) {
    // INVARIANT: group by forecast-local dates, including 23/25-hour days.
    fun byDay(zone: ZoneId) = time.indices.groupBy {
        Instant.ofEpochSecond(time[it]).atZone(zone).toLocalDate()
    }.map { (date, hours) ->
        fun range(values: List<Double?>): ClosedFloatingPointRange<Double>? {
            val samples = hours.mapNotNull { values.getOrNull(it) }.filter { it.isFinite() && it >= 0 }
            return if (samples.isEmpty()) null else samples.min()..samples.max()
        }
        DailyAir(date, range(index), range(fine), range(pm10), range(ozone))
    }
}

@Serializable
internal data class AirReading(
    @SerialName("us_aqi") val usIndex: Int? = null,
    @SerialName("pm2_5") val fine: Double? = null,
    val pm10: Double? = null,
    val ozone: Double? = null,
    @SerialName("alder_pollen") val alder: Double? = null,
    @SerialName("birch_pollen") val birch: Double? = null,
    @SerialName("grass_pollen") val grass: Double? = null,
    @SerialName("mugwort_pollen") val mugwort: Double? = null,
    @SerialName("olive_pollen") val olive: Double? = null,
    @SerialName("ragweed_pollen") val ragweed: Double? = null,
) {
    fun toDashboardAir() = DashboardAirQuality(usIndex, listOf(alder, birch, grass, mugwort, olive, ragweed), Pollutants(fine, pm10, ozone))
}

@Serializable
internal data class DashboardResponse(
    val timezone: String,
    val current: DashboardConditions? = null,
    val daily: SolarDay? = null,
    @SerialName("minutely_15") val minutely: PrecipitationIntervals? = null,
) {
    fun sky(lat: Double, lon: Double, instant: Instant = Instant.now()): DashboardSky {
        val zone = ZoneId.of(timezone)
        val now = instant.atZone(zone)
        val startOfDay = now.toLocalDate().atStartOfDay(zone)
        val moonTimes = MoonTimes.compute().on(startOfDay).at(lat, lon).execute()
        val illumination = MoonIllumination.compute().on(now).execute()
        return DashboardSky(
            now = now,
            sunrise = daily?.sunrise?.firstOrNull()?.let { Instant.ofEpochSecond(it).atZone(zone) },
            sunset = daily?.sunset?.firstOrNull()?.let { Instant.ofEpochSecond(it).atZone(zone) },
            moonrise = moonTimes.rise,
            moonset = moonTimes.set,
            moonIllumination = illumination.fraction,
            waxing = illumination.phase < 0,
            fullMoon = MoonPhase.compute().on(now).phase(MoonPhase.Phase.FULL_MOON).execute().time,
            newMoon = MoonPhase.compute().on(now).phase(MoonPhase.Phase.NEW_MOON).execute().time,
        )
    }
}

@Serializable
internal data class SolarDay(
    val sunrise: List<Long?> = emptyList(),
    val sunset: List<Long?> = emptyList(),
)

@Serializable
internal data class PrecipitationIntervals(
    val time: List<Long>,
    val precipitation: List<Double?>,
) {
    // Open-Meteo timestamps precipitation at the end of the preceding 15-minute interval.
    fun nextHour(now: Instant): List<DashboardPrecipitation> = time.mapIndexedNotNull { index, seconds ->
        val end = Instant.ofEpochSecond(seconds)
        val amount = precipitation.getOrNull(index)
        if (amount == null || end <= now || end > now.plusSeconds(3600)) null
        else DashboardPrecipitation(end, amount)
    }
}
