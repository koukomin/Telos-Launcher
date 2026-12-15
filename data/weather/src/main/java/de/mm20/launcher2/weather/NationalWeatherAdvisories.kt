package de.mm20.launcher2.weather

import de.mm20.launcher2.serialization.Json
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class NationalWeatherAdvisory(
    val event: String,
    val headline: String? = null,
    val description: String? = null,
    val instruction: String? = null,
)

@Serializable
internal data class AdvisoryCollection(val features: List<AdvisoryFeature>)

@Serializable
internal data class AdvisoryFeature(val properties: NationalWeatherAdvisory)

internal val nwsClient by lazy {
    HttpClient {
        expectSuccess = true
        install(HttpTimeout) { requestTimeoutMillis = 12_000 }
        install(ContentNegotiation) { json(Json.Lenient) }
    }
}

/** Official active watches, warnings and advisories for locations covered by the US NWS. */
suspend fun loadNationalWeatherAdvisories(latitude: Double, longitude: Double): List<NationalWeatherAdvisory> {
    require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    fun round(value: Double) = (value * 10_000).roundToInt() / 10_000.0
    return nwsClient.get("https://api.weather.gov/alerts/active") {
        parameter("point", "${round(latitude)},${round(longitude)}")
        header("User-Agent", "Telos-Launcher (https://github.com/koukomin/Telos-Launcher)")
        header("Accept", "application/geo+json")
    }.body<AdvisoryCollection>().features.map { it.properties }
}
