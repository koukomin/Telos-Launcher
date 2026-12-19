package de.mm20.launcher2.weather

import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/** Fallback location label when a weather provider cannot resolve a place name. */
// INVARIANT: Each axis determines its own hemisphere. Round before splitting to avoid 60 minutes.
fun formatWeatherCoordinates(lat: Double, lon: Double): String {
    fun coordinate(value: Double, positive: Char, negative: Char): String {
        val minutes = (value.absoluteValue * 60).roundToInt()
        val hemisphere = if (value >= 0) positive else negative
        return "${minutes / 60}°${minutes % 60}'$hemisphere"
    }

    return "${coordinate(lat, 'N', 'S')} ${coordinate(lon, 'E', 'W')}"
}
