package de.mm20.launcher2.ui.network

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.tabularNumbers
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.layout.UiSpacing
import java.util.Locale
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/** Log scale keeps lower rates visible; the readout keeps its full rate above the 1 Gbps scale. */
@Composable
fun SpeedTestGauge(mbps: Double?, readout: String, accent: Color) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant
    val targetFraction = gaugeFraction(mbps ?: 0.0)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 220f),
        label = "speed_gauge_sweep",
    )
    val gaugeDescription = if (mbps == null) {
        stringResource(I18nR.string.netui_a_gauge_idle)
    } else {
        stringResource(I18nR.string.netui_a_gauge_desc, readout)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = gaugeDescription },
    ) {
        Box(Modifier.widthIn(max = 320.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            Canvas(Modifier.fillMaxWidth().aspectRatio(1.9f)) {
                val stroke = 10.dp.toPx()
                val radius = minOf((size.width - stroke * 2) / 2, size.height - stroke).coerceAtLeast(0f)
                val center = Offset(size.width / 2, radius + stroke)
                val topLeft = Offset(center.x - radius, center.y - radius)
                val diameter = Size(radius * 2, radius * 2)
                val arc = Stroke(width = stroke, cap = StrokeCap.Round)
                drawArc(track.copy(alpha = 0.2f), 180f, 180f, false, topLeft, diameter, style = arc)
                if (animatedFraction > 0f) {
                    drawArc(
                        color = accent.copy(alpha = 0.22f),
                        startAngle = 180f,
                        sweepAngle = 180f * animatedFraction,
                        useCenter = false,
                        topLeft = topLeft,
                        size = diameter,
                        style = Stroke(width = stroke * 1.9f, cap = StrokeCap.Round),
                    )
                    drawArc(
                        brush = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.7f), accent)),
                        startAngle = 180f,
                        sweepAngle = 180f * animatedFraction,
                        useCenter = false,
                        topLeft = topLeft,
                        size = diameter,
                        style = arc,
                    )
                }
                listOf(0.0, 10.0, 100.0, 1000.0).forEach { tick ->
                    val angle = Math.PI * (1 + gaugeFraction(tick))
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(
                        track.copy(alpha = 0.65f),
                        center + direction * (radius - stroke * 1.8f),
                        center + direction * (radius - stroke * 1.0f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        Row(
            Modifier.widthIn(max = 320.dp).fillMaxWidth().padding(horizontal = UiSpacing.Small),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0", style = MaterialTheme.typography.labelSmall.tabularNumbers(), color = track)
            Text("10M", style = MaterialTheme.typography.labelSmall.tabularNumbers(), color = track)
            Text("100M", style = MaterialTheme.typography.labelSmall.tabularNumbers(), color = track)
            Text("1G", style = MaterialTheme.typography.labelSmall.tabularNumbers(), color = track)
        }
        Text(
            readout,
            style = MaterialTheme.typography.headlineMedium.tabularNumbers(),
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Live dual-curve area sparkline for Download (Cyan) and Upload (Magenta) speed samples. */
@Composable
fun SpeedTestSparklineGraph(
    downloadSamples: List<Float>,
    uploadSamples: List<Float>,
    modifier: Modifier = Modifier,
) {
    if (downloadSamples.size < 2 && uploadSamples.size < 2) return
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val maxVal = maxOf(
        downloadSamples.maxOrNull() ?: 1f,
        uploadSamples.maxOrNull() ?: 1f,
        1f,
    )
    val sparklineDescription = stringResource(
        I18nR.string.netui_a_sparkline_desc,
        String.format(Locale.getDefault(), "%.1f", downloadSamples.maxOrNull() ?: 0f),
        String.format(Locale.getDefault(), "%.1f", uploadSamples.maxOrNull() ?: 0f),
    )
    Canvas(
        modifier = modifier.fillMaxWidth().height(92.dp)
            .semantics { contentDescription = sparklineDescription }
    ) {
        val w = size.width
        val h = size.height
        for (i in 1..2) {
            val y = h * (i / 3f)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }
        fun drawSeries(samples: List<Float>, color: Color) {
            if (samples.size < 2) return
            val stepX = w / (samples.size - 1).coerceAtLeast(1)
            val linePath = Path()
            val fillPath = Path()
            samples.forEachIndexed { idx, value ->
                val x = idx * stepX
                val y = h - ((value / maxVal).coerceIn(0f, 1f) * (h - 8.dp.toPx())) - 4.dp.toPx()
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.close()
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)),
            )
            drawPath(
                path = linePath,
                color = color,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        drawSeries(downloadSamples, TelosCyber.NeonCyan)
        drawSeries(uploadSamples, TelosCyber.NeonMagenta)
    }
}

private fun gaugeFraction(mbps: Double): Float =
    (log10(1 + mbps.coerceIn(0.0, 1000.0)) / log10(1001.0)).toFloat()
