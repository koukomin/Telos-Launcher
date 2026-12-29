package de.mm20.launcher2.ui.camera

// INVARIANT: expose manual exposure only with two usable ranges inside the capture limits.
internal fun usableProRanges(minIso: Int?, maxIso: Int?, minNs: Long?, maxNs: Long?): Boolean =
    minIso != null && maxIso != null && minIso > 0 && minIso < maxIso &&
        minNs != null && maxNs != null && minNs > 0 &&
        minNs.toFloat() < minOf(maxNs, 30_000_000_000L).toFloat()

// Camera2 preset temperatures are approximate, not calibrated Kelvin inputs.
private val presets = listOf(1 to "AWB", 2 to "≈2800K", 3 to "≈4000K", 4 to "≈3000K",
    5 to "≈5500K", 6 to "≈6500K", 7 to "≈10000K", 8 to "≈7500K")

internal fun balancePresets(modes: List<Int>) = presets.filter { it.first in modes }

// INVARIANT: compare fields of view across different sensor sizes, never raw focal lengths.
internal fun relativeZoom(focal: Float, width: Float, baseFocal: Float, baseWidth: Float): Float? {
    if (listOf(focal, width, baseFocal, baseWidth).any { !it.isFinite() || it <= 0f }) return null
    return ((focal / width) / (baseFocal / baseWidth)).takeIf { it.isFinite() && it > 0f }
}

internal fun zoomStops(low: Float, high: Float, physical: List<Float>): List<Float> = buildList<Float> {
    fun addStop(value: Float) {
        if (value in low..high && none { kotlin.math.abs(it - value) < .08f }) add(value)
    }
    addStop(1f)
    if (low < .95f) addStop(low)
    physical.sorted().forEach { addStop(it) }
    addStop(2f)
    if (physical.none { it in 2.1f..high }) addStop(3.5f)
    addStop(7f)
}.sorted()
