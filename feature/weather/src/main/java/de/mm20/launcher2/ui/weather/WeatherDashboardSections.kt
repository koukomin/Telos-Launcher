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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.mm20.launcher2.ui.component.virtualAppPopup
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
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
            BoxWithConstraints(Modifier.padding(vertical = 12.dp)) {
                val columns = (maxWidth.value / (99 * LocalDensity.current.fontScale)).toInt().coerceIn(1, 3)
                val rows = remember(metrics, columns) { metrics.chunked(columns) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { metric ->
                                Column(Modifier.weight(1f).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(painterResource(metric.icon), null, tint = MaterialTheme.colorScheme.onSurface)
                                    Text(stringResource(metric.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(metric.value, style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Light)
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
private fun AirRanges(
    air: DashboardAirQuality,
    label: String,
    select: (de.mm20.launcher2.weather.openmeteo.DailyAir) -> ClosedFloatingPointRange<Double>?,
) {
    val ranges = air.daily.mapNotNull(select)
    val maximum = ranges.maxOfOrNull { it.endInclusive }?.coerceAtLeast(1.0) ?: return
    val locale = LocalConfiguration.current.locales[0]
    val weekday = remember(locale) { DateTimeFormatter.ofPattern("EEE", locale) }
    val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }
    val ink = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        air.daily.forEach { day ->
            val range = select(day)
            Column(Modifier.widthIn(min = 56.dp).padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val high = range?.endInclusive ?: 0.0
                val low = range?.start ?: 0.0
                Spacer(Modifier.height((90 * (1 - high / maximum)).dp))
                Text(if (range == null) "—" else number.format(high), style = MaterialTheme.typography.bodyMedium)
                if (range != null) {
                    Canvas(Modifier.size(5.dp, (90 * (high - low) / maximum + 5).dp)) {
                        drawLine(ink, Offset(center.x, size.width / 2), Offset(center.x, size.height - size.width / 2),
                            size.width, cap = StrokeCap.Round)
                    }
                    Text(number.format(low), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height((90 * low / maximum).dp))
                Text(weekday.format(day.date), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Text(label, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun AirDetails(air: DashboardAirQuality, onClose: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = virtualAppPopup()) {
            Column(Modifier.systemBarsPadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(I18nR.string.weather_section_aqi), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onClose) { Text(stringResource(I18nR.string.hc_close)) }
                }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    WeatherSection(I18nR.string.weather_section_details) {
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                                val current = air.pollutants
                                listOf("PM2.5" to current.fine, "PM10" to current.coarse, "O₃" to current.ozone).forEach { (name, value) ->
                                    Column(Modifier.widthIn(min = 106.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(value?.let { number.format(it) } ?: "—", style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Light)
                                        Text("μg/m³", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    if (air.daily.any { it.fine != null || it.coarse != null || it.ozone != null }) {
                        WeatherSection(I18nR.string.weather_dashboard_daily) {
                            AirRanges(air, "PM2.5 (μg/m³)") { it.fine }
                            AirRanges(air, "PM10 (μg/m³)") { it.coarse }
                            AirRanges(air, "O₃ (μg/m³)") { it.ozone }
                        }
                    }
                    Text("CAMS · Open-Meteo", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun AirQualitySection(air: DashboardAirQuality) {
    val hasDetails = air.pollutants.run { fine != null || coarse != null || ozone != null } ||
        air.daily.any { it.fine != null || it.coarse != null || it.ozone != null }
    var details by rememberSaveable { mutableStateOf(false) }
    if (hasDetails && details) AirDetails(air) { details = false }
    if (air.usIndex != null || hasDetails || air.daily.any { it.index != null }) {
        WeatherSection(I18nR.string.weather_section_aqi) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                air.usIndex?.let { index ->
                    Text(stringResource(I18nR.string.weather_dashboard_us_aqi, index), Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
                }
                if (hasDetails) TextButton(onClick = { details = true }) {
                    Text(stringResource(I18nR.string.weather_section_details) + " ›")
                }
            }
            AirRanges(air, "US AQI") { it.index }
            air.usIndex?.let { index ->
                val marker = MaterialTheme.colorScheme.onSurface
                val colors = listOf(0xff14c7a0, 0xffffd54f, 0xffff984c, 0xffef5350, 0xffad71da, 0xff9b2845)
                Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                    val stops = listOf(0, 50, 100, 150, 200, 300, 500)
                    stops.zipWithNext().forEachIndexed { i, (a, b) ->
                        drawLine(Color(colors[i]), Offset(size.width * a / 500, center.y),
                            Offset(size.width * b / 500, center.y), 5.dp.toPx())
                    }
                    drawCircle(marker, 5.dp.toPx(), Offset(size.width * index.coerceIn(0, 500) / 500, center.y))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0")
                    Text("500")
                }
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
