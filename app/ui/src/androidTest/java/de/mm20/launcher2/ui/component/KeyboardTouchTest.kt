package de.mm20.launcher2.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.mm20.launcher2.ui.keyboard.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class KeyboardTouchTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun physicalKeyTapsReachGreekEnglishAndNumberKeys() {
        val typed = StringBuilder()
        TelosKeyboardState.currentLanguage = KeyboardLanguage.Greek
        TelosKeyboardState.keyboardMode = KeyboardMode.Letters
        TelosKeyboardState.isShifted = false
        TelosKeyboardState.isCapsLock = false
        TelosKeyboardState.lastClipboardText = ""
        TelosKeyboardBuffer.clear()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.testTag("ime_panel")) {
                        TelosKeyboardView(
                            onKeyTap = { typed.append(it) },
                            onBackspace = {},
                            onEnter = {},
                            onSpace = {},
                            onToggleIncognito = {},
                            onSwitchLanguage = {},
                            onSelectLanguage = {},
                            onPickSystemKeyboard = {},
                            onSelectSuggestion = { typed.append(it) },
                            onPasteClipboardItem = {},
                            onStartVoiceTyping = {},
                            onTextEditingAction = {},
                            onVibrate = {},
                        )
                    }
                }
            }
        }
        // Use real pointer input: semantic performClick bypasses the broken gesture overlay.
        compose.onNodeWithText("α").performTouchInput { click() }
        compose.runOnIdle { assertEquals("α", typed.toString()) }
        val panel = compose.onNodeWithTag("ime_panel").fetchSemanticsNode().boundsInRoot
        val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "A normal keyboard must not expand its overlay over the whole window",
            panel.height < window.height * .75f,
        )
        // The visual glide trail must not participate in measurement even
        // while it has enough points to be drawn.
        val beforeTrail = compose.onNodeWithTag("ime_panel").fetchSemanticsNode().boundsInRoot
        var oldGlide = false
        var oldTrail = false
        compose.runOnIdle {
            oldGlide = TelosKeyboardAppearance.glideEnabled
            oldTrail = TelosKeyboardAppearance.glideTrailEnabled
            TelosKeyboardAppearance.glideEnabled = true
            TelosKeyboardAppearance.glideTrailEnabled = true
            TelosGlideTyping.currentPathPoints.clear()
            TelosGlideTyping.currentPathPoints.addAll(
                listOf(androidx.compose.ui.geometry.Offset(12f, 18f), androidx.compose.ui.geometry.Offset(42f, 36f))
            )
        }
        try {
            val duringTrail = compose.onNodeWithTag("ime_panel").fetchSemanticsNode().boundsInRoot
            assertEquals("Visible glide trail must not resize the IME", beforeTrail, duringTrail)
        } finally {
            compose.runOnIdle {
                TelosGlideTyping.currentPathPoints.clear()
                TelosKeyboardAppearance.glideEnabled = oldGlide
                TelosKeyboardAppearance.glideTrailEnabled = oldTrail
            }
        }
        compose.runOnIdle { TelosKeyboardState.currentLanguage = KeyboardLanguage.English }
        val topKey = compose.onNodeWithText("q").fetchSemanticsNode().boundsInRoot
        val homeKey = compose.onNodeWithText("a").fetchSemanticsNode().boundsInRoot
        assertTrue("The shorter home row is inset", homeKey.left > topKey.left)
        compose.onNodeWithText("q").performTouchInput { click() }
        compose.onNodeWithText("?123").performTouchInput { click() }
        compose.onNodeWithText("1").performTouchInput { click() }
        compose.runOnIdle { assertEquals("αq1", typed.toString()) }
    }

    @Test
    fun candidateStripExposesFullWordAndAcceptsTapAndLongPress() {
        var selected: String? = null
        var removed: String? = null
        compose.setContent {
            MaterialTheme {
                KeyboardCandidateStrip(
                    suggestions = listOf("καλημέρα", "καλησπέρα", "καληνύχτα"),
                    typedWord = "καλ",
                    onRemoveSuggestion = { removed = it },
                    onSelectWord = { selected = it },
                )
            }
        }
        compose.onAllNodesWithContentDescription("καλημέρα").assertCountEquals(1)
        val top = compose.onNodeWithContentDescription("καλημέρα")
        top.assertIsDisplayed().assertHasClickAction()
        top.performTouchInput { click() }
        compose.runOnIdle { assertEquals("καλημέρα", selected) }
        top.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals("καλημέρα", removed)
            assertEquals("καλημέρα", selected)
        }
    }
}
