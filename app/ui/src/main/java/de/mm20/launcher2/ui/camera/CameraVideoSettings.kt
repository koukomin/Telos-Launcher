package de.mm20.launcher2.ui.camera

import androidx.camera.video.Quality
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

internal enum class CameraVideoQuality(val quality: Quality, val label: String) {
    HD(Quality.HD, "720p"), FHD(Quality.FHD, "1080p"), UHD(Quality.UHD, "4K");

    companion object {
        fun fromPreference(value: String?): CameraVideoQuality =
            entries.firstOrNull { it.name == value } ?: FHD
    }
}

internal enum class CameraVideoMode(val label: Int, val silent: Boolean = false) {
    Standard(I18nR.string.camera_mode_video),
    Portrait(I18nR.string.camera_video_portrait),
    Nightscape(I18nR.string.camera_nightscape_video),
    Timelapse(I18nR.string.camera_timelapse, silent = true),
    Hyperlapse(I18nR.string.camera_hyperlapse, silent = true);

    fun speedForClip(durationNanos: Long, timelapseSpeed: Int): Float {
        val requested = when (this) {
            Timelapse -> timelapseSpeed.toFloat()
            Hyperlapse -> 5f
            else -> 1f
        }
        // Reserve at least 200 ms of output when the source is long enough.
        return requested.coerceAtMost((durationNanos / 200_000_000f).coerceAtLeast(1f))
    }
}

internal data class CameraVideoOptions(
    val quality: CameraVideoQuality = CameraVideoQuality.FHD,
    val fps: Int = 0,
    val cinematic: Boolean = false,
    val hevc: Boolean = false,
    val mode: CameraVideoMode = CameraVideoMode.Standard,
    val timelapseSpeed: Int = 10,
)

internal data class CameraVideoSupport(
    val qualities: Set<Quality> = emptySet(),
    val frameRates: Set<Int> = emptySet(),
    val hevc: Boolean = false,
    val stabilization: Boolean = false,
    val portrait: Boolean = false,
)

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
            (it.quality in support.qualities || it == options.quality) && (standard || it != CameraVideoQuality.UHD)
        }.forEach { quality ->
            FilterChip(options.quality == quality, { onChange(options.copy(quality = quality)) },
                { Text(quality.label) }, enabled = enabled && quality.quality in support.qualities)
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
