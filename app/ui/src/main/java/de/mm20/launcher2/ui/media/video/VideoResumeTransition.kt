package de.mm20.launcher2.ui.media.video

internal data class VideoResumeDuration(val mediaId: String, val durationMs: Long)
internal data class OutgoingVideoResume(val mediaId: String, val positionMs: Long, val durationMs: Long)

/** Only a duration measured for the actual outgoing item can be used to save its progress. */
internal fun outgoingVideoResume(
    oldMediaId: String?,
    newMediaId: String?,
    oldPositionMs: Long,
    knownDuration: VideoResumeDuration?,
    finished: Boolean,
): OutgoingVideoResume? {
    if (oldMediaId.isNullOrEmpty() || oldMediaId == newMediaId ||
        knownDuration == null || knownDuration.mediaId != oldMediaId || knownDuration.durationMs <= 0
    ) return null
    val duration = knownDuration.durationMs
    val position = if (finished) duration else oldPositionMs.coerceIn(0L, duration)
    return OutgoingVideoResume(oldMediaId, position, duration)
}
