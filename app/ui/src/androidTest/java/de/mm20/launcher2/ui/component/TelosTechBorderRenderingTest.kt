package de.mm20.launcher2.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.sqrt

class TelosTechBorderRenderingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sweepMovesWithoutCuttingEdgesOrCorners() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalTelosTechBorderEffect provides TelosTechBorderEffect.Sweep) {
                    Box(
                        Modifier.size(180.dp, 64.dp).testTag("border").background(Color.Black)
                            .telosTechCard(shape = RoundedCornerShape(16.dp), borderWidth = 4.dp,
                                alpha = 1f, backgroundColor = Color.Black),
                    )
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        fun screenshot() = compose.onNodeWithTag("border").captureToImage().asAndroidBitmap()
        val before = screenshot()
        compose.mainClock.advanceTimeBy(600)
        val after = screenshot()
        val density = after.height / 64f
        val edge = (2f * density).toInt().coerceAtLeast(1)
        val corner = ((16f - 14f / sqrt(2f)) * density).toInt()
        val points = listOf(
            after.width / 2 to edge, after.width / 2 to after.height - 1 - edge,
            edge to after.height / 2, after.width - 1 - edge to after.height / 2,
            corner to corner, after.width - 1 - corner to corner,
            corner to after.height - 1 - corner, after.width - 1 - corner to after.height - 1 - corner,
        )
        for ((x, y) in points) {
            val pixel = after.getPixel(x, y)
            assertTrue("Missing border at $x,$y", maxOf(android.graphics.Color.red(pixel),
                android.graphics.Color.green(pixel), android.graphics.Color.blue(pixel)) > 60)
        }
        assertNotEquals(before.getPixel(before.width / 2, edge), after.getPixel(after.width / 2, edge))
    }
}
