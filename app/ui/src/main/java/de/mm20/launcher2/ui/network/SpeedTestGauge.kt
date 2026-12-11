package de.mm20.launcher2.ui.network

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/** Log scale keeps lower rates visible; the readout keeps its full rate above the 1 Gbps scale. */
@Composable
internal fun SpeedTestGauge(mbps: Double?, readout: String, accent: Color) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant
    val fraction = gaugeFraction(mbps ?: 0.0)
    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.widthIn(max = 320.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            Canvas(Modifier.fillMaxWidth().aspectRatio(1.9f)) {
                val stroke = 6.dp.toPx()
                val radius = minOf((size.width - stroke * 2) / 2, size.height - stroke).coerceAtLeast(0f)
                val center = Offset(size.width / 2, radius + stroke)
                val topLeft = Offset(center.x - radius, center.y - radius)
                val diameter = Size(radius * 2, radius * 2)
                val arc = Stroke(width = stroke, cap = StrokeCap.Round)
                drawArc(track.copy(alpha = 0.24f), 180f, 180f, false, topLeft, diameter, style = arc)
                if (fraction > 0f) drawArc(accent, 180f, 180f * fraction, false, topLeft, diameter, style = arc)
                listOf(0.0, 10.0, 100.0, 1000.0).forEach { tick ->
                    val angle = Math.PI * (1 + gaugeFraction(tick))
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(track, center + direction * (radius - stroke * 2.5f),
                        center + direction * (radius - stroke * 1.5f), strokeWidth = 2.dp.toPx())
                }
            }
        }
        Row(
            Modifier.widthIn(max = 320.dp).fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0", style = MaterialTheme.typography.labelSmall)
            Text("1 Gbps", style = MaterialTheme.typography.labelSmall)
        }
        Text(readout, style = MaterialTheme.typography.headlineMedium)
    }
}

private fun gaugeFraction(mbps: Double): Float =
    (log10(1 + mbps.coerceIn(0.0, 1000.0)) / log10(1001.0)).toFloat()
