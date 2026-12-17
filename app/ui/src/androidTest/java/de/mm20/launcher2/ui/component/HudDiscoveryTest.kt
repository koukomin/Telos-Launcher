package de.mm20.launcher2.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.base.R
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HudDiscoveryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun overflowShortcutsPersistAndKeepTheirAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "shortcut_test_" + java.util.UUID.randomUUID()
        val prefs = context.getSharedPreferences("telos_hud_pins", android.content.Context.MODE_PRIVATE)
        val editing = mutableStateOf(true)
        val visible = mutableStateOf(true)
        val currentKey = mutableStateOf(key)
        var calls = 0
        try {
            compose.setContent {
                MaterialTheme {
                    if (visible.value) TelosPinnedActions(
                        key = currentKey.value,
                        actions = listOf(TelosHudAction("action", R.drawable.search_24px, "Shortcut") { calls++ }),
                        editing = editing.value,
                        onDismiss = { editing.value = false },
                    )
                }
            }
            compose.onNodeWithContentDescription(context.getString(I18nR.string.notes_pin) + ": Shortcut").performClick()
            compose.onNodeWithText(context.getString(I18nR.string.hc_close)).performClick()
            compose.onNodeWithContentDescription("Shortcut").performClick()
            compose.runOnIdle { assertEquals(1, calls); visible.value = false }
            compose.runOnIdle { visible.value = true }
            compose.onNodeWithContentDescription("Shortcut").assertIsDisplayed()
            compose.runOnIdle { currentKey.value = key + "_other" }
            compose.onNodeWithContentDescription("Shortcut").assertDoesNotExist()
            compose.runOnIdle { currentKey.value = key; editing.value = true }
            compose.onNodeWithText(context.getString(I18nR.string.pdft_reset)).performClick()
            compose.onNodeWithText(context.getString(I18nR.string.hc_close)).performClick()
            compose.onNodeWithContentDescription("Shortcut").assertDoesNotExist()
        } finally {
            prefs.edit().remove(key).remove("$key.order").remove(key + "_other").remove(key + "_other.order").commit()
        }
    }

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
    @Test fun pinnedActionMovesFirstAndPersistsIndependentlyPerHud() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "hud_test_" + java.util.UUID.randomUUID()
        val otherKey = key + "_other"
        val prefs = context.getSharedPreferences("telos_hud_pins", android.content.Context.MODE_PRIVATE)
        val currentKey = mutableStateOf(key)
        val visible = mutableStateOf(true)
        try {
            compose.setContent {
                MaterialTheme {
                    if (visible.value) TelosCommandHud(
                        pinnedActionsKey = currentKey.value,
                        actions = listOf(
                            TelosHudAction("a", R.drawable.search_24px, "Action A") {},
                            TelosHudAction("b", R.drawable.search_24px, "Action B") {},
                        ),
                    )
                }
            }
            val help = context.getString(I18nR.string.help)
            val pin = context.getString(I18nR.string.notes_pin)
            compose.onNodeWithContentDescription(help).performClick()
            compose.onNodeWithContentDescription("$pin: Action B").performClick()
            compose.onNodeWithText(context.getString(I18nR.string.hc_close)).performClick()
            fun left(label: String) = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.left
            assertTrue(left("Action B") < left("Action A"))
            compose.runOnIdle { visible.value = false }
            compose.runOnIdle { visible.value = true }
            assertTrue(left("Action B") < left("Action A"))
            compose.runOnIdle { currentKey.value = otherKey }
            assertTrue(left("Action A") < left("Action B"))
            compose.runOnIdle { currentKey.value = key }
            compose.onNodeWithContentDescription(help).performClick()
            compose.onNodeWithContentDescription("$pin: Action A").performScrollTo().performClick()
            compose.onNodeWithContentDescription(context.getString(I18nR.string.pdft_move_up) + ": Action A").performScrollTo().performClick()
            compose.onNodeWithText(context.getString(I18nR.string.hc_close)).performClick()
            assertTrue(left("Action A") < left("Action B"))
            compose.runOnIdle { visible.value = false }
            compose.runOnIdle { visible.value = true }
            assertTrue(left("Action A") < left("Action B"))
            compose.onNodeWithContentDescription(help).performClick()
            compose.onNodeWithText(context.getString(I18nR.string.pdft_reset)).performClick()
            compose.onNodeWithText(context.getString(I18nR.string.hc_close)).performClick()
            assertTrue(prefs.getStringSet(key, emptySet()).isNullOrEmpty())
        } finally {
            prefs.edit().remove(key).remove("$key.order").remove(otherKey).remove("$otherKey.order").commit()
        }
    }

}
