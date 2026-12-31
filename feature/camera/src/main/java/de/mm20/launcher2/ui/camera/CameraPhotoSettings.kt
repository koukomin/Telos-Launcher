package de.mm20.launcher2.ui.camera

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.media.photos.photoFilterLabels
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun CameraPhotoSettings(
    framing: CameraPhotoFraming, onFraming: (CameraPhotoFraming) -> Unit,
    filter: Int, onFilter: (Int) -> Unit,
    highResolution: Boolean, onHighResolution: (Boolean) -> Unit,
    watermarkEnabled: Boolean, onWatermarkEnabled: (Boolean) -> Unit,
    watermark: String, onWatermark: (String) -> Unit,
    enabled: Boolean,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraPhotoFraming.entries.forEach { choice ->
            FilterChip(framing == choice, { onFraming(choice) }, { Text(cameraFramingLabel(choice)) }, enabled = enabled)
        }
    }
    Text(stringResource(I18nR.string.hc_filter))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        photoFilterLabels.forEachIndexed { index, label ->
            FilterChip(filter == index, { onFilter(index) }, { Text(stringResource(label)) }, enabled = enabled)
        }
    }
    Text(stringResource(I18nR.string.screenrec_resolution))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!highResolution, { onHighResolution(false) }, { Text(stringResource(I18nR.string.pdft_quality_standard)) }, enabled = enabled)
        FilterChip(highResolution, { onHighResolution(true) }, { Text(stringResource(I18nR.string.pdft_quality_high)) }, enabled = enabled)
    }
    SwitchPreference(
        title = stringResource(I18nR.string.pdft_tool_watermark), value = watermarkEnabled,
        onValueChanged = onWatermarkEnabled, enabled = enabled,
    )
    if (watermarkEnabled) OutlinedTextField(
        value = watermark,
        onValueChange = { onWatermark(it.take(MAX_CAMERA_WATERMARK_LENGTH)) },
        label = { Text(stringResource(I18nR.string.pdft_watermark_text_label)) },
        placeholder = { Text(DEFAULT_CAMERA_WATERMARK) },
        singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun cameraFramingLabel(framing: CameraPhotoFraming): String = when (framing) {
    CameraPhotoFraming.Standard -> "4:3"
    CameraPhotoFraming.Wide -> "16:9"
    CameraPhotoFraming.Square -> "1:1"
    CameraPhotoFraming.Full -> stringResource(I18nR.string.desktop_shot_full)
}

@Composable
internal fun CameraCreativePhotoSettings(
    effect: CameraPhotoEffect,
    macroAvailable: Boolean,
    macro: Boolean,
    enabled: Boolean,
    onEffect: (CameraPhotoEffect) -> Unit,
    onMacro: (Boolean) -> Unit,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraPhotoEffect.entries.forEach { choice ->
            val label = when (choice) {
                CameraPhotoEffect.None -> I18nR.string.au_viewer_filter_original
                CameraPhotoEffect.StarBurst -> I18nR.string.camera_starburst
                CameraPhotoEffect.TiltShift -> I18nR.string.camera_tilt_shift
            }
            FilterChip(effect == choice, { onEffect(choice) }, { Text(stringResource(label)) }, enabled = enabled)
        }
    }
    if (macroAvailable) SwitchPreference(stringResource(I18nR.string.camera_super_macro), value = macro,
        onValueChanged = onMacro, enabled = enabled)
}
