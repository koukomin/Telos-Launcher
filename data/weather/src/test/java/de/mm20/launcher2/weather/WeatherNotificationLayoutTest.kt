package de.mm20.launcher2.weather

import de.mm20.launcher2.base.R as BaseR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherNotificationLayoutTest {
    @Test fun columnsShrinkForLargeTextAndStayBounded() {
        assertEquals(4, notificationHourCount(360, 1f))
        assertEquals(2, notificationHourCount(360, 2f))
        assertEquals(6, notificationHourCount(1200, 1f))
        assertTrue(notificationHourCount(0, Float.NaN) in 2..6)
    }

    @Test fun clearNightUsesTheMoonAndRainUsesTheRainIcon() {
        assertEquals(BaseR.drawable.dark_mode_24px, notificationWeatherIcon(Forecast.CLEAR, true))
        assertEquals(BaseR.drawable.sunny_20px, notificationWeatherIcon(Forecast.CLEAR, false))
        assertEquals(BaseR.drawable.rainy_20px, notificationWeatherIcon(Forecast.RAIN, false))
    }
}
