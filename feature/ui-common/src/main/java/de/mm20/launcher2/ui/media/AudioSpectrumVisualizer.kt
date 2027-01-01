package de.mm20.launcher2.ui.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.comms.media.PlaybackSpectrum
import de.mm20.launcher2.ui.component.TelosSurfaceTokens
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.telosAccentFor


@Composable
fun AudioSpectrumVisualizer(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = PlaybackSpectrum.BAR_COUNT,
) {
    DisposableEffect(Unit) {
        PlaybackSpectrum.addListener()
        onDispose { PlaybackSpectrum.removeListener() }
    }
    val live by PlaybackSpectrum.bars.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val plate = TelosSurfaceTokens.cardOpaque()
    val primary = readableTechTextColor(plate, telosAccentFor(0), colors.onSurface)
    val accent = readableTechTextColor(plate, telosAccentFor(2), colors.onSurface)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(plate)
            .border(1.dp, Brush.horizontalGradient(listOf(primary.copy(alpha = 0.4f), accent.copy(alpha = 0.4f))), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(40.dp)) {
            val totalWidth = size.width
            val height = size.height
            val gap = 4.dp.toPx()
            val barWidth = (totalWidth - (gap * (barCount - 1))) / barCount
            val n = minOf(barCount, live.size)

            for (i in 0 until barCount) {
                val sample = if (i < n) live[i] else 0f
                val factor = if (isPlaying) sample.coerceIn(0.06f, 1f) else 0.08f
                val barHeight = height * factor
                val x = i * (barWidth + gap)
                val y = height - barHeight
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(accent, primary)),
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}
