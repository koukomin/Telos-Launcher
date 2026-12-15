package de.mm20.launcher2.ui.media.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VideoTransportControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun playStaysAtPlayerCenterAcrossQueueBoundariesAndWidths() {
        var hasPrevious by mutableStateOf(false)
        var hasNext by mutableStateOf(false)
        var playerWidth by mutableStateOf(320.dp)
        compose.setContent {
            Box(Modifier.requiredSize(playerWidth, 200.dp).testTag("player")) {
                VideoTransportControls(
                    previous = if (hasPrevious) ({ Box(Modifier.size(48.dp).testTag("previous")) }) else null,
                    rewind = { Box(Modifier.size(48.dp)) },
                    playPause = { Box(Modifier.size(56.dp).testTag("play")) },
                    forward = { Box(Modifier.size(48.dp)) },
                    next = if (hasNext) ({ Box(Modifier.size(48.dp).testTag("next")) }) else null,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        for (width in listOf(220.dp, 320.dp, 600.dp)) {
            for ((previous, next) in listOf(false to false, false to true, true to true, true to false)) {
                compose.runOnIdle {
                    playerWidth = width
                    hasPrevious = previous
                    hasNext = next
                }
                val player = compose.onNodeWithTag("player").fetchSemanticsNode().boundsInRoot
                val play = compose.onNodeWithTag("play").fetchSemanticsNode().boundsInRoot
                assertEquals(player.center.x, play.center.x, 1f)
                assertEquals(player.center.y, play.center.y, 1f)
                if (previous) compose.onNodeWithTag("previous").assertExists()
                else compose.onNodeWithTag("previous").assertDoesNotExist()
                if (next) compose.onNodeWithTag("next").assertExists()
                else compose.onNodeWithTag("next").assertDoesNotExist()
            }
        }
    }
}
