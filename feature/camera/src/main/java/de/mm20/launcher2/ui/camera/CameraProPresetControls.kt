package de.mm20.launcher2.ui.camera

import android.content.SharedPreferences
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR

/** Names are fixed slots, but their values are local to the selected physical camera. */
@Composable
internal fun CameraProPresetControls(
    preferences: SharedPreferences,
    cameraId: String,
    enabled: Boolean,
    current: CameraProPreset,
    onRestore: (CameraProPreset) -> Unit,
) {
    var slots by remember(preferences, cameraId) {
        mutableStateOf(List(CameraProPreset.SLOT_COUNT) { slot ->
            CameraProPreset.decode(runCatching {
                preferences.getString(CameraProPreset.key(cameraId, slot), null)
            }.getOrNull())
        })
    }
    CameraSettingsLabel(stringResource(I18nR.string.camera_ui_pro_presets))
    CameraSettingsHint(stringResource(I18nR.string.camera_ui_pro_presets_hint))
    val encoded = current.encode()
    slots.forEachIndexed { slot, preset ->
        CameraChipFlow {
            OutlinedButton(
                enabled = enabled && encoded != null,
                onClick = {
                    if (encoded != null) {
                        preferences.edit().putString(CameraProPreset.key(cameraId, slot), encoded).apply()
                        slots = slots.mapIndexed { index, previous -> if (slot == index) current else previous }
                    }
                },
            ) {
                Text(stringResource(if (preset == null) I18nR.string.camera_ui_preset_save
                    else I18nR.string.camera_ui_preset_replace, slot + 1))
            }
            OutlinedButton(
                enabled = enabled && preset != null,
                onClick = { preset?.let(onRestore) },
            ) { Text(stringResource(I18nR.string.camera_ui_preset_load, slot + 1)) }
        }
    }
}
