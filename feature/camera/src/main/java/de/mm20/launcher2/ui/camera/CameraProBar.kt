package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.balancePresets

import de.mm20.launcher2.services.camera.NativeCamera

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import de.mm20.launcher2.ui.layout.UiRadius
import de.mm20.launcher2.ui.layout.UiSpacing
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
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
    val sliderColors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White,
        inactiveTrackColor = Color.White.copy(alpha = 0.3f))
    Surface(shape = RoundedCornerShape(UiRadius.Medium), color = Color.Black.copy(alpha = .42f),
        contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Small, vertical = UiSpacing.XSmall)) {
            when (selected) {
                ProControl.ISO -> Slider(ln(iso.coerceIn(sensitivity.lower.toFloat(), sensitivity.upper.toFloat())),
                    { onIso(sensitivity.clamp(exp(it).roundToInt()).toFloat()) },
                    valueRange = ln(sensitivity.lower.toFloat())..ln(sensitivity.upper.toFloat()),
                    colors = sliderColors)
                ProControl.S -> Slider(ln(shutter.coerceIn(low, high)),
                    { onShutter(exp(it).coerceIn(low, high)) }, valueRange = ln(low)..ln(high),
                    colors = sliderColors)
                ProControl.WB -> CameraBalanceOptions(camera.awbModes, balance, onBalance, onDark = true)
                ProControl.MF -> if (maxFocus > 0f) Row(horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                    val automatic = stringResource(I18nR.string.camera_focus_auto)
                    CameraPanelChip(focus == null, { onFocus(null) }, "AF",
                        modifier = Modifier.semantics { contentDescription = automatic })
                    Slider((focus ?: 0f).coerceIn(0f, maxFocus), onFocus, Modifier.weight(1f),
                        valueRange = 0f..maxFocus, colors = sliderColors)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                @Composable fun control(key: ProControl, label: String) {
                    val description = when (key) {
                        ProControl.ISO -> stringResource(I18nR.string.camera_native_iso) + " " + iso.toInt()
                        ProControl.S -> stringResource(I18nR.string.camera_native_shutter) + " " + "%.3f".format(shutter)
                        ProControl.WB -> stringResource(I18nR.string.camera_wb, presets.firstOrNull { it.first == balance }?.second.orEmpty())
                        ProControl.MF -> if (focus == null) stringResource(I18nR.string.camera_focus_auto)
                            else stringResource(I18nR.string.camera_focus_manual) + " " + "%.2f D".format(focus)
                    }
                    CameraPanelChip(selected == key, { selected = key }, label,
                        modifier = Modifier.semantics { contentDescription = description })
                }
                control(ProControl.ISO, "ISO ${iso.toInt()}")
                control(ProControl.S, "S " + if (shutter < 1000f) "1/${(1000f / shutter.coerceAtLeast(0.01f)).roundToInt()}" else "%.1fs".format(shutter / 1000f))
                if (presets.size > 1) control(ProControl.WB, "WB " + presets.firstOrNull { it.first == balance }?.second.orEmpty())
                if (maxFocus > 0f) control(ProControl.MF, "MF " + (focus?.let { "%.2f D".format(it) } ?: "AF"))
            }
        }
    }
}

/**
 * White-balance presets as short chips (AWB, ≈5500K, …). The full
 * "White balance …" wording lives in the group label / content description
 * instead of being repeated on every chip, where it pushed the row off the
 * right edge. Chips wrap instead of scrolling. [onDark] is for the dark
 * Pro panel; the settings sheet uses the theme chip.
 */
@Composable
internal fun CameraBalanceOptions(modes: List<Int>, balance: Int, onBalance: (Int) -> Unit, onDark: Boolean = false) {
    val presets = remember(modes) { balancePresets(modes) }
    if (presets.size < 2) return
    if (!onDark) CameraSettingsLabel(stringResource(I18nR.string.camera_wb_title))
    CameraChipFlow {
        presets.forEach { (value, label) ->
            val description = stringResource(I18nR.string.camera_wb, label)
            val chipModifier = Modifier.semantics { contentDescription = description }
            if (onDark) {
                CameraPanelChip(balance == value, { onBalance(value) }, label, modifier = chipModifier)
            } else {
                CameraSettingChip(balance == value, { onBalance(value) }, label, modifier = chipModifier)
            }
        }
    }
}
