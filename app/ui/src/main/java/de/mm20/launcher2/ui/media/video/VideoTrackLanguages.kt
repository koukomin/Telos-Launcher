package de.mm20.launcher2.ui.media.video

import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters

/** An empty audio preference lets Media3 honor a stream's marked default track. */
internal fun videoTrackLanguages(
    parameters: TrackSelectionParameters,
    audio: Array<String>,
    subtitles: Array<String>,
    subtitlesDisabled: Boolean,
): TrackSelectionParameters {
    val builder = parameters.buildUpon().setPreferredAudioLanguages(*audio)
    if (subtitlesDisabled) {
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
    } else if (subtitles.isNotEmpty()) {
        builder.setPreferredTextLanguages(*subtitles).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
    }
    return builder.build()
}
