package de.mm20.launcher2.ui.fit

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitGpsPane(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by FitGpsControl.state.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf("walk") }
    var error by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (FitGpsControl.precise(context)) error = !FitGpsControl.command(context, FitGpsControl.Start, kind)
        else error = true
    }
    val active = state.track
    fun send(action: String) { error = !FitGpsControl.command(context, action) }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_gps_workout)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (error || state.problem) item {
                    Text(stringResource(if (!FitGpsControl.precise(context)) I18nR.string.fit_gps_permission_hint
                        else I18nR.string.fit_gps_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (active == null) item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("walk" to I18nR.string.fit_exercise_walk, "run" to I18nR.string.fit_exercise_run, "cycle" to I18nR.string.fit_exercise_cycle)
                            .forEach { (id, label) -> FilterChip(kind == id, { kind = id }, { Text(stringResource(label)) }) }
                    }
                    Text(stringResource(I18nR.string.fit_gps_private), style = MaterialTheme.typography.bodySmall)
                } else {
                    item {
                        Text(stringResource(when (active.kind) {
                            "run" -> I18nR.string.fit_exercise_run
                            "cycle" -> I18nR.string.fit_exercise_cycle
                            else -> I18nR.string.fit_exercise_walk
                        }), style = MaterialTheme.typography.titleMedium)
                        when {
                            state.paused -> Text(stringResource(I18nR.string.fit_paused),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            active.points.isEmpty() -> Text(stringResource(I18nR.string.fit_gps_searching),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        FitRouteReadout(active)
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(enabled = !state.saving, onClick = { send(if (state.paused) FitGpsControl.Resume else FitGpsControl.Pause) }) {
                                Text(stringResource(if (state.paused) I18nR.string.login_flow_continue else I18nR.string.music_widget_pause))
                            }
                            TextButton(enabled = !state.paused && !state.saving, onClick = { send(FitGpsControl.Lap) }) {
                                Text(stringResource(I18nR.string.clock_lap))
                            }
                            TextButton(enabled = !state.saving, onClick = { confirm = true }) { Text(stringResource(I18nR.string.hc_delete)) }
                        }
                    }
                    if (state.saving) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
            }
        },
        confirmButton = {
            Button(enabled = !state.saving, onClick = {
                if (active != null && (active.metres < 20 || active.elapsedSeconds < 30)) confirmFinish = true
                else if (active != null) send(FitGpsControl.Finish)
                else if (FitGpsControl.precise(context)) error = !FitGpsControl.command(context, FitGpsControl.Start, kind)
                else permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }) { Text(stringResource(if (active == null) I18nR.string.clock_start else I18nR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
    if (confirm) TelosDialog(
        onDismissRequest = { confirm = false }, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.hc_delete) + " · " + stringResource(I18nR.string.fit_gps_workout)) },
        text = { Text(stringResource(I18nR.string.fit_gps_discard_body)) },
        confirmButton = { TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            onClick = { confirm = false; send(FitGpsControl.Discard) }) { Text(stringResource(I18nR.string.hc_delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
    if (confirmFinish) TelosDialog(
        onDismissRequest = { confirmFinish = false }, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_gps_finish_early_title)) },
        text = { Text(stringResource(I18nR.string.fit_gps_finish_early_body)) },
        confirmButton = { TextButton(enabled = !state.saving,
            onClick = { confirmFinish = false; send(FitGpsControl.Finish) }) {
            Text(stringResource(I18nR.string.save)) } },
        dismissButton = { TextButton(onClick = { confirmFinish = false }) {
            Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

@Composable
internal fun FitRouteReadout(track: FitGpsTrack) {
    FitSummaryValue(I18nR.string.fit_active_time, FitGpsMath.displayTime(track.elapsedSeconds))
    FitSummaryValue(I18nR.string.fit_distance, track.metres.takeIf { it > 0 && it.isFinite() }?.let { fitDistanceLabel(it) })
    if (track.kind == "cycle") {
        FitSummaryValue(I18nR.string.fit_speed, FitGpsMath.speedKmh(track.elapsedSeconds, track.metres)
            ?.let { FitServing.display(kotlin.math.round(it * 10) / 10) + " km/h" })
    } else {
        FitSummaryValue(I18nR.string.fit_pace, FitGpsMath.pace(track.elapsedSeconds, track.metres)
            ?.let { FitGpsMath.displayTime(it) + " / km" })
    }
    if (track.points.isNotEmpty()) {
        val origin = track.points.first()
        val map = remember(track.points) {
            val factor = cos(origin.latitude * Math.PI / 180).coerceAtLeast(0.05)
            track.points.map { p ->
                val dx = ((p.longitude - origin.longitude + 540) % 360 - 180) * factor
                Offset(dx.toFloat(), (origin.latitude - p.latitude).toFloat()) to p.beginsSegment
            }
        }
        val accent = MaterialTheme.colorScheme.primary
        val routeLabel = stringResource(I18nR.string.fit_route_map_desc)
        Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = routeLabel }) {
            val minX = map.minOf { it.first.x }
            val minY = map.minOf { it.first.y }
            val w = abs(map.maxOf { it.first.x } - minX)
            val h = abs(map.maxOf { it.first.y } - minY)
            val f = minOf(size.width * .88f / max(w, 0.00001f), size.height * .88f / max(h, 0.00001f))
            val offset = Offset((size.width - w * f) / 2, (size.height - h * f) / 2)
            fun pos(p: Offset) = (p - Offset(minX, minY)) * f + offset
            map.zipWithNext().forEach { (a, b) ->
                if (!b.second) drawLine(accent, pos(a.first), pos(b.first), 3.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(accent, 4.dp.toPx(), pos(map.first().first))
            // Hollow end marker: start and finish must differ by shape, not colour alone.
            drawCircle(accent, 5.dp.toPx(), pos(map.last().first), style = Stroke(2.dp.toPx()))
        }
    }
    track.laps.takeLast(10).forEachIndexed { index, lap ->
        val number = track.laps.size.coerceAtMost(10)
        val prev = track.laps.getOrNull(track.laps.size - number + index - 1)
        Text("${stringResource(I18nR.string.clock_lap)} ${track.laps.size - number + index + 1} · " +
            FitGpsMath.displayTime(lap.atSeconds - (prev?.atSeconds ?: 0)) + " · " +
            fitDistanceLabel((lap.atMetres - (prev?.atMetres ?: 0.0)).coerceAtLeast(0.0)))
    }
}

/** Metres below 1 km, otherwise km to two decimals (locale decimal separator). */
internal fun fitDistanceLabel(metres: Double): String {
    val safe = if (metres.isFinite()) metres.coerceAtLeast(0.0) else 0.0
    return if (safe < 1000) "${kotlin.math.round(safe).toLong()} m"
    else java.text.NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2; isGroupingUsed = false
    }.format(safe / 1000) + " km"
}
