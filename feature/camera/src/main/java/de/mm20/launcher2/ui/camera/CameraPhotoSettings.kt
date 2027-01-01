package de.mm20.launcher2.ui.camera

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
    CameraSettingsLabel(stringResource(I18nR.string.camera_settings_framing))
    CameraChipFlow {
        CameraPhotoFraming.entries.forEach { choice ->
            CameraSettingChip(framing == choice, { onFraming(choice) }, cameraFramingLabel(choice), enabled = enabled)
        }
    }
    CameraSettingsLabel(stringResource(I18nR.string.hc_filter))
    CameraChipFlow {
        photoFilterLabels.forEachIndexed { index, label ->
            CameraSettingChip(filter == index, { onFilter(index) }, stringResource(label), enabled = enabled)
        }
    }
    CameraSettingsLabel(stringResource(I18nR.string.screenrec_resolution))
    CameraChipFlow {
        CameraSettingChip(!highResolution, { onHighResolution(false) }, stringResource(I18nR.string.pdft_quality_standard), enabled = enabled)
        CameraSettingChip(highResolution, { onHighResolution(true) }, stringResource(I18nR.string.pdft_quality_high), enabled = enabled)
    }
    CameraSwitchRow(
        title = stringResource(I18nR.string.pdft_tool_watermark), checked = watermarkEnabled,
        onCheckedChange = onWatermarkEnabled, enabled = enabled,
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
    CameraSettingsLabel(stringResource(I18nR.string.camera_settings_effect))
    CameraChipFlow {
        CameraPhotoEffect.entries.forEach { choice ->
            val label = when (choice) {
                CameraPhotoEffect.None -> I18nR.string.au_viewer_filter_original
                CameraPhotoEffect.StarBurst -> I18nR.string.camera_starburst
                CameraPhotoEffect.TiltShift -> I18nR.string.camera_tilt_shift
            }
            CameraSettingChip(effect == choice, { onEffect(choice) }, stringResource(label), enabled = enabled)
        }
    }
    if (macroAvailable) CameraSwitchRow(stringResource(I18nR.string.camera_super_macro), checked = macro,
        onCheckedChange = onMacro, enabled = enabled)
}
