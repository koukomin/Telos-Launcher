package de.mm20.launcher2.weather

import de.mm20.launcher2.serialization.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class NationalWeatherProviderTest {
    @Test
    fun forecastsConvertUnitsAndPreserveMissingFields() {
        val hour = Json.Lenient.decodeFromString<NwsHour>(
            """{"startTime":"2026-12-14T12:00:00-05:00","isDaytime":false,"temperature":50,
                "temperatureUnit":"F","windSpeed":"10 to 20 mph","windDirection":"SE",
                "probabilityOfPrecipitation":{"value":97},"shortForecast":"Light Rain"}"""
        )
        val forecast = checkNotNull(hour.toForecast("Washington", 1234))
        assertEquals(Instant.parse("2026-12-14T17:00:00Z").toEpochMilli(), forecast.timestamp)
        assertEquals(283.15, forecast.temperature, 0.001)
        assertEquals(6.7056, checkNotNull(forecast.windSpeed), 0.001)
        assertEquals(135.0, forecast.windDirection)
        assertEquals(Forecast.LIGHT_RAIN, forecast.icon)
        assertEquals(97, forecast.precipProbability)
        assertNull(forecast.humidity)
        assertTrue(forecast.night)
    }

    @Test
    fun emptyAdvisoriesAndIssuedWeatherWarningsAreDistinctResponses() {
        val empty = Json.Lenient.decodeFromString<AdvisoryCollection>("""{"features":[]}""")
        assertTrue(empty.features.isEmpty())
        val active = Json.Lenient.decodeFromString<AdvisoryCollection>(
            """{"features":[{"properties":{"event":"Winter Storm Warning","instruction":"Avoid travel."}}]}"""
        )
        assertEquals("Avoid travel.", active.features.single().properties.instruction)
    }
}
