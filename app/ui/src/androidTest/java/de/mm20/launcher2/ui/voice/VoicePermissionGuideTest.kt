package de.mm20.launcher2.ui.voice

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VoicePermissionGuideTest {
    @get:Rule val compose = createComposeRule()

    @Test fun guidanceOffersExplicitSettingsRequestAndCancelActions() {
        var requests = 0
        var settings = 0
        var dismissals = 0
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            MaterialTheme {
                VoiceMicrophonePermissionDialog(
                    onDismiss = { dismissals++ }, onSettings = { settings++ }, onRequest = { requests++ },
                )
            }
        }
        compose.onNodeWithText(context.getString(I18nR.string.voice_permission_needed)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, requests); assertEquals(0, settings) }
        compose.onNodeWithText(context.getString(I18nR.string.au_video_open_settings)).assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(1, settings); assertEquals(0, requests) }
        compose.onNodeWithText(context.getString(I18nR.string.hc_allow)).assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(1, requests) }
        compose.onNodeWithText(context.getString(I18nR.string.hc_cancel)).performClick()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }
}
