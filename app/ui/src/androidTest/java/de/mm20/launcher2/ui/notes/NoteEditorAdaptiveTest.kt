package de.mm20.launcher2.ui.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NoteEditorAdaptiveTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bodyRemainsEditableBelowLargeTitleAndLabelsInShortWindow() {
        val draft = mutableStateOf(
            Note(
                title = "A title that wraps across many lines at the larger font size ".repeat(4).trim(),
                body = "Original body",
                labels = List(12) { "long-label-$it" },
            ),
        )
        val original = draft.value

        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.size(width = 300.dp, height = 220.dp)) {
                        NoteEditor(
                            note = draft.value,
                            labels = original.labels,
                            onChange = { draft.value = it },
                            onClose = {},
                            onArchive = {},
                            onTrash = {},
                        )
                    }
                }
            }
        }

        compose.onNodeWithText(original.body).performScrollTo().assertIsDisplayed()
            .performTextReplacement("Updated body")
        compose.runOnIdle {
            assertEquals(original.copy(body = "Updated body"), draft.value)
        }
    }
}
