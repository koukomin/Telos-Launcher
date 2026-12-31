package de.mm20.launcher2.ui.media.hub

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CompactMediaNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextSourceMenuAndBottomActionsWork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var source by mutableStateOf("Music")
        var expanded by mutableStateOf(false)
        var libraryClicks by mutableStateOf(0)
        var searches by mutableStateOf(0)
        compose.setContent {
            val density = LocalDensity.current
            val stack = androidx.navigation3.runtime.rememberNavBackStack(de.mm20.launcher2.ui.settings.main.MainRoute)
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 2f),
                de.mm20.launcher2.ui.locals.LocalBackStack provides stack,
            ) {
                MaterialTheme {
                    Surface(Modifier.requiredSize(320.dp, 640.dp)) {
                        Column {
                            MediaToolbarHeader(source, {}, { expanded = true }, actions = {}, compactSources = true,
                                sourceMenu = {
                                    DropdownMenu(expanded, { expanded = false }) {
                                        DropdownMenuItem(text = { Text("Radio") }, onClick = { source = "Radio"; expanded = false })
                                    }
                                })
                            CompactMediaNavigation(onLibrary = { libraryClicks++ }, onSearch = { searches++ })
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("media-source-selector").assertIsDisplayed().performClick()
        compose.onNodeWithText("Radio").performClick()
        compose.onNodeWithText("Radio").assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.au_video_tab_library)).performClick()
        compose.onNodeWithText(context.getString(I18nR.string.hc_search)).performClick()
        compose.runOnIdle { assertEquals(1, libraryClicks); assertEquals(1, searches) }
        val more = context.getString(I18nR.string.hc_more)
        compose.onAllNodesWithContentDescription(more).assertCountEquals(1)
        compose.onNodeWithContentDescription(more).performClick()
        compose.onNodeWithText(context.getString(I18nR.string.telos_media_settings)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(I18nR.string.telos_headset_playback_title)).assertIsDisplayed()
    }
}
