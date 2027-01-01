package de.mm20.launcher2.weather

import de.mm20.launcher2.weather.openweathermap.CurrentWeatherResult
import de.mm20.launcher2.weather.openweathermap.CurrentWeatherResultRain
import de.mm20.launcher2.weather.openweathermap.CurrentWeatherResultSnow
import de.mm20.launcher2.weather.openweathermap.ForecastResultList
import de.mm20.launcher2.weather.openweathermap.ForecastResultRain
import de.mm20.launcher2.weather.openweathermap.ForecastResultSnow
import de.mm20.launcher2.weather.openweathermap.precipitationPerHour
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class WeatherApiLifecycleTest {
    @Test fun oneProcessClientPerProviderOrigin() {
        val sources = WeatherApiClient.entries
        val clients = sources.map { it.client }
        sources.forEachIndexed { index, source ->
            assertSame(clients[index], source.client)
            for (other in sources.indices) if (index != other) assertNotSame(clients[index], clients[other])
        }
    }

    @Test fun cancellationIsNotLoggedOrConvertedToProviderFailure() {
        val cancelled = CancellationException("Location search superseded")
        var logs = 0
        val thrown = assertThrows(CancellationException::class.java) {
            weatherRequestOrNull({ logs++ }) { throw cancelled }
        }
        assertSame(cancelled, thrown)
        assertEquals(0, logs)
        val ordinaryFailure = IOException("Disconnected")
        assertNull(weatherRequestOrNull({ error -> assertSame(ordinaryFailure, error); logs++ }) { throw ordinaryFailure })
        assertEquals(1, logs)
        assertEquals("forecast", weatherRequestOrNull({ fail("Unexpected failure") }) { "forecast" })
    }

    @Test fun openWeatherMapPrecipitationUsesEachHoursOwnRainAndSnow() {
        val current = CurrentWeatherResult(
            coord = null, weather = null, main = null, wind = null, clouds = null,
            rain = CurrentWeatherResultRain(2.0, 60.0),
            snow = CurrentWeatherResultSnow(null, 3.0),
            dt = null, sys = null, timezone = null, id = null, name = null,
        )
        assertEquals(3.0, current.precipitationPerHour(), 0.0001)
        val forecast = ForecastResultList(
            dt = null, main = null, weather = null, clouds = null, wind = null,
            rain = ForecastResultRain(9.0), snow = ForecastResultSnow(12.0),
            sys = null, dtTxt = null,
        )
        assertEquals(7.0, forecast.precipitationPerHour(), 0.0001)
        assertEquals(0.0, forecast.copy(rain = null, snow = null).precipitationPerHour(), 0.0001)
    }
}
