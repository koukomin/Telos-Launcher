package de.mm20.launcher2.weather

import de.mm20.launcher2.serialization.Json
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException

/**
 * WeatherProvider is a factory: each refresh/location search gets a new provider instance.
 * The Ktor engines belong to the process, not to an individual request or provider instance.
 * Keep one lazy client per known origin, as the NWS and dashboard clients already do.
 */
internal enum class WeatherApiClient(private val baseUrl: String) {
    OpenMeteo("https://api.open-meteo.com/"),
    BrightSky("https://api.brightsky.dev/"),
    OpenWeatherMap("https://api.openweathermap.org/"),
    MetNo("https://api.met.no");

    val client: HttpClient by lazy {
        HttpClient {
            install(ContentNegotiation) { json(Json.Lenient) }
            defaultRequest { url(baseUrl) }
        }
    }
}

/** A cancelled refresh/search is not a provider failure and must not be logged or converted to null. */
internal inline fun <T> weatherRequestOrNull(onFailure: (Exception) -> Unit, block: () -> T): T? =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        onFailure(failure)
        null
    }
