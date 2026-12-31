package de.mm20.launcher2.ui.media.hub

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Rule
import org.junit.Test

class MediaSettingsAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextLanguageSelectionIsReachable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audioTitle = context.getString(I18nR.string.dl_category_audio) + " · " + context.getString(I18nR.string.search_android_language)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme { MediaSettingsDialog(onDismiss = {}) }
            }
        }
        compose.onNodeWithText(context.getString(I18nR.string.vn_match_frame_rate)).assertIsDisplayed()
        compose.onNodeWithText(audioTitle).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(I18nR.string.au3_appearance_font_default) + " · " + context.getString(I18nR.string.dl_category_audio))
            .assertIsDisplayed()
    }
}
