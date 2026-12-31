package de.mm20.launcher2.services.camera

import de.mm20.launcher2.i18n.R as I18nR

enum class CameraVideoQuality(val label: String) {
    HD("720p"), FHD("1080p"), UHD("4K");

    companion object {
        fun fromPreference(value: String?): CameraVideoQuality =
            entries.firstOrNull { it.name == value } ?: FHD
    }
}

enum class CameraVideoMode(val label: Int, val silent: Boolean = false) {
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

data class CameraVideoOptions(
    val quality: CameraVideoQuality = CameraVideoQuality.FHD,
    val fps: Int = 0,
    val cinematic: Boolean = false,
    val hevc: Boolean = false,
    val mode: CameraVideoMode = CameraVideoMode.Standard,
    val timelapseSpeed: Int = 10,
)

data class CameraVideoSupport(
    val qualities: Set<CameraVideoQuality> = emptySet(),
    val frameRates: Set<Int> = emptySet(),
    val hevc: Boolean = false,
    val stabilization: Boolean = false,
    val portrait: Boolean = false,
)
