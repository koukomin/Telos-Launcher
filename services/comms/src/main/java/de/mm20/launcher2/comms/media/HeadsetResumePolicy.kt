package de.mm20.launcher2.comms.media

/** A double tap can arrive as two toggle events rather than one hardware Next event. */
internal class HeadsetResumeBurst(private val timeoutMs: Long) {
    private var deviceId: Int? = null
    private var startedAt = 0L

    fun start(device: Int, timeMs: Long) {
        deviceId = device
        startedAt = timeMs
    }

    fun contains(device: Int, timeMs: Long): Boolean =
        deviceId == device && timeMs >= startedAt && timeMs - startedAt <= timeoutMs
}

/** Next can resume a previously played session, but should not start a never-played queue. */
internal fun <T> latestHeadsetResume(
    entries: Iterable<T>,
    origin: T,
    explicitPlay: Boolean,
    played: (T) -> Long,
    isEligible: (T) -> Boolean,
): T? = entries.asSequence()
    .filter { (played(it) > 0 || explicitPlay && it === origin) && isEligible(it) }
    .maxByOrNull(played)
