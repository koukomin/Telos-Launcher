package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraVideoMode
import de.mm20.launcher2.services.camera.CameraVideoOptions
import de.mm20.launcher2.services.camera.CameraVideoQuality
import de.mm20.launcher2.services.camera.CameraVideoSupport

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun CameraVideoSettings(
    options: CameraVideoOptions,
    support: CameraVideoSupport,
    enabled: Boolean,
    onChange: (CameraVideoOptions) -> Unit,
) {
    VideoOptionRow {
        CameraVideoMode.entries.filter {
            when (it) {
                CameraVideoMode.Portrait -> support.portrait
                CameraVideoMode.Hyperlapse -> support.stabilization
                else -> true
            }
        }.forEach { mode ->
            FilterChip(options.mode == mode, { onChange(options.copy(mode = mode)) },
                { Text(stringResource(mode.label)) }, enabled = enabled)
        }
    }
    if (options.mode == CameraVideoMode.Timelapse) VideoOptionRow {
        listOf(5, 10, 30).forEach { speed ->
            FilterChip(options.timelapseSpeed == speed, { onChange(options.copy(timelapseSpeed = speed)) },
                { Text("${speed}×") }, enabled = enabled)
        }
    }
    val standard = options.mode == CameraVideoMode.Standard
    Text(stringResource(I18nR.string.screenrec_resolution))
    VideoOptionRow {
        CameraVideoQuality.entries.filter {
            (it in support.qualities || it == options.quality) && (standard || it != CameraVideoQuality.UHD)
        }.forEach { quality ->
            FilterChip(options.quality == quality, { onChange(options.copy(quality = quality)) },
                { Text(quality.label) }, enabled = enabled && quality in support.qualities)
        }
    }
    if (standard) {
        Text(stringResource(I18nR.string.screenrec_fps))
        VideoOptionRow {
            (listOf(0) + support.frameRates.sorted()).forEach { fps ->
                FilterChip(options.fps == fps, { onChange(options.copy(fps = fps)) },
                    { Text(if (fps == 0) stringResource(I18nR.string.preference_system_bar_icons_auto) else fps.toString()) },
                    enabled = enabled)
            }
        }
    }
    VideoOptionRow {
        FilterChip(!options.cinematic, { onChange(options.copy(cinematic = false)) }, { Text("16:9") }, enabled = enabled)
        FilterChip(options.cinematic, { onChange(options.copy(cinematic = true)) }, { Text("21:9") }, enabled = enabled)
    }
    if (standard && (support.hevc || options.hevc)) {
        Text(stringResource(I18nR.string.camera_format))
        VideoOptionRow {
            FilterChip(!options.hevc, { onChange(options.copy(hevc = false)) }, { Text("H.264") }, enabled = enabled)
            FilterChip(options.hevc, { onChange(options.copy(hevc = true)) }, { Text("HEVC") }, enabled = enabled && support.hevc)
        }
    }
}

@Composable
private fun VideoOptionRow(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}
