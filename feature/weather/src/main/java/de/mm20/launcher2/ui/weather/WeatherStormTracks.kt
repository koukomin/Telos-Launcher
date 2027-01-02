package de.mm20.launcher2.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.weather.StormTrackPoint
import de.mm20.launcher2.weather.WeatherStorm
import de.mm20.launcher2.weather.loadWeatherStormTrack
import de.mm20.launcher2.weather.loadWeatherStorms
import de.mm20.launcher2.weather.unwrapTrackLongitudes
import kotlinx.coroutines.CancellationException
import java.text.NumberFormat
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun WeatherStormTracks() {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(stringResource(I18nR.string.weather_storm_tracks)) }
    if (open) StormTrackDialog { open = false }
}

@Composable
private fun StormTrackDialog(onClose: () -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val storms by produceState<Result<List<WeatherStorm>>?>(null) {
        value = loadStormResult { loadWeatherStorms() }
    }
    val active = storms?.getOrNull()
    val selected = active?.firstOrNull { it.id == selectedId }
    TelosDialog(
        onDismissRequest = onClose,
        title = { Text(selected?.name ?: stringResource(I18nR.string.weather_storm_tracks)) },
        text = {
            when {
                storms == null -> CircularProgressIndicator()
                active == null -> Text(stringResource(I18nR.string.weather_no_data))
                active.isEmpty() -> Text(stringResource(I18nR.string.weather_no_active_storms))
                selected != null -> StormTrackDetail(selected)
                else -> LazyColumn(
                    modifier = Modifier.heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(active, key = { it.id }) { storm ->
                        TextButton(
                            onClick = { selectedId = storm.id },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(listOfNotNull(storm.name, storm.classification).joinToString(" · "))
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (selected != null) TextButton(onClick = { selectedId = null }) {
                Text(stringResource(I18nR.string.hc_back))
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(I18nR.string.hc_close)) }
        },
        containerColor = virtualAppPopup(),
    )
}

@Composable
private fun StormTrackDetail(storm: WeatherStorm) {
    val result by produceState<Result<List<StormTrackPoint>>?>(null, storm.id) {
        value = null
        value = loadStormResult { loadWeatherStormTrack(storm) }
    }
    val points = result?.getOrNull()
    when {
        result == null -> CircularProgressIndicator()
        points.isNullOrEmpty() -> Text(stringResource(I18nR.string.weather_no_data))
        else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TrackPlot(points)
            val locale = LocalConfiguration.current.locales[0]
            val formatter = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
            for (point in listOf(points.first(), points.last())) {
                Text("${formatter.format(point.latitude)}°, ${formatter.format(point.longitude)}°")
            }
            Text("NOAA · National Hurricane Center", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TrackPlot(points: List<StormTrackPoint>) {
    val longitudes = remember(points) { unwrapTrackLongitudes(points) }
    val xMin = remember(longitudes) { longitudes.min() }
    val xExtent = remember(longitudes, xMin) { (longitudes.max() - xMin).coerceAtLeast(0.1) }
    val yMax = remember(points) { points.maxOf { it.latitude } }
    val yExtent = remember(points, yMax) { (yMax - points.minOf { it.latitude }).coerceAtLeast(0.1) }
    val routeColor = MaterialTheme.colorScheme.primary
    val border = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val padding = 10.dp.toPx()
        val scale = minOf((size.width - padding * 2) / xExtent, (size.height - padding * 2) / yExtent).coerceAtLeast(0.0)
        val origin = Offset(
            (size.width - xExtent.toFloat() * scale.toFloat()) / 2,
            (size.height - yExtent.toFloat() * scale.toFloat()) / 2,
        )
        fun point(i: Int) = Offset(
            origin.x + ((longitudes[i] - xMin) * scale).toFloat(),
            origin.y + ((yMax - points[i].latitude) * scale).toFloat(),
        )
        drawRect(color = border, style = Stroke(1.dp.toPx()))
        val path = Path().apply {
            moveTo(point(0).x, point(0).y)
            for (index in 1 until points.size) {
                val next = point(index)
                lineTo(next.x, next.y)
            }
        }
        drawPath(path, routeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(routeColor, 4.dp.toPx(), point(0))
        drawCircle(routeColor, 4.dp.toPx(), point(points.lastIndex), style = Stroke(2.dp.toPx()))
    }
}

private suspend fun <T> loadStormResult(load: suspend () -> T): Result<T> = try {
    Result.success(load())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
