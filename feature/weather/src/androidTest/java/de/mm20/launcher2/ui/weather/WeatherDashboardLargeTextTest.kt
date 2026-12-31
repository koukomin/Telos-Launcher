package de.mm20.launcher2.ui.weather

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.weather.Forecast
import org.junit.Rule
import org.junit.Test

class WeatherDashboardLargeTextTest {
    @get:Rule val compose = createComposeRule()

    @Test fun portraitShowsTheCurrentLocationWithLargeText() = check(320, 640)
    @Test fun shortLandscapeShowsTheCurrentLocationWithLargeText() = check(800, 360)
    @Test fun tabletShowsTheCurrentLocationWithLargeText() = check(840, 800)

    private fun check(width: Int, height: Int) {
        val forecast = Forecast(timestamp = 1_800_000_000_000L, temperature = 283.15, icon = Forecast.CLEAR,
            condition = "Clear sky", location = "Sample city", provider = "fixture", updateTime = 1_800_000_000_000L)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Column(Modifier.requiredSize(width.dp, height.dp).verticalScroll(rememberScrollState())) {
                        CurrentWeatherCard(forecast, null, "Sample city", false, null, weatherArtworkMaxHeight(height.toFloat(), 2f).dp) {}
                    }
                }
            }
        }
        compose.onNodeWithText("10°").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sample city").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Clear sky").performScrollTo().assertIsDisplayed()
    }
}
