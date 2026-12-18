package de.mm20.launcher2.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCoordinatesTest {
    @Test
    fun longitudeDeterminesEastOrWestIndependentlyOfLatitude() {
        assertEquals("51°30'N 0°15'W", formatWeatherCoordinates(51.5, -0.25))
        assertEquals("33°45'S 151°30'E", formatWeatherCoordinates(-33.75, 151.5))
    }

    @Test
    fun roundsIntoNextDegreeAndPreservesZeroConvention() {
        assertEquals("90°0'N 180°0'W", formatWeatherCoordinates(89.999, -179.999))
        assertEquals("0°0'N 0°0'E", formatWeatherCoordinates(0.0, 0.0))
    }
}
