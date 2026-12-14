package de.mm20.launcher2.ui.network

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.network.impl.TelosNetworkSpeedometer

private const val TRAFFIC_WINDOW_MS = 49_000L

@Composable
fun LiveTrafficGraph(modifier: Modifier = Modifier) {
    val sample by TelosNetworkSpeedometer.speedState.collectAsStateWithLifecycle()
    val history = remember { mutableStateListOf<TelosNetworkSpeedometer.SpeedState>() }

    LaunchedEffect(sample) {
        if (sample.sampledAtMs == 0L) return@LaunchedEffect
        if (sample.sampledAtMs > (history.lastOrNull()?.sampledAtMs ?: 0L)) history.add(sample)
        while (history.isNotEmpty() && history.first().sampledAtMs < sample.sampledAtMs - TRAFFIC_WINDOW_MS) {
            history.removeAt(0)
        }
    }

    val downloadColor = MaterialTheme.colorScheme.primary
    val uploadColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    Canvas(modifier = modifier.fillMaxWidth()) {
        val width = size.width
        val height = size.height

        val latest = history.lastOrNull()?.sampledAtMs ?: 0L
        val maxVal = maxOf(
            1L,
            history.maxOfOrNull { it.downloadSpeedBytesPerSec } ?: 0L,
            history.maxOfOrNull { it.uploadSpeedBytesPerSec } ?: 0L,
        ).toFloat()

        for (i in 1..3) drawLine(gridColor, Offset(0f, height * i / 4f), Offset(width, height * i / 4f), strokeWidth = 1.dp.toPx())
        fun drawGraph(color: Color, rate: (TelosNetworkSpeedometer.SpeedState) -> Long) {
            if (history.size < 2) return
            val path = Path()
            history.forEachIndexed { index, point ->
                val x = width * (1f - (latest - point.sampledAtMs).toFloat() / TRAFFIC_WINDOW_MS)
                val y = height - rate(point) / maxVal * height
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = color, style = Stroke(width = 4f))
        }

        drawGraph(downloadColor) { it.downloadSpeedBytesPerSec }
        drawGraph(uploadColor) { it.uploadSpeedBytesPerSec }
    }
}
