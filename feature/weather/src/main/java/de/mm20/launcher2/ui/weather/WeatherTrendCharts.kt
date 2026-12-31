package de.mm20.launcher2.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.weather.Forecast
import java.text.NumberFormat
import kotlin.math.ceil
import kotlin.math.floor

private const val TREND_WINDOW_MS = 86_400_000L

internal data class WeatherTrendPoint(val timestamp: Long, val value: Double?)

internal fun weatherTrendPoints(forecasts: List<Forecast>, value: (Forecast) -> Double?): List<WeatherTrendPoint> {
    val sorted = forecasts.sortedBy { it.timestamp }
    val start = sorted.firstOrNull()?.timestamp ?: return emptyList()
    return sorted.takeWhile { it.timestamp - start < TREND_WINDOW_MS }
        .map { WeatherTrendPoint(it.timestamp, value(it)?.takeIf(Double::isFinite)) }
}

@Composable
internal fun WeatherTrendCharts(forecasts: List<Forecast>, imperial: Boolean) {
    val timePattern = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }
    val series = remember(forecasts, imperial) {
        listOf(
            Triple(I18nR.string.weather_dashboard_probability, "%",
                weatherTrendPoints(forecasts) { it.precipProbability?.toDouble() }),
            Triple(I18nR.string.dimension_temperature, if (imperial) "°F" else "°C",
                weatherTrendPoints(forecasts) {
                    val celsius = it.temperature - 273.15
                    if (imperial) (celsius * 1.8) + 32 else celsius
                }),
            Triple(I18nR.string.weather_metric_wind, if (imperial) "mph" else "km/h",
                weatherTrendPoints(forecasts) { it.windSpeed?.times(if (imperial) 2.236936 else 3.6) }),
            Triple(I18nR.string.weather_metric_humidity, "%",
                weatherTrendPoints(forecasts) { it.humidity }),
            Triple(I18nR.string.weather_metric_uv, "",
                weatherTrendPoints(forecasts) { it.uvIndex }),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        series.forEach seriesLoop@ { (title, unit, points) ->
            val values = points.mapNotNull { it.value }
            if (values.isEmpty()) return@seriesLoop
            val minimum = if (title == I18nR.string.dimension_temperature) floor(values.min()) else 0.0
            val maximum = if (unit == "%") 100.0 else ceil(values.max()).coerceAtLeast(minimum + 1.0)
            val color = when (title) {
                I18nR.string.dimension_temperature -> Color(0xFFFFA85E)
                I18nR.string.weather_metric_wind -> Color(0xFF9CD65D)
                I18nR.string.weather_metric_humidity -> Color(0xFF9975F5)
                I18nR.string.weather_metric_uv -> Color(0xFFFFE76B)
                else -> Color(0xFF208CFF)
            }
            val grid = MaterialTheme.colorScheme.outlineVariant
            val bar = title == I18nR.string.weather_metric_wind || title == I18nR.string.weather_metric_uv
            val first = points.first().timestamp
            val description = points.mapNotNull { point ->
                point.value?.let {
                    val time = weatherDate(point.timestamp, "EEE $timePattern")
                    "$time: ${number.format(it)} $unit"
                }
            }.joinToString("; ")
            WeatherSection(title) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.height(128.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        listOf(maximum, (maximum + minimum) / 2, minimum).forEach {
                            Text("${number.format(it)} $unit".trimEnd(), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Canvas(Modifier.weight(1f).height(106.dp).semantics { contentDescription = description }) {
                        for (line in 0..2) {
                            val y = size.height * line / 2
                            drawLine(grid, Offset(0f, y), Offset(size.width, y))
                        }
                        var last: Offset? = null
                        points.forEach { point ->
                            val value = point.value
                            if (value == null) {
                                last = null
                                return@forEach
                            }
                            val x = size.width * ((point.timestamp - first).toFloat() / TREND_WINDOW_MS)
                            val y = size.height * (1 - ((value - minimum) / (maximum - minimum)).coerceIn(0.0, 1.0)).toFloat()
                            val end = Offset(x, y)
                            if (bar) {
                                drawRect(color, end, Size((size.width - x).coerceIn(0f, size.width / 48), size.height - y))
                            } else {
                                last?.let { previous ->
                                    val area = Path().apply {
                                        moveTo(previous.x, size.height)
                                        lineTo(previous.x, previous.y)
                                        lineTo(x, y)
                                        lineTo(x, size.height)
                                        close()
                                    }
                                    drawPath(area, color.copy(alpha = 0.75f))
                                    drawLine(color, previous, end, strokeWidth = 2.dp.toPx())
                                }
                                drawCircle(color, radius = 2.dp.toPx(), center = end)
                            }
                            last = end
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(weatherDate(first, timePattern), style = MaterialTheme.typography.labelMedium)
                    Text(weatherDate(first + TREND_WINDOW_MS, "EEE $timePattern"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
