package de.mm20.launcher2.ui.media.stremio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.comms.stremio.StremioPlaybackSettings
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StremioLanguagePreferencesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextCanSelectMediaDefaultAndPreservesFallback() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = context.getString(I18nR.string.dl_category_audio)
        val primary = "$audio · ${context.getString(I18nR.string.au3_appearance_cs_primary)}"
        val secondary = "$audio · ${context.getString(I18nR.string.au3_appearance_cs_secondary)}"
        var settings by mutableStateOf(StremioPlaybackSettings(audio = "el", audioFallback = "en"))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        StremioLanguagePreferences(settings, listOf("el" to "Greek", "en" to "English")) { settings = it }
                    }
                }
            }
        }
        compose.onNodeWithText(primary).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(I18nR.string.stremio_audio_media_default)).assertIsDisplayed().performClick()
        compose.onNodeWithText(secondary).performScrollTo().assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT, settings.audio)
            assertEquals("en", settings.audioFallback)
        }
    }
}
