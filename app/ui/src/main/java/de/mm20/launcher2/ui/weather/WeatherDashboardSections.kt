package de.mm20.launcher2.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.weather.WeatherIcon
import de.mm20.launcher2.weather.Forecast
import de.mm20.launcher2.weather.WeatherAlert
import de.mm20.launcher2.weather.titleResource
import de.mm20.launcher2.weather.openmeteo.DashboardAirQuality
import de.mm20.launcher2.weather.openmeteo.DashboardConditions
import de.mm20.launcher2.weather.openmeteo.DashboardPrecipitation
import de.mm20.launcher2.weather.openmeteo.DashboardSky
import java.text.NumberFormat
import java.time.Duration
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

private data class WeatherMetric(val label: Int, val value: String, val icon: Int)

@Composable
internal fun ForecastAlertsSection(alerts: List<WeatherAlert>) {
    val timePattern = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "EEE HH:mm" else "EEE h:mm a"
    WeatherSection(I18nR.string.weather_alert_channel) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                alerts.forEach { alert ->
                    Text(stringResource(alert.type.titleResource), style = MaterialTheme.typography.titleSmall)
                    Text(weatherDate(alert.time, timePattern), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun WeatherMetricsGrid(forecast: Forecast, current: DashboardConditions?, imperial: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    val metrics = remember(forecast, current, imperial, locale) {
        val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
        listOfNotNull(
            current?.feelsLikeCelsius?.let { WeatherMetric(I18nR.string.weather_metric_feels_like, formatTemp(it, imperial), BaseR.drawable.device_thermostat_24px) },
            forecast.humidity?.let { WeatherMetric(I18nR.string.weather_metric_humidity, "${it.roundToInt()}%", BaseR.drawable.humidity_percentage_20px) },
            forecast.uvIndex?.let { WeatherMetric(I18nR.string.weather_metric_uv, number.format(it), BaseR.drawable.light_mode_24px) },
            current?.visibility?.let {
                val distance = if (imperial) "${number.format(it / 1609.344)} mi" else "${number.format(it / 1000.0)} km"
                WeatherMetric(I18nR.string.weather_metric_visibility, distance, BaseR.drawable.visibility_24px)
            },
            current?.dewPointCelsius?.let { WeatherMetric(I18nR.string.weather_dashboard_dew, formatTemp(it, imperial), BaseR.drawable.humidity_percentage_20px) },
            forecast.pressure?.let { WeatherMetric(I18nR.string.weather_metric_pressure, "${it.roundToInt()} hPa", BaseR.drawable.speed_24px) },
        )
    }
    if (metrics.isEmpty()) return
    WeatherSection(I18nR.string.weather_section_details) {
        BoxWithConstraints {
            val columns = (maxWidth.value / (99 * LocalDensity.current.fontScale)).toInt().coerceIn(1, 3)
            val rows = remember(metrics, columns) { metrics.chunked(columns) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { metric ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(painterResource(metric.icon), null, tint = MaterialTheme.colorScheme.primary)
                                    Text(stringResource(metric.label), style = MaterialTheme.typography.labelMedium)
                                    Text(metric.value, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NextHourPrecipitation(readings: List<DashboardPrecipitation>, imperial: Boolean) {
    if (readings.isEmpty()) return
    val time = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    WeatherSection(I18nR.string.weather_section_next_hour) {
        readings.forEach {
            Reading(weatherDate(it.endingAt.toEpochMilli(), time), precipitationAmount(it.millimeters, imperial))
        }
    }
}

@Composable
internal fun precipitationAmount(millimeters: Double, imperial: Boolean): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    return if (imperial) "${formatter.format(millimeters / 25.4)} in" else "${formatter.format(millimeters)} mm"
}

@Composable
internal fun PrecipitationChart(forecasts: List<Forecast>) {
    val samples = remember(forecasts) {
        val start = forecasts.firstOrNull()?.timestamp ?: 0L
        forecasts.takeWhile { it.timestamp - start < MILLIS_PER_DAY }
    }
    if (samples.none { it.precipProbability != null }) return
    val cadence = remember(samples) {
        samples.zipWithNext { a, b -> b.timestamp - a.timestamp }
            .filter { it > 0 }.minOrNull() ?: 3_600_000L
    }
    WeatherSection(I18nR.string.weather_dashboard_probability) {
        val ink = MaterialTheme.colorScheme.primary
        val grid = MaterialTheme.colorScheme.outlineVariant
        val locale = LocalConfiguration.current.locales[0]
        val ticks = remember(locale) {
            NumberFormat.getPercentInstance(locale).let { format ->
                listOf(1.0, 0.5, 0.0).map { format.format(it) }
            }
        }
        val labelHeight = 104.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.height(labelHeight), verticalArrangement = Arrangement.SpaceBetween) {
                ticks.forEach { Text(it, style = MaterialTheme.typography.labelMedium) }
            }
            Canvas(Modifier.weight(1f).height(labelHeight - 18.dp)) {
                for (line in 0..2) {
                    val y = size.height * line / 2
                    drawLine(grid, Offset(0f, y), Offset(size.width, y))
                }
                val first = samples.first().timestamp
                val sampleWidth = size.width * (cadence.toFloat() / MILLIS_PER_DAY)
                samples.forEach { sample ->
                    val probability = sample.precipProbability ?: return@forEach
                    val height = size.height * probability.coerceIn(0, 100) / 100f
                    val x = size.width * ((sample.timestamp - first).toFloat() / MILLIS_PER_DAY)
                    drawRect(
                        ink, topLeft = Offset(x, size.height - height),
                        size = Size((sampleWidth - 1f).coerceIn(0f, (size.width - x).coerceAtLeast(0f)), height),
                    )
                }
            }
        }
        val zoneLabel = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(weatherDate(samples.first().timestamp, zoneLabel), style = MaterialTheme.typography.labelMedium)
            val endLabel = if (zoneLabel == "HH:mm") "EEE HH:mm" else "EEE h:mm a"
            Text(weatherDate(samples.first().timestamp + MILLIS_PER_DAY, endLabel), style = MaterialTheme.typography.labelMedium)
        }
    }
}

private const val MILLIS_PER_DAY = 24 * 60 * 60 * 1000L

@Composable
internal fun AirQualitySection(air: DashboardAirQuality) {
    air.usIndex?.let { index ->
        WeatherSection(I18nR.string.weather_section_aqi) {
            Text(stringResource(I18nR.string.weather_dashboard_us_aqi, index), style = MaterialTheme.typography.headlineMedium)
            LinearProgressIndicator(progress = { index.coerceIn(0, 500) / 500f }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val locale = LocalConfiguration.current.locales[0]
                val limits = remember(locale) {
                    NumberFormat.getIntegerInstance(locale).let { it.format(0) to it.format(500) }
                }
                Text(limits.first)
                Text(limits.second)
            }
            Text("CAMS · Open-Meteo", style = MaterialTheme.typography.labelMedium)
        }
    }
    if (air.pollen.any { it != null }) {
        val names = remember { listOf("Alnus", "Betula", "Poaceae", "Artemisia", "Olea", "Ambrosia") }
        val locale = LocalConfiguration.current.locales[0]
        val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }
        WeatherSection(I18nR.string.weather_dashboard_pollen) {
            names.zip(air.pollen).forEach { (name, count) ->
                if (count != null) {
                    Reading(name, stringResource(I18nR.string.weather_dashboard_pollen_value, number.format(count)))
                }
            }
            Text("CAMS · Open-Meteo", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun SkySection(sky: DashboardSky) {
    val locale = LocalConfiguration.current.locales[0]
    val is24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val clock = remember(locale, is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm z" else "h:mm a z", locale) }
    val date = remember(locale, is24h) { DateTimeFormatter.ofPattern(if (is24h) "d MMM, HH:mm z" else "d MMM, h:mm a z", locale) }
    WeatherSection(I18nR.string.weather_section_astronomy) {
        val rise = sky.sunrise
        val set = sky.sunset
        if (rise != null && set != null && set.isAfter(rise)) {
            val progress = Duration.between(rise, sky.now).seconds.toDouble() / Duration.between(rise, set).seconds
            val track = MaterialTheme.colorScheme.outline
            val sun = MaterialTheme.colorScheme.tertiary
            Canvas(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 14.dp)) {
                val radiusY = size.height - 8.dp.toPx()
                val center = size.width / 2
                drawArc(track, 180f, 180f, false, size = Size(size.width, radiusY * 2), style = Stroke(1.dp.toPx()))
                if (progress in 0.0..1.0) {
                    val angle = PI * (1.0 - progress)
                    drawCircle(sun, 5.dp.toPx(), Offset(center + center * cos(angle).toFloat(), radiusY * (1f - sin(angle).toFloat())))
                }
            }
        }
        Reading(stringResource(I18nR.string.weather_astronomy_sunrise), rise?.format(clock) ?: "—")
        Reading(stringResource(I18nR.string.weather_astronomy_sunset), set?.format(clock) ?: "—")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MoonGlyph(sky.moonIllumination, sky.waxing)
            Text(stringResource(I18nR.string.weather_dashboard_moon_light, (sky.moonIllumination * 100).roundToInt()))
        }
        Reading(stringResource(I18nR.string.weather_dashboard_moonrise), sky.moonrise?.format(clock) ?: "—")
        Reading(stringResource(I18nR.string.weather_dashboard_moonset), sky.moonset?.format(clock) ?: "—")
        Reading(stringResource(I18nR.string.weather_dashboard_full_moon), sky.fullMoon.format(date))
        Reading(stringResource(I18nR.string.weather_dashboard_new_moon), sky.newMoon.format(date))
    }
}

@Composable
private fun MoonGlyph(illumination: Double, waxing: Boolean) {
    val light = MaterialTheme.colorScheme.tertiary
    val dark = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.size(34.dp)) {
        val r = size.minDimension / 2 - 1.dp.toPx()
        drawCircle(dark, r)
        val phase = (illumination.toFloat().coerceIn(0f, 1f) * 2f - 1f) * r
        val direction = if (waxing) 1f else -1f
        val lit = Path().apply {
            moveTo(center.x, center.y - r)
            cubicTo(center.x + direction * r * 1.33f, center.y - r, center.x + direction * r * 1.33f, center.y + r, center.x, center.y + r)
            cubicTo(center.x - direction * phase * 1.33f, center.y + r, center.x - direction * phase * 1.33f, center.y - r, center.x, center.y - r)
            close()
        }
        drawPath(lit, light)
        drawCircle(light, r, style = Stroke(1.dp.toPx()))
    }
}

@Composable
internal fun WindSection(forecast: Forecast, current: DashboardConditions?, imperial: Boolean) {
    val speed = forecast.windSpeed ?: return
    WeatherSection(I18nR.string.weather_forecast_wind) {
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            WeatherArtwork(WeatherIcon.Wind, false, Modifier.size(56.dp))
            Text(formatWind(speed, imperial), style = MaterialTheme.typography.headlineSmall)
        }
        forecast.windDirection?.let { degrees ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(BaseR.drawable.north_20px), null, Modifier.rotate(degrees.toFloat()))
                Text(stringResource(I18nR.string.weather_dashboard_wind_from, degrees.roundToInt() % 360))
            }
        }
        current?.gusts?.let { Reading(stringResource(I18nR.string.weather_dashboard_gusts), formatWind(it, imperial)) }
    }
}

@Composable
private fun Reading(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
