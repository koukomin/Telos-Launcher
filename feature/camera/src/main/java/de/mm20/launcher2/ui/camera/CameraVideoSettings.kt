package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraVideoMode
import de.mm20.launcher2.services.camera.CameraVideoOptions
import de.mm20.launcher2.services.camera.CameraVideoQuality
import de.mm20.launcher2.services.camera.CameraVideoSupport

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun CameraVideoSettings(
    options: CameraVideoOptions,
    support: CameraVideoSupport,
    enabled: Boolean,
    onChange: (CameraVideoOptions) -> Unit,
) {
    CameraChipFlow {
        CameraVideoMode.entries.filter {
            when (it) {
                CameraVideoMode.Portrait -> support.portrait
                CameraVideoMode.Hyperlapse -> support.stabilization
                else -> true
            }
        }.forEach { mode ->
            CameraSettingChip(options.mode == mode, { onChange(options.copy(mode = mode)) },
                stringResource(mode.label), enabled = enabled)
        }
    }
    if (options.mode == CameraVideoMode.Timelapse) {
        CameraSettingsLabel(stringResource(I18nR.string.camera_settings_speed))
        CameraChipFlow {
            listOf(5, 10, 30).forEach { speed ->
                CameraSettingChip(options.timelapseSpeed == speed, { onChange(options.copy(timelapseSpeed = speed)) },
                    "${speed}×", enabled = enabled)
            }
        }
    }
    val standard = options.mode == CameraVideoMode.Standard
    CameraSettingsLabel(stringResource(I18nR.string.screenrec_resolution))
    CameraChipFlow {
        CameraVideoQuality.entries.filter {
            (it in support.qualities || it == options.quality) && (standard || it != CameraVideoQuality.UHD)
        }.forEach { quality ->
            CameraSettingChip(options.quality == quality, { onChange(options.copy(quality = quality)) },
                quality.label, enabled = enabled && quality in support.qualities)
        }
    }
    if (standard) {
        CameraSettingsLabel(stringResource(I18nR.string.screenrec_fps))
        CameraChipFlow {
            (listOf(0) + support.frameRates.sorted()).forEach { fps ->
                CameraSettingChip(options.fps == fps, { onChange(options.copy(fps = fps)) },
                    if (fps == 0) stringResource(I18nR.string.preference_system_bar_icons_auto) else fps.toString(),
                    enabled = enabled)
            }
        }
    }
    CameraSettingsLabel(stringResource(I18nR.string.camera_settings_framing))
    CameraChipFlow {
        CameraSettingChip(!options.cinematic, { onChange(options.copy(cinematic = false)) }, "16:9", enabled = enabled)
        CameraSettingChip(options.cinematic, { onChange(options.copy(cinematic = true)) }, "21:9", enabled = enabled)
    }
    if (standard && (support.hevc || options.hevc)) {
        CameraSettingsLabel(stringResource(I18nR.string.camera_format))
        CameraChipFlow {
            CameraSettingChip(!options.hevc, { onChange(options.copy(hevc = false)) }, "H.264", enabled = enabled)
            CameraSettingChip(options.hevc, { onChange(options.copy(hevc = true)) }, "HEVC", enabled = enabled && support.hevc)
        }
    }
}
