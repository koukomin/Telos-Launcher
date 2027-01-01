package de.mm20.launcher2.ui.component.weather

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import de.mm20.launcher2.ui.component.rememberReducedMotion
import de.mm20.launcher2.weather.Forecast
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class WeatherAtmosphereKind {
    Rain, Storm, Snow, Hail, Sun, Moon, Fog, Cold, Heat, Wind, Overcast,
}

fun weatherAtmosphereKind(icon: Int?, night: Boolean, condition: String = ""): WeatherAtmosphereKind {
    val c = condition.lowercase()
    return when (icon) {
        Forecast.THUNDER, Forecast.THUNDERSTORM -> WeatherAtmosphereKind.Storm
        Forecast.HAIL -> WeatherAtmosphereKind.Hail
        Forecast.SNOW, Forecast.SLEET -> WeatherAtmosphereKind.Snow
        Forecast.HEAVY_RAIN, Forecast.RAIN, Forecast.LIGHT_RAIN -> WeatherAtmosphereKind.Rain
        Forecast.FOG, Forecast.HAZE -> WeatherAtmosphereKind.Fog
        Forecast.EXTREME_COLD -> WeatherAtmosphereKind.Cold
        Forecast.EXTREME_HEAT -> WeatherAtmosphereKind.Heat
        Forecast.WIND -> WeatherAtmosphereKind.Wind
        Forecast.OVERCAST, Forecast.PARTLY_CLOUDY -> WeatherAtmosphereKind.Overcast
        Forecast.CLEAR -> if (night) WeatherAtmosphereKind.Moon else WeatherAtmosphereKind.Sun
        else -> when {
            "thunder" in c || "καταιγ" in c -> WeatherAtmosphereKind.Storm
            "hail" in c || "χαλάζ" in c -> WeatherAtmosphereKind.Hail
            "snow" in c || "χιόν" in c -> WeatherAtmosphereKind.Snow
            "rain" in c || "βροχ" in c -> WeatherAtmosphereKind.Rain
            "fog" in c || "ομίχλ" in c -> WeatherAtmosphereKind.Fog
            "wind" in c || "άνεμ" in c -> WeatherAtmosphereKind.Wind
            night -> WeatherAtmosphereKind.Moon
            else -> WeatherAtmosphereKind.Sun
        }
    }
}

/**
 * Code-only atmosphere (no video/assets). Bounded particles, one looping clock.
 */
@Composable
fun TelosWeatherParticles(
    condition: String,
    modifier: Modifier = Modifier,
    particleColor: Color = Color(0xFF00F2FE),
    icon: Int? = null,
    night: Boolean = false,
) {
    TelosWeatherAtmosphere(
        kind = weatherAtmosphereKind(icon, night, condition),
        modifier = modifier,
        accent = particleColor,
    )
}

@Composable
fun TelosWeatherAtmosphere(
    kind: WeatherAtmosphereKind,
    modifier: Modifier = Modifier,
    accent: Color = Color(0xFF00F2FE),
) {
    val count = when (kind) {
        WeatherAtmosphereKind.Rain, WeatherAtmosphereKind.Storm -> 70
        WeatherAtmosphereKind.Snow -> 55
        WeatherAtmosphereKind.Hail -> 45
        WeatherAtmosphereKind.Sun, WeatherAtmosphereKind.Moon -> 20
        WeatherAtmosphereKind.Fog, WeatherAtmosphereKind.Overcast -> 18
        WeatherAtmosphereKind.Cold -> 35
        WeatherAtmosphereKind.Heat, WeatherAtmosphereKind.Wind -> 25
    }
    val seeds = remember(kind, count) {
        List(count) {
            floatArrayOf(Random.nextFloat(), Random.nextFloat(), 0.4f + Random.nextFloat(), Random.nextFloat())
        }
    }
    val period = when (kind) {
        WeatherAtmosphereKind.Rain, WeatherAtmosphereKind.Storm, WeatherAtmosphereKind.Hail -> 900
        WeatherAtmosphereKind.Snow, WeatherAtmosphereKind.Cold -> 4200
        WeatherAtmosphereKind.Heat, WeatherAtmosphereKind.Fog -> 5000
        else -> 2800
    }
    val reducedMotion = rememberReducedMotion()
    val transition = rememberInfiniteTransition(label = "wxAtm")
    val tRaw by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart),
        label = "wxT",
    )
    val flashRaw by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart),
        label = "wxFlash",
    )

    // Static atmosphere frame when the system asks for reduced motion.
    val t = if (reducedMotion) 0.35f else tRaw
    val flash = if (reducedMotion) 0f else flashRaw
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        when (kind) {
            WeatherAtmosphereKind.Rain -> drawRain(seeds, t, w, h, heavy = false)
            WeatherAtmosphereKind.Storm -> {
                drawRain(seeds, t, w, h, heavy = true)
                val bolt = flash % 1f
                if (bolt in 0.08f..0.14f || bolt in 0.16f..0.19f) {
                    drawRect(Color.White.copy(alpha = if (bolt < 0.14f) 0.55f else 0.30f))
                }
            }
            WeatherAtmosphereKind.Snow -> drawSnow(seeds, t, w, h)
            WeatherAtmosphereKind.Hail -> drawHail(seeds, t, w, h)
            WeatherAtmosphereKind.Sun -> drawSun(seeds, t, w, h)
            WeatherAtmosphereKind.Moon -> drawMoon(seeds, t, w, h)
            WeatherAtmosphereKind.Fog, WeatherAtmosphereKind.Overcast -> drawFog(seeds, t, w, h)
            WeatherAtmosphereKind.Cold -> {
                drawSnow(seeds, t, w, h)
                drawRect(Color(0xFF90CAF9).copy(alpha = 0.15f))
            }
            WeatherAtmosphereKind.Heat -> drawHeat(seeds, t, w, h)
            WeatherAtmosphereKind.Wind -> drawWind(seeds, t, w, h, accent)
        }
    }
}

private fun DrawScope.drawRain(seeds: List<FloatArray>, t: Float, w: Float, h: Float, heavy: Boolean) {
    val len = if (heavy) 35f else 22f
    val wind = if (heavy) 12f else 7f
    for (s in seeds) {
        val y = ((s[1] + t * (1.4f + s[2])) % 1f) * h
        val x = ((s[0] + t * 0.08f) % 1f) * w
        drawLine(
            color = Color(0xFFB3E5FC).copy(alpha = 0.65f + s[3] * 0.35f),
            start = Offset(x, y),
            end = Offset(x - wind, y + len),
            strokeWidth = if (heavy) 3.5f else 2.2f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawSnow(seeds: List<FloatArray>, t: Float, w: Float, h: Float) {
    for (s in seeds) {
        val y = ((s[1] + t * (0.35f + s[2] * 0.25f)) % 1f) * h
        val x = ((s[0] + sin((t * 2f * PI + s[3] * 6).toDouble()).toFloat() * 0.04f) % 1f + 1f) % 1f * w
        drawCircle(Color.White.copy(alpha = 0.75f + s[3] * 0.25f), radius = 3.5f + s[2] * 4.5f, center = Offset(x, y))
    }
}

private fun DrawScope.drawHail(seeds: List<FloatArray>, t: Float, w: Float, h: Float) {
    for (s in seeds) {
        val y = ((s[1] + t * (1.8f + s[2])) % 1f) * h
        val x = ((s[0] + t * 0.12f) % 1f) * w
        drawCircle(Color.White.copy(alpha = 0.95f), radius = 3.5f + s[2] * 3.5f, center = Offset(x, y))
    }
}

private fun DrawScope.drawSun(seeds: List<FloatArray>, t: Float, w: Float, h: Float) {
    val cx = w * 0.82f
    val cy = h * 0.12f
    drawCircle(
        brush = Brush.radialGradient(listOf(Color(0x44FFD54F), Color.Transparent), center = Offset(cx, cy), radius = w * 0.45f),
        radius = w * 0.45f,
        center = Offset(cx, cy),
    )
    for (s in seeds) {
        val ang = (t + s[0]) * 2f * PI.toFloat()
        val r = 18f + s[2] * 28f
        drawCircle(Color(0xFFFFE082).copy(alpha = 0.12f + s[3] * 0.12f), radius = 3f + s[2] * 4f, center = Offset(cx + cos(ang) * r * 4f, cy + sin(ang) * r * 2f))
    }
}

private fun DrawScope.drawMoon(seeds: List<FloatArray>, t: Float, w: Float, h: Float) {
    drawRect(Color(0xFF0D1B2A).copy(alpha = 0.18f))
    for (s in seeds) {
        val twinkle = 0.15f + 0.35f * (0.5f + 0.5f * sin((t * 6f + s[0] * 12f) * PI.toFloat()))
        drawCircle(Color.White.copy(alpha = twinkle), radius = 1.2f + s[2], center = Offset(s[0] * w, s[1] * h * 0.55f))
    }
}

private fun DrawScope.drawFog(seeds: List<FloatArray>, t: Float, w: Float, h: Float) {
    for (s in seeds) {
        val x = ((s[0] + t * 0.06f * s[2]) % 1f) * w
        drawCircle(Color.White.copy(alpha = 0.06f + s[3] * 0.05f), radius = w * (0.18f + s[2] * 0.12f), center = Offset(x, h * (0.25f + s[1] * 0.5f)))
    }
}

private fun DrawScope.drawHeat(seeds: List<FloatArray>, t: Float, w: Float, h: Float) {
    drawRect(Color(0xFFFF8A65).copy(alpha = 0.07f))
    for (s in seeds) {
        val y = ((s[1] - t * 0.2f) % 1f + 1f) % 1f * h
        val x = s[0] * w + sin((t * 4f + s[3]) * PI.toFloat()) * 8f
        drawCircle(Color(0xFFFFCC80).copy(alpha = 0.1f), radius = 10f + s[2] * 16f, center = Offset(x, y))
    }
}

private fun DrawScope.drawWind(seeds: List<FloatArray>, t: Float, w: Float, h: Float, accent: Color) {
    for (s in seeds) {
        val x = ((s[0] + t * (0.7f + s[2] * 0.4f)) % 1f) * w
        val y = s[1] * h
        drawLine(accent.copy(alpha = 0.12f + s[3] * 0.12f), Offset(x, y), Offset(x + 28f, y - 2f), strokeWidth = 1.2f, cap = StrokeCap.Round)
    }
}
