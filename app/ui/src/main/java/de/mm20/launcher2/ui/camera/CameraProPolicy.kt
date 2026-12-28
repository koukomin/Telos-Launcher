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
