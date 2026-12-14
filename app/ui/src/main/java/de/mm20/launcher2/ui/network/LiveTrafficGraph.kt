package de.mm20.launcher2.ui.network

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.network.impl.TelosNetworkSpeedometer

@Composable
fun LiveTrafficGraph(
    speedState: TelosNetworkSpeedometer.SpeedState,
    modifier: Modifier = Modifier,
) {
    val maxPoints = 50
    val rxHistory = remember { mutableStateListOf<Float>() }
    val txHistory = remember { mutableStateListOf<Float>() }

    LaunchedEffect(speedState) {
        rxHistory.add(speedState.downloadSpeedBytesPerSec.toFloat())
        txHistory.add(speedState.uploadSpeedBytesPerSec.toFloat())
        if (rxHistory.size > maxPoints) rxHistory.removeAt(0)
        if (txHistory.size > maxPoints) txHistory.removeAt(0)
    }

    val downloadColor = MaterialTheme.colorScheme.primary
    val uploadColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    Spacer(modifier.fillMaxWidth().drawWithCache {
        val width = size.width
        val height = size.height
        val maxVal = maxOf(1f, rxHistory.maxOrNull() ?: 1f, txHistory.maxOrNull() ?: 1f)
        val stepX = width / (maxPoints - 1)
        val gridStroke = 1.dp.toPx()
        val traceStroke = Stroke(width = 4f)

        fun pathFor(history: List<Float>): Path? {
            if (history.size < 2) return null
            val startX = width - (history.size - 1) * stepX
            return Path().apply {
                moveTo(startX, height - (history[0] / maxVal) * height)
                for (i in 1 until history.size) {
                    lineTo(startX + i * stepX, height - (history[i] / maxVal) * height)
                }
            }
        }

        val download = pathFor(rxHistory)
        val upload = pathFor(txHistory)
        onDrawBehind {
            for (i in 1..3) {
                val y = height * i / 4f
                drawLine(gridColor, Offset(0f, y), Offset(width, y), strokeWidth = gridStroke)
            }
            download?.let { drawPath(it, color = downloadColor, style = traceStroke) }
            upload?.let { drawPath(it, color = uploadColor, style = traceStroke) }
        }
    })
}
