package de.mm20.launcher2.ui.media.stremio

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StremioNoticeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextNoticeShowsRoutingWarningAndBothChoices() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var accepted: Boolean? by mutableStateOf(null)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    Surface(Modifier.requiredSize(320.dp, 480.dp)) { NoticeCard { accepted = it } }
                }
            }
        }
        compose.onNodeWithText(context.getString(I18nR.string.telos_stremio_tor_udp_warning))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.telos_stremio_continue_recommended))
            .performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(true, accepted) }
        compose.onNodeWithText(context.getString(I18nR.string.telos_stremio_continue_without))
            .performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(false, accepted) }
    }

    @Test fun accountMenuAppearsAfterNoticeAndShowsTheActiveEmail() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var noticeAccepted by mutableStateOf(false)
        var email: String? by mutableStateOf(null)
        var clicks by mutableStateOf(0)
        compose.setContent {
            MaterialTheme { StremioAccountMenuItem(noticeAccepted, email) { clicks++ } }
        }
        val account = context.getString(I18nR.string.au22_stremio_account)
        compose.onNodeWithText(account).assertDoesNotExist()
        compose.runOnIdle { noticeAccepted = true }
        compose.onNodeWithText(account).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, clicks); email = "user@example.test" }
        compose.onNodeWithText("user@example.test").assertIsDisplayed()
    }
}
