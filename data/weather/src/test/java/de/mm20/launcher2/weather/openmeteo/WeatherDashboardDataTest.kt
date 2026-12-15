package de.mm20.launcher2.weather.openmeteo

import de.mm20.launcher2.serialization.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WeatherDashboardDataTest {
    @Test
    fun dashboardUsesLocationTimeZoneAndDoesNotInventMissingSolarEvents() {
        val response = Json.Lenient.decodeFromString<DashboardResponse>(
            """{"timezone":"Europe/Athens","current":{"apparent_temperature":3.9,"visibility":50420.0},
               "daily":{"sunrise":[1797226368],"sunset":[null]}}"""
        )
        val now = Instant.parse("2026-12-14T12:00:00Z")
        val sky = response.sky(37.98, 23.72, now)
        assertEquals(3.9, response.current?.feelsLikeCelsius ?: error("Missing apparent temperature"), 0.001)
        assertNull(response.current?.dewPointCelsius)
        assertEquals(ZoneId.of("Europe/Athens"), sky.sunrise?.zone)
        assertEquals(Instant.ofEpochSecond(1797226368), sky.sunrise?.toInstant())
        assertNull(sky.sunset)
        assertTrue(sky.fullMoon.toInstant().isAfter(now))
        assertTrue(sky.newMoon.toInstant().isAfter(now))
    }

    @Test
    fun nextHourFiltersPastUnknownAndOutOfRangeAmounts() {
        val now = Instant.ofEpochSecond(3600)
        val intervals = PrecipitationIntervals(
            time = listOf(3600, 4500, 5400, 6300, 7200, 8100),
            precipitation = listOf(0.8, 0.0, null, 0.5, 0.3, 2.0),
        )
        assertEquals(listOf(4500L, 6300L, 7200L), intervals.nextHour(now).map { it.endingAt.epochSecond })
        assertEquals(listOf(0.0, 0.5, 0.3), intervals.nextHour(now).map { it.millimeters })
    }

    @Test
    fun zeroPollenCountsDoNotBecomeMissingReadings() {
        val response = Json.Lenient.decodeFromString<AirResponse>(
            """{"current":{"time":1797267600,"us_aqi":38,"alder_pollen":0.0,"grass_pollen":1.2}}"""
        )
        val air = checkNotNull(response.current).toDashboardAir()
        assertEquals(38, air.usIndex)
        assertEquals(listOf(0.0, null, 1.2, null, null, null), air.pollen)
    }
}
