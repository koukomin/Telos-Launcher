package de.mm20.launcher2.ui.fit

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.*

@Serializable
internal data class FitGpsPoint(val latitude: Double, val longitude: Double, val timeMs: Long, val beginsSegment: Boolean = false)

@Serializable
internal data class FitGpsLap(val atSeconds: Long, val atMetres: Double)

@Serializable
internal data class FitGpsTrack(
    val id: String = UUID.randomUUID().toString(),
    val kind: String,
    val elapsedSeconds: Long,
    val metres: Double,
    val points: List<FitGpsPoint> = emptyList(),
    val laps: List<FitGpsLap> = emptyList(),
    val hasRoute: Boolean = false,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun encode(track: FitGpsTrack) = json.encodeToString(serializer(), track)
        fun decode(raw: String): FitGpsTrack = json.decodeFromString(serializer(), raw)
    }
}

internal object FitGpsMath {
    const val MaxPoints = 12_000
    val kinds = setOf("walk", "run", "cycle")

    fun distance(a: FitGpsPoint, b: FitGpsPoint): Double {
        val lat1 = a.latitude * PI / 180
        val lat2 = b.latitude * PI / 180
        val dLat = lat2 - lat1
        val dLon = ((b.longitude - a.longitude + 540) % 360 - 180) * PI / 180
        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return 12_742_000 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Bad fixes do not add movement. Gaps and paused intervals start a separate segment. */
    fun accept(previous: FitGpsPoint?, fix: FitGpsPoint, accuracy: Float): Pair<FitGpsPoint, Double>? {
        if (!accuracy.isFinite() || accuracy <= 0f || accuracy > 35f ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0 || fix.timeMs < 0) return null
        if (previous == null) return fix.copy(beginsSegment = true) to 0.0
        val ms = fix.timeMs - previous.timeMs
        if (ms <= 0) return null
        if (ms > 50_000) return fix.copy(beginsSegment = true) to 0.0
        val metres = distance(previous, fix)
        if (metres < (accuracy * 0.35).coerceIn(3.0, 10.0) || metres / (ms / 1000.0) > 35) return null
        return fix to metres
    }

    fun pace(seconds: Long, metres: Double): Long? =
        if (metres.isFinite() && metres >= 20 && seconds > 0) (seconds * 1000.0 / metres).roundToLong() else null

    /** Cycling speed in km/h; pace (min/km) is the walking/running convention. */
    fun speedKmh(seconds: Long, metres: Double): Double? =
        if (metres.isFinite() && metres >= 20 && seconds > 0) metres / seconds * 3.6 else null

    fun displayTime(rawSeconds: Long): String {
        val seconds = rawSeconds.coerceAtLeast(0)
        val h = seconds / 3600
        val m = seconds / 60 % 60
        val s = (seconds % 60).toString().padStart(2, '0')
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
    }
}
