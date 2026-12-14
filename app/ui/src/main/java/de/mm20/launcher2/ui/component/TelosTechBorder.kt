package de.mm20.launcher2.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import kotlin.math.min

enum class TelosTechBorderEffect {
    Sweep,
    Pulse,
    Chase,
    Solid,
    Off,
    ;

    companion object {
        fun fromPref(value: String?): TelosTechBorderEffect =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: Sweep
    }
}

val LocalTelosTechBorderEffect = compositionLocalOf { TelosTechBorderEffect.Sweep }

private val NeonStops = listOf(
    Color(0xFF00F0FF),
    Color(0xFFFF007F),
    Color(0xFF00E676),
    Color(0xFFFF9100),
    Color(0xFF00F0FF),
)

/**
 * Cyber-Tech card: neon border over an opaque/glass fill. Border motion follows
 * [LocalTelosTechBorderEffect] (default orbiting sweep around the perimeter).
 */
fun Modifier.telosTechCard(
    borderColor: Color = Color(0xFF00F0FF),
    shape: Shape = RoundedCornerShape(18.dp),
    borderWidth: Dp = 1.2.dp,
    alpha: Float = 0.85f,
    backgroundColor: Color = Color(0xFF0D0E15).copy(alpha = 0.92f),
    iridescent: Boolean = true,
): Modifier = composed {
    val effect = if (iridescent) LocalTelosTechBorderEffect.current else TelosTechBorderEffect.Solid
    val infiniteTransition = rememberInfiniteTransition(label = "techBorder")
    val angle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (effect == TelosTechBorderEffect.Pulse) 2200 else 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "borderAngle",
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "borderPulse",
    )

    val brush = when (effect) {
        TelosTechBorderEffect.Off -> SolidColor(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        TelosTechBorderEffect.Solid -> SolidColor(borderColor.copy(alpha = alpha))
        TelosTechBorderEffect.Pulse -> SolidColor(borderColor.copy(alpha = alpha * pulse))
        TelosTechBorderEffect.Chase,
        TelosTechBorderEffect.Sweep -> null
    }

    val clipped = this.clip(shape).background(backgroundColor)
    if (brush != null) {
        clipped.border(borderWidth, brush, shape)
    } else {
        clipped.drawWithContent {
            drawContent()
            val stroke = Stroke(width = borderWidth.toPx())
            val center = Offset(size.width / 2f, size.height / 2f)
            val colors = if (effect == TelosTechBorderEffect.Chase) {
                listOf(
                    Color.Transparent,
                    borderColor.copy(alpha = alpha),
                    TelosCyber.NeonMagenta.copy(alpha = alpha),
                    Color.Transparent,
                    borderColor.copy(alpha = alpha),
                    Color.Transparent,
                )
            } else {
                NeonStops.map { it.copy(alpha = alpha) }
            }
            rotate(angle, center) {
                drawRoundRect(
                    brush = Brush.sweepGradient(colors, center),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                        min(size.minDimension * 0.22f, 36f),
                    ),
                    style = stroke,
                )
            }
        }
    }
}

/**
 * Morphe-style Capsule/Pill Chip component for tabs, modes, and action buttons.
 */
@Composable
fun TelosTechPill(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    accentColor: Color = Color(0xFF00E676),
    compact: Boolean = false,
    solidSelected: Boolean = false,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerLow
    val bg = when {
        isSelected && solidSelected -> accentColor
        isSelected -> accentColor.copy(alpha = 0.22f).compositeOver(container)
        else -> container
    }
    val borderCol = if (isSelected) accentColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val textCol = if (isSelected) {
        if (solidSelected) {
            if (accentColor.luminance() > 0.4f) Color.Black else Color.White
        } else if (accentColor.luminance() > 0.5f) MaterialTheme.colorScheme.onSurface else accentColor
    } else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .border(1.2.dp, borderCol, CircleShape)
            .clickable { onClick() },
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 4.dp else 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = textCol
                )
            }
            Text(
                text = text,
                modifier = if (compact) Modifier.weight(1f) else Modifier,
                textAlign = if (compact) androidx.compose.ui.text.style.TextAlign.Center else null,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = textCol,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Morphe-style Telemetry Card with title, metric value, and mini sparkline bars.
 */
@Composable
fun TelosTelemetryCard(
    title: String,
    value: String,
    bars: List<Float>, // Values 0.0f to 1.0f
    modifier: Modifier = Modifier,
    accentColor: Color = Color(0xFF00E676)
) {
    Column(
        modifier = modifier
            .telosTechCard(
                borderColor = accentColor,
                shape = RoundedCornerShape(16.dp),
                backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(Modifier.height(8.dp))

        // Mini Sparkline Bar Chart
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            bars.take(16).forEach { barValue ->
                val clamped = barValue.coerceIn(0.1f, 1.0f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(clamped)
                        .clip(RoundedCornerShape(1.dp))
                        .background(accentColor.copy(alpha = 0.35f + clamped * 0.65f))
                )
            }
        }
    }
}
