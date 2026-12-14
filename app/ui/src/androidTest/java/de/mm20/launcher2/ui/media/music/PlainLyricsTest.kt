package de.mm20.launcher2.ui.media.music

import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlainLyricsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longLyricsScrollWithLargeText() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme {
                    PlainLyrics((1..100).joinToString("\n") { "Line $it" }, Modifier.height(100.dp).testTag("plain-lyrics"))
                }
            }
        }
        val node = compose.onNodeWithTag("plain-lyrics")
        val before = node.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(before.maxValue() > 0f)
        val initial = before.value()
        node.performTouchInput { swipeUp() }
        compose.waitForIdle()
        val after = node.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(after.value() > initial)
    }
}
