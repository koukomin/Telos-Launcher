package de.mm20.launcher2.ui.network

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.network.impl.TelosNetworkSpeedometer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.i18n.R as I18nR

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
    val graphDescription = if (sample.sampledAtMs == 0L) {
        stringResource(I18nR.string.netui_a_traffic_graph_empty)
    } else {
        stringResource(
            I18nR.string.netui_a_traffic_graph_desc,
            sample.formattedDownload,
            sample.formattedUpload,
        )
    }
    Spacer(modifier.fillMaxWidth()
        .semantics { contentDescription = graphDescription }
        .drawWithCache {
        val width = size.width
        val height = size.height
        val latest = history.lastOrNull()?.sampledAtMs ?: 0L
        val maxVal = maxOf(1L, history.maxOfOrNull { it.downloadSpeedBytesPerSec } ?: 0L,
            history.maxOfOrNull { it.uploadSpeedBytesPerSec } ?: 0L).toFloat()
        val gridStroke = 1.dp.toPx()
        val traceStroke = Stroke(width = 2.dp.toPx())
        fun pathFor(rate: (TelosNetworkSpeedometer.SpeedState) -> Long): Path? {
            if (history.size < 2) return null
            return Path().apply {
                history.forEachIndexed { index, point ->
                    val x = width * (1f - (latest - point.sampledAtMs).toFloat() / TRAFFIC_WINDOW_MS)
                    val y = height - rate(point) / maxVal * height
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
        }
        val download = pathFor { it.downloadSpeedBytesPerSec }
        val upload = pathFor { it.uploadSpeedBytesPerSec }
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
