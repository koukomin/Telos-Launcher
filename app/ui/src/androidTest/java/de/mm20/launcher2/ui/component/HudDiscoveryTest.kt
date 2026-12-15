package de.mm20.launcher2.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.base.R
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HudDiscoveryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun helpListsTheCurrentActionsAndRunsTheChosenAction() {
        var selected = ""
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            MaterialTheme {
                TelosCommandHud(
                    actions = listOf(TelosHudAction("filter", R.drawable.search_24px, "Favorite items") { selected = "favorite" }),
                )
            }
        }
        compose.onNodeWithContentDescription(context.getString(I18nR.string.help)).performClick()
        compose.onNodeWithText("Favorite items").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("favorite", selected) }
    }
}
