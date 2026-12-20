package de.mm20.launcher2.ui.weather

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.weather.Forecast
import java.text.NumberFormat
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val TREND_WINDOW_MS = 86_400_000L

internal data class WeatherTrendPoint(val timestamp: Long, val value: Double?)

private fun weatherTrendWindow(forecasts: List<Forecast>): List<Forecast> {
    val sorted = forecasts.sortedBy { it.timestamp }.distinctBy { it.timestamp }
    val start = sorted.firstOrNull()?.timestamp ?: return emptyList()
    return sorted.takeWhile { it.timestamp - start < TREND_WINDOW_MS }
}

internal fun weatherTrendPoints(forecasts: List<Forecast>, value: (Forecast) -> Double?): List<WeatherTrendPoint> =
    weatherTrendWindow(forecasts).map { WeatherTrendPoint(it.timestamp, value(it)?.takeIf(Double::isFinite)) }

internal enum class WeatherTrendMetric(val title: Int, val color: Color, val bars: Boolean = false) {
    Chance(I18nR.string.weather_dashboard_probability, Color(0xFF208CFF)),
    Wind(I18nR.string.weather_metric_wind, Color(0xFF9CD65D), bars = true),
    Humidity(I18nR.string.weather_metric_humidity, Color(0xFF9975F5)),
    Ultraviolet(I18nR.string.weather_metric_uv, Color(0xFFFFE76B), bars = true),
    Temperature(I18nR.string.dimension_temperature, Color(0xFFFFA85E)),
    RainAmount(I18nR.string.weather_forecast_precipitation, Color(0xFF52C6D8), bars = true),
    Pressure(I18nR.string.weather_metric_pressure, Color(0xFFA6CBD3));

    val percent: Boolean get() = this == Chance || this == Humidity

    fun value(forecast: Forecast, imperial: Boolean): Double? = when (this) {
        Chance -> forecast.precipProbability?.toDouble()
        Wind -> forecast.windSpeed?.times(if (imperial) 2.236936 else 3.6)
        Humidity -> forecast.humidity
        Ultraviolet -> forecast.uvIndex
        Temperature -> (forecast.temperature - 273.15).let { if (imperial) it * 1.8 + 32 else it }
        RainAmount -> forecast.precipitation?.let { if (imperial) it / 25.4 else it }
        Pressure -> forecast.pressure
    }

    fun unit(imperial: Boolean): String = when (this) {
        Wind -> if (imperial) "mph" else "km/h"
        Temperature -> if (imperial) "°F" else "°C"
        RainAmount -> if (imperial) "in/h" else "mm/h"
        Pressure -> "hPa"
        else -> ""
    }

    fun range(values: List<Double>): ClosedFloatingPointRange<Double> {
        if (percent) return 0.0..100.0
        val min = if (this == Temperature || this == Pressure) floor(values.min()) else 0.0
        val max = if (this == Ultraviolet) maxOf(12.0, ceil(values.max())) else ceil(values.max())
        return min..max.coerceAtLeast(min + 1.0)
    }
}

@Composable
internal fun WeatherTrendDialog(
    location: String,
    forecasts: List<Forecast>,
    imperial: Boolean,
    onDismiss: () -> Unit,
    onDetails: (Long) -> Unit,
) {
    val context = LocalContext.current
    val timePattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 } }
    val samples = remember(forecasts) { weatherTrendWindow(forecasts) }
    val series = remember(samples, imperial) {
        WeatherTrendMetric.entries.mapNotNull { metric ->
            val points = samples.map { WeatherTrendPoint(it.timestamp, metric.value(it, imperial)?.takeIf(Double::isFinite)) }
            val values = points.mapNotNull(WeatherTrendPoint::value)
            if (values.isEmpty()) null else TrendSeries(metric, points, metric.range(values))
        }
    }
    var selectedTime by rememberSaveable(location) { mutableStateOf<Long?>(null) }
    val selectedIndex = samples.indexOfFirst { it.timestamp == selectedTime }.coerceAtLeast(0)
    val selected = samples.getOrNull(selectedIndex)
    val chartTitle = stringResource(I18nR.string.weather_forecast_charts)
    val readingTime = selected?.let { weatherDate(it.timestamp, "EEE, d MMM · $timePattern") }.orEmpty()
    fun format(metric: WeatherTrendMetric, value: Double): String {
        if (metric.percent) return percent.format(value / 100.0)
        return "${number.format(value)} ${metric.unit(imperial)}".trimEnd()
    }
    val shareReadings = series.mapNotNull { item ->
        item.points[selectedIndex].value?.let { "${stringResource(item.metric.title)}: ${format(item.metric, it)}" }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = virtualAppPopup()) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back))
                    }
                    Text(chartTitle, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    IconButton(
                        onClick = { shareWeatherReadings(context, chartTitle, location, readingTime, shareReadings) },
                        enabled = shareReadings.isNotEmpty(),
                    ) {
                        Icon(painterResource(BaseR.drawable.share_24px), stringResource(I18nR.string.search_action_share))
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    if (selected == null || series.isEmpty()) {
                        item { Text(stringResource(I18nR.string.weather_no_data)) }
                    } else {
                        item("time") {
                            val hourLabel = stringResource(I18nR.string.weather_section_hourly)
                            Column(Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
                                Text(readingTime, style = MaterialTheme.typography.titleMedium)
                                if (samples.size > 1) {
                                    Slider(
                                        value = selectedIndex.toFloat(),
                                        onValueChange = { selectedTime = samples[it.roundToInt().coerceIn(samples.indices)].timestamp },
                                        valueRange = 0f..samples.lastIndex.toFloat(),
                                        steps = samples.size - 2,
                                        modifier = Modifier.semantics {
                                            contentDescription = hourLabel
                                            stateDescription = readingTime
                                        },
                                    )
                                }
                                TextButton(onClick = { onDetails(selected.timestamp) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(I18nR.string.hc_details))
                                }
                            }
                        }
                        items(series, key = { it.metric.title }) { item ->
                            WeatherTrendChart(item, selectedIndex, timePattern) { format(item.metric, it) }
                        }
                    }
                }
            }
        }
    }
}

private data class TrendSeries(
    val metric: WeatherTrendMetric,
    val points: List<WeatherTrendPoint>,
    val range: ClosedFloatingPointRange<Double>,
)

@Composable
private fun WeatherTrendChart(
    series: TrendSeries,
    selectedIndex: Int,
    timePattern: String,
    format: (Double) -> String,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val marker = MaterialTheme.colorScheme.onSurface
    val (metric, points, range) = series
    val min = range.start
    val max = range.endInclusive
    val first = points.first().timestamp
    val chosen = points[selectedIndex]
    val plotHeight = 120.dp * LocalDensity.current.fontScale.coerceIn(1f, 3f)
    WeatherSection(metric.title) {
        Text(chosen.value?.let(format) ?: "—", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.height(plotHeight), verticalArrangement = Arrangement.SpaceBetween) {
                listOf(max, (max + min) / 2, min).forEach { Text(format(it), style = MaterialTheme.typography.labelSmall) }
            }
            Canvas(Modifier.weight(1f).height(plotHeight - 16.dp)) {
                fun xAt(timestamp: Long) = size.width * ((timestamp - first).toFloat() / TREND_WINDOW_MS)
                fun yAt(value: Double) = size.height * (1 - ((value - min) / (max - min)).coerceIn(0.0, 1.0)).toFloat()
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
                    val x = xAt(point.timestamp)
                    val y = yAt(value)
                    val end = Offset(x, y)
                    if (metric.bars) {
                        drawRect(metric.color, end, Size((size.width - x).coerceIn(0f, size.width / 48), size.height - y))
                    } else {
                        last?.let { prev ->
                            val area = Path().apply {
                                moveTo(prev.x, size.height)
                                lineTo(prev.x, prev.y)
                                lineTo(x, y)
                                lineTo(x, size.height)
                                close()
                            }
                            drawPath(area, metric.color.copy(alpha = 0.65f))
                            drawLine(metric.color, prev, end, strokeWidth = 2.dp.toPx())
                        }
                        drawCircle(metric.color, radius = 2.dp.toPx(), center = end)
                    }
                    last = end
                }
                val x = xAt(chosen.timestamp)
                drawLine(marker.copy(alpha = 0.65f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                chosen.value?.let { drawCircle(marker, radius = 3.dp.toPx(), center = Offset(x, yAt(it))) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(weatherDate(first, timePattern), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Text(
                weatherDate(first + TREND_WINDOW_MS, "EEE $timePattern"),
                Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private fun shareWeatherReadings(context: Context, title: String, location: String, time: String, readings: List<String>) {
    val text = (listOf(location, time) + readings).joinToString("\n")
    if (!ShareActions.shareText(context, text, title)) {
        Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
    }
}
