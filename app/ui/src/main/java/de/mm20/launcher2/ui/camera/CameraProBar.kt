package de.mm20.launcher2.ui.camera

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private enum class ProControl { ISO, S, WB, MF }

@Composable
internal fun CameraProBar(
    camera: NativeCamera, iso: Float, shutter: Float, focus: Float?, balance: Int,
    onIso: (Float) -> Unit, onShutter: (Float) -> Unit,
    onFocus: (Float?) -> Unit, onBalance: (Int) -> Unit,
) {
    val sensitivity = camera.isoRange ?: return
    val time = camera.exposureRange ?: return
    val low = time.lower / 1_000_000f
    val high = minOf(time.upper / 1_000_000f, 30_000f)
    val maxFocus = camera.maxFocusDiopters
    val presets = remember(camera.awbModes) { balancePresets(camera.awbModes) }
    var selected by remember(camera.cameraId, maxFocus, presets) { mutableStateOf(ProControl.ISO) }
    Surface(shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            when (selected) {
                ProControl.ISO -> Slider(ln(iso.coerceIn(sensitivity.lower.toFloat(), sensitivity.upper.toFloat())),
                    { onIso(sensitivity.clamp(exp(it).roundToInt()).toFloat()) },
                    valueRange = ln(sensitivity.lower.toFloat())..ln(sensitivity.upper.toFloat()))
                ProControl.S -> Slider(ln(shutter.coerceIn(low, high)),
                    { onShutter(exp(it).coerceIn(low, high)) }, valueRange = ln(low)..ln(high))
                ProControl.WB -> CameraBalanceOptions(camera.awbModes, balance, onBalance)
                ProControl.MF -> if (maxFocus > 0f) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(focus == null, { onFocus(null) }, { Text("AF") })
                    Slider((focus ?: 0f).coerceIn(0f, maxFocus), onFocus, Modifier.weight(1f),
                        valueRange = 0f..maxFocus)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                @Composable fun control(key: ProControl, label: String) {
                    FilterChip(selected == key, { selected = key }, { Text(label) })
                }
                control(ProControl.ISO, "ISO ${iso.toInt()}")
                control(ProControl.S, "S ${"%.3f".format(shutter)} ms")
                if (presets.size > 1) control(ProControl.WB, "WB " + presets.firstOrNull { it.first == balance }?.second.orEmpty())
                if (maxFocus > 0f) control(ProControl.MF, "MF " + (focus?.let { "%.2f D".format(it) } ?: "AF"))
            }
        }
    }
}

@Composable
internal fun CameraBalanceOptions(modes: List<Int>, balance: Int, onBalance: (Int) -> Unit) {
    val presets = remember(modes) { balancePresets(modes) }
    if (presets.size < 2) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { (value, label) ->
            FilterChip(balance == value, { onBalance(value) }, { Text(stringResource(I18nR.string.camera_wb, label)) })
        }
    }
}
