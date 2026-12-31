package de.mm20.launcher2.ui.camera

import kotlin.math.roundToInt

internal enum class CameraPhotoFraming(private val ratio: Float?) {
    Standard(4f / 3f), Wide(16f / 9f), Square(1f), Full(null);

    fun aspect(windowAspect: Float): Float = ratio?.let {
        if (windowAspect < 1f) 1f / it else it
    } ?: windowAspect

    companion object {
        fun fromPreference(value: String?): CameraPhotoFraming =
            entries.firstOrNull { it.name == value } ?: Standard
    }
}

internal data class CameraCrop(val left: Int, val top: Int, val width: Int, val height: Int)

internal fun cameraCenterCrop(width: Int, height: Int, aspect: Float?): CameraCrop {
    require(width > 0 && height > 0)
    if (aspect == null || !aspect.isFinite() || aspect <= 0f) return CameraCrop(0, 0, width, height)
    val cropWidth = (height * aspect).roundToInt().coerceIn(1, width)
    val cropHeight = (width / aspect).roundToInt().coerceIn(1, height)
    return CameraCrop((width - cropWidth) / 2, (height - cropHeight) / 2, cropWidth, cropHeight)
}

internal const val DEFAULT_CAMERA_WATERMARK = "Telos Camera"
internal const val MAX_CAMERA_WATERMARK_LENGTH = 80

internal fun cameraWatermarkText(value: String): String =
    value.replace(Regex("[\\p{Cc}\\p{Zl}\\p{Zp}]+"), " ").trim().take(MAX_CAMERA_WATERMARK_LENGTH)
        .dropLastWhile(Char::isHighSurrogate).ifBlank { DEFAULT_CAMERA_WATERMARK }
