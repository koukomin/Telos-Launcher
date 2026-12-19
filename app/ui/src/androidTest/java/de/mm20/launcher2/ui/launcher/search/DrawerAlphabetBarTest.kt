package de.mm20.launcher2.ui.launcher.search

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.i18n.R as I18nR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
class DrawerAlphabetBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextIndexAnnouncesCurrentSectionAndSupportsDpad() {
        var selected: DrawerLetter? = null
        var minimumPx = 0f
        lateinit var inputModeManager: InputModeManager
        val target = DrawerLetter("Α", 0)
        val beta = DrawerLetter("Β", 1)
        val section = mutableStateOf("Α")
        compose.setContent {
            inputModeManager = LocalInputModeManager.current
            val density = LocalDensity.current
            minimumPx = density.density * 48f
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    var expanded by remember { mutableStateOf(false) }
                    DrawerAlphabetBar(listOf(target, beta), expanded, { expanded = it }, section.value) {
                        selected = it
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val index = compose.onNodeWithContentDescription(context.getString(I18nR.string.drawer_alphabet_index))
        fun sectionIs(letter: String) = SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, context.getString(I18nR.string.drawer_current_section, letter),
        )
        index.assert(sectionIs("Α"))
        compose.runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
        index.requestFocus()
        index.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        index.performKeyInput { pressKey(Key.DirectionRight) }
        val alpha = compose.onNodeWithText("Α").assertIsDisplayed()
        val bounds = alpha.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.width >= minimumPx && bounds.height >= minimumPx)
        alpha.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        val betaButton = compose.onNodeWithText("Β").assertIsFocused()
        betaButton.performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(beta, selected) }
        index.assert(sectionIs("Α"))
        betaButton.assert(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, context.getString(I18nR.string.drawer_selected_letter, "Β"),
        ))
        betaButton.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun indexJumpsPastProfileHeaderToTheRequestedApp() {
        compose.setContent {
            MaterialTheme {
                val state = rememberLazyListState()
                val scope = rememberCoroutineScope()
                LazyColumn(state = state, modifier = Modifier.height(240.dp)) {
                    stickyHeader(key = "index") {
                        DrawerAlphabetBar(listOf(DrawerLetter("Ζ", 16)), true, {}) { letter ->
                            val header = state.layoutInfo.visibleItemsInfo.first { it.key == "index" }
                            scope.launch { state.scrollToItem(drawerLetterRow(header.index, letter.appIndex, 1, true, true), -header.size) }
                        }
                    }
                    item(key = "profile") { Text("Profile") }
                    items(30) { Text("App $it", modifier = Modifier.height(48.dp)) }
                }
            }
        }
        compose.onNodeWithText("Ζ").performClick()
        val app = compose.onNodeWithText("App 16").assertIsDisplayed()
        val headerBottom = compose.onNodeWithText("Ζ").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(app.fetchSemanticsNode().boundsInRoot.top >= headerBottom - 1f)
    }
}
