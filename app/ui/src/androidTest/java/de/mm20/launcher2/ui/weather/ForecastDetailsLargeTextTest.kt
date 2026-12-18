package de.mm20.launcher2.ui.weather

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import de.mm20.launcher2.weather.Forecast
import org.junit.Rule
import org.junit.Test

class ForecastDetailsLargeTextTest {
    @get:Rule val compose = createComposeRule()

    private val forecasts = List(48) { index ->
        Forecast(timestamp = 1_800_000_000_000L + index * 3_600_000L, temperature = 283.15,
            icon = Forecast.CLEAR, condition = "Forecast $index", location = "Sample city",
            provider = "fixture", updateTime = 1_800_000_000_000L, humidity = 50.0, windSpeed = 2.0)
    }


    @Test fun lastAvailableForecastIsReachableWithLargeText() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme { ForecastDetailsDialog("Hourly", forecasts, false) {} }
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Forecast 47"))
        compose.onNodeWithText("Forecast 47").assertIsDisplayed()
    }

    @Test fun selectedHourIsVisibleWhenDetailsOpen() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    ForecastDetailsDialog("Hourly", forecasts, false, initialHour = forecasts[12].timestamp) {}
                }
            }
        }
        compose.onNodeWithText("Forecast 12").assertIsDisplayed()
    }
}
