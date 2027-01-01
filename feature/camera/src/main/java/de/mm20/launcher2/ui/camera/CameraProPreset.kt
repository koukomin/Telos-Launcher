package de.mm20.launcher2.ui.camera

/** A lens-local, user-created Pro preset. Focus is null for autofocus. */
internal data class CameraProPreset(
    val iso: Int,
    val shutterMs: Float,
    val whiteBalance: Int,
    val focusDiopters: Float?,
) {
    private val valid: Boolean
        get() = iso > 0 && shutterMs.isFinite() && shutterMs > 0f &&
            whiteBalance >= 0 && (focusDiopters == null ||
            focusDiopters.isFinite() && focusDiopters >= 0f)

    fun encode(): String? = if (valid) {
        "$iso|$shutterMs|$whiteBalance|${focusDiopters ?: "auto"}"
    } else null

    /**
     * Clamp only at restore, since supported ranges can change between camera
     * sessions. Never instruct the camera to use unsupported manual focus/WB.
     */
    fun forCapabilities(
        minIso: Int,
        maxIso: Int,
        minShutterMs: Float,
        maxShutterMs: Float,
        awbModes: List<Int>,
        autoWhiteBalance: Int,
        maxFocusDiopters: Float,
    ): CameraProPreset? {
        if (!valid || minIso <= 0 || maxIso < minIso ||
            !minShutterMs.isFinite() || !maxShutterMs.isFinite() ||
            minShutterMs <= 0f || maxShutterMs < minShutterMs) return null
        return copy(
            iso = iso.coerceIn(minIso, maxIso),
            shutterMs = shutterMs.coerceIn(minShutterMs, maxShutterMs),
            whiteBalance = if (whiteBalance in awbModes) whiteBalance else autoWhiteBalance,
            focusDiopters = if (maxFocusDiopters.isFinite() && maxFocusDiopters > 0f) {
                focusDiopters?.coerceIn(0f, maxFocusDiopters)
            } else null,
        )
    }

    companion object {
        const val SLOT_COUNT = 3

        fun key(cameraId: String, slot: Int): String {
            require(slot in 0 until SLOT_COUNT)
            return "camera_pro_preset:$cameraId:$slot"
        }

        fun decode(encoded: String?): CameraProPreset? {
            val parts = encoded?.split('|') ?: return null
            if (parts.size != 4) return null
            val focus: Float? = if (parts[3] == "auto") {
                null
            } else {
                parts[3].toFloatOrNull() ?: return null
            }
            return CameraProPreset(
                parts[0].toIntOrNull() ?: return null,
                parts[1].toFloatOrNull() ?: return null,
                parts[2].toIntOrNull() ?: return null,
                focus,
            ).takeIf { it.valid }
        }
    }
}

/**
 * NativeCamera reports 32 preview Y/luma bins, normalized by the largest bin
 * (not by pixel count). Dividing sums by the total recovers relative area.
 * Use edge bins covering both limited-range and full-range video luma, and
 * describe this as a preview warning, not sensor/RAW clipping measurement.
 */
internal data class CameraPreviewClipping(val shadows: Boolean, val highlights: Boolean)

internal fun cameraPreviewClipping(bins: List<Float>): CameraPreviewClipping? {
    if (bins.size != 32 || bins.any { !it.isFinite() || it < 0f || it > 1f }) return null
    val total = bins.sum()
    if (total <= 0f) return null
    val edgeFraction = 0.1f
    return CameraPreviewClipping(
        shadows = bins.take(3).sum() / total >= edgeFraction,
        highlights = bins.takeLast(3).sum() / total >= edgeFraction,
    )
}
