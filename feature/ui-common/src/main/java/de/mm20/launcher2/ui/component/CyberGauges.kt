package de.mm20.launcher2.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CyberRadialGauge(
    title: String,
    value: Float, // 0.0f .. 1.0f
    valueText: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    primaryColor: Color? = null,
    accentColor: Color? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val plate = TelosSurfaceTokens.cardOpaque()
    val primary = readableTechTextColor(plate, primaryColor ?: telosAccentFor(0), colors.onSurface)
    val accent = readableTechTextColor(plate, accentColor ?: telosAccentFor(2), colors.onSurface)
    val valueColor = readableTechTextColor(plate, colors.onSurface)
    val subtitleColor = readableTechTextColor(plate, colors.onSurfaceVariant, valueColor)
    val trackColor = colors.onSurface.copy(alpha = 0.12f)
    val animatedProgress by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 600),
        label = "gauge_progress",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(shape)
            .background(plate)
            .border(1.dp, Brush.horizontalGradient(listOf(primary.copy(alpha = 0.5f), accent.copy(alpha = 0.5f))), shape)
            .padding(16.dp)
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = primary,
            letterSpacing = 1.5.sp,
            fontFamily = FontFamily.Monospace,
        )

        Spacer(Modifier.height(12.dp))

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
            Canvas(modifier = Modifier.size(size)) {
                val strokeWidth = 10.dp.toPx()
                val arcSize = Size(size.toPx() - strokeWidth, size.toPx() - strokeWidth)
                val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)

                // Background track arc (240 degrees)
                drawArc(
                    color = trackColor,
                    startAngle = 150f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )

                // Animated Neon progress arc
                val sweepAngle = 240f * animatedProgress
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to primary,
                        0.5f to accent,
                        1.0f to primary,
                    ),
                    startAngle = 150f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = valueText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = valueColor,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = subtitleColor,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
fun CyberWaveformChart(
    downloadKb: Long,
    uploadKb: Long,
    history: List<Pair<Long, Long>>, // (dl, ul) history
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val plate = TelosSurfaceTokens.cardOpaque()
    val downloadColor = readableTechTextColor(plate, telosAccentFor(0), colors.onSurface)
    val uploadColor = readableTechTextColor(plate, telosAccentFor(2), colors.onSurface)
    val valueColor = readableTechTextColor(plate, colors.onSurface)
    val gridColor = colors.onSurface.copy(alpha = 0.12f)
    val pulse = rememberInfiniteTransition(label = "wave")
    val scan by pulse.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "scan",
    )
    val glow by pulse.animateFloat(
        0.25f, 0.7f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(plate)
            .border(1.dp, Brush.horizontalGradient(listOf(downloadColor.copy(alpha = 0.5f), uploadColor.copy(alpha = 0.5f))), shape)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(I18nR.string.net_waveform_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = downloadColor,
                    letterSpacing = 1.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = stringResource(
                        I18nR.string.net_waveform_rates,
                        "$downloadKb KB/s",
                        "$uploadKb KB/s",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
        ) {
            val width = size.width
            val height = size.height

            for (i in 1..3) {
                val y = height * (i / 4f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            if (history.size >= 2) {
                val maxVal = history.flatMap { listOf(it.first, it.second) }.maxOrNull()?.coerceAtLeast(100L) ?: 100L
                val stepX = width / (history.size - 1)

                val dlPath = androidx.compose.ui.graphics.Path()
                val ulPath = androidx.compose.ui.graphics.Path()
                val dlFill = androidx.compose.ui.graphics.Path()
                val ulFill = androidx.compose.ui.graphics.Path()
                dlFill.moveTo(0f, height)
                ulFill.moveTo(0f, height)

                history.forEachIndexed { index, (dl, ul) ->
                    val x = index * stepX
                    val yDl = height - (dl.toFloat() / maxVal * height).coerceIn(2f, height)
                    val yUl = height - (ul.toFloat() / maxVal * height).coerceIn(2f, height)

                    if (index == 0) {
                        dlPath.moveTo(x, yDl)
                        ulPath.moveTo(x, yUl)
                    } else {
                        dlPath.lineTo(x, yDl)
                        ulPath.lineTo(x, yUl)
                    }
                    dlFill.lineTo(x, yDl)
                    ulFill.lineTo(x, yUl)
                }
                dlFill.lineTo(width, height)
                dlFill.close()
                ulFill.lineTo(width, height)
                ulFill.close()

                drawPath(dlFill, downloadColor.copy(alpha = glow * 0.22f))
                drawPath(ulFill, uploadColor.copy(alpha = glow * 0.18f))
                drawPath(
                    path = dlPath,
                    color = downloadColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                )
                drawPath(
                    path = ulPath,
                    color = uploadColor,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                    ),
                )
            }
            val sx = width * scan
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, downloadColor.copy(alpha = 0.85f), Color.Transparent),
                    startX = sx - 28f,
                    endX = sx + 28f,
                ),
                start = Offset(sx, 0f),
                end = Offset(sx, height),
                strokeWidth = 3.dp.toPx(),
            )
        }
    }
}
