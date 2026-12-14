package de.mm20.launcher2.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.ui.component.weather.WeatherIcon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val LocalFlatWeatherIcons = compositionLocalOf { false }

/** Original scalable artwork; the provider's condition and day/night flag choose the glyph. */
@Composable
internal fun WeatherArtwork(
    icon: WeatherIcon,
    night: Boolean,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val flat = LocalFlatWeatherIcons.current
    Canvas(if (description == null) modifier else modifier.semantics { contentDescription = description }) {
        val factor = size.minDimension / 100f
        scale(factor, pivot = Offset.Zero) {
            val sun = icon in setOf(WeatherIcon.Clear, WeatherIcon.PartlyCloudy, WeatherIcon.Haze, WeatherIcon.ExtremeHeat)
            val cloud = icon in setOf(WeatherIcon.PartlyCloudy, WeatherIcon.Overcast, WeatherIcon.LightRain, WeatherIcon.Rain, WeatherIcon.HeavyRain, WeatherIcon.Snow, WeatherIcon.Sleet, WeatherIcon.Hail, WeatherIcon.Thunder, WeatherIcon.Thunderstorm, WeatherIcon.Fog)
            val storm = icon in setOf(WeatherIcon.Thunder, WeatherIcon.Thunderstorm, WeatherIcon.HeavyRain)
            val origin = if (cloud) Offset(68f, 30f) else Offset(50f, 45f)
            if (sun) {
                if (night) {
                    val moon = Path().apply {
                        moveTo(origin.x + 7, origin.y - 18); cubicTo(origin.x - 13, origin.y - 17, origin.x - 21, origin.y + 2, origin.x - 9, origin.y + 15)
                        cubicTo(origin.x, origin.y + 24, origin.x + 16, origin.y + 19, origin.x + 20, origin.y + 9)
                        cubicTo(origin.x + 3, origin.y + 12, origin.x - 1, origin.y - 4, origin.x + 7, origin.y - 18); close()
                    }
                    drawPath(moon, Color(0xFFB7C8FF))
                } else {
                    for (i in 0 until 8) {
                        val angle = i * PI / 4
                        val from = Offset(origin.x + cos(angle).toFloat() * 22, origin.y + sin(angle).toFloat() * 22)
                        val to = Offset(origin.x + cos(angle).toFloat() * 29, origin.y + sin(angle).toFloat() * 29)
                        drawLine(Color(0xFFFFB33F), from, to, strokeWidth = 4f, cap = StrokeCap.Round)
                    }
                    if (flat) drawCircle(Color(0xFFFFB33F), 18f, origin)
                    else drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE893), Color(0xFFFFA62B)), origin, 22f), 18f, origin)
                }
            }
            if (cloud) {
                val top = if (storm) Color(0xFF8797B5) else Color(0xFFF2F7FF)
                val bottom = if (storm) Color(0xFF475A7E) else Color(0xFF9FB7D4)
                val brush = if (flat) SolidColor(if (storm) Color(0xFF778AA7) else Color(0xFFA4B8D3))
                else Brush.verticalGradient(listOf(top, bottom), 20f, 72f)
                drawCircle(brush, 19f, Offset(40f, 44f)); drawCircle(brush, 24f, Offset(58f, 40f)); drawCircle(brush, 17f, Offset(76f, 49f))
                drawRoundRect(brush, Offset(21f, 45f), Size(70f, 24f), CornerRadius(12f))
            }
            if (icon in setOf(WeatherIcon.LightRain, WeatherIcon.Rain, WeatherIcon.HeavyRain, WeatherIcon.Sleet, WeatherIcon.Thunderstorm)) {
                val drops = if (icon == WeatherIcon.LightRain) 2 else 3
                repeat(drops) { i ->
                    val x = 35f + i * 16f
                    drawLine(Color(0xFF3188DF), Offset(x, 76f), Offset(x - 4f, 87f), strokeWidth = 4.5f, cap = StrokeCap.Round)
                }
            }
            if (icon == WeatherIcon.Snow || icon == WeatherIcon.Sleet || icon == WeatherIcon.ExtremeCold) {
                val y = if (icon == WeatherIcon.ExtremeCold) 50f else 80f
                listOf(38f, 60f, 78f).forEach { x ->
                    for (i in 0..2) {
                        val angle = i * PI / 3
                        val dx = cos(angle).toFloat() * 6; val dy = sin(angle).toFloat() * 6
                        drawLine(Color(0xFF52A8E9), Offset(x - dx, y - dy), Offset(x + dx, y + dy), 2.5f, cap = StrokeCap.Round)
                    }
                }
            }
            if (icon == WeatherIcon.Hail) listOf(34f, 52f, 70f).forEach { drawCircle(Color(0xFF74B9ED), 3f, Offset(it, 81f)) }
            if (icon == WeatherIcon.Thunder || icon == WeatherIcon.Thunderstorm) {
                val bolt = Path().apply { moveTo(58f, 62f); lineTo(47f, 81f); lineTo(57f, 81f); lineTo(52f, 96f); lineTo(72f, 73f); lineTo(62f, 73f); close() }
                drawPath(bolt, Color(0xFFFFC443))
            }
            if (icon == WeatherIcon.Wind || icon == WeatherIcon.Fog || icon == WeatherIcon.Haze) {
                val y = if (icon == WeatherIcon.Wind) 34f else 79f
                repeat(3) { i -> drawLine(Color(0xFF6E9AB8), Offset(24f + i * 5f, y + i * 9f), Offset(78f - i * 5f, y + i * 9f), 3f, cap = StrokeCap.Round) }
            }
        }
    }
}
