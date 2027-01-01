package de.mm20.launcher2.ui.media.video

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoScrimAccentTest {
    private fun contrast(a: Color, b: Color): Float {
        val high = maxOf(a.luminance(), b.luminance())
        val low = minOf(a.luminance(), b.luminance())
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test
    fun darkLightThemeAccentsFallBackToWhiteOnVideo() {
        for (opacity in listOf(.8f, .85f)) {
            val scrim = Color.Black.copy(alpha = opacity)
            for (preferred in listOf(Color(0xFF0E5A52), Color(0xFF111111))) {
                assertEquals(Color.White, readableVideoScrimAccent(scrim, preferred, Color.White))
            }
        }
    }

    @Test
    fun readableLightAccentsStayReadableAcrossVideoFrames() {
        val accents = listOf(Color(0xFF8FD3C6), Color(0xFF00F0FF), Color(0xFF0E5A52), Color(0xFF111111))
        val frames = listOf(Color.Black, Color.Gray, Color.White)
        for (opacity in listOf(.8f, .85f)) {
            val scrim = Color.Black.copy(alpha = opacity)
            for (preferred in accents) {
                val actual = readableVideoScrimAccent(scrim, preferred, Color.White)
                frames.forEach { frame ->
                    assertTrue(contrast(actual, scrim.compositeOver(frame)) >= 4.5f)
                }
            }
            assertEquals(accents.first(), readableVideoScrimAccent(scrim, accents.first(), Color.White))
        }
    }
}
