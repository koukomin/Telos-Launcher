package de.mm20.launcher2.ui.media.video

import de.mm20.launcher2.ui.component.virtualAppPopup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.Chapter
import de.mm20.launcher2.comms.media.video.VideoChapter
import de.mm20.launcher2.i18n.R as I18nR

internal fun playbackSpeedLabel(speed: Float): String =
    speed.toString().removeSuffix(".0") + "×"

@Composable
internal fun VideoSpeedDialog(speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(I18nR.string.hc_speed)) },
        text = {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(.25f, .5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f).forEach { choice ->
                    FilterChip(
                        selected = speed == choice,
                        onClick = { onSpeed(choice) },
                        label = { Text(playbackSpeedLabel(choice)) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) }
        },
    )
}

@OptIn(UnstableApi::class)
internal fun readVideoChapters(tracks: Tracks): List<VideoChapter> = buildList {
    for (group in tracks.groups) {
        for (index in 0 until group.length) {
            val entries = group.getTrackFormat(index).metadata ?: continue
            for (entry in entries.getEntriesOfType(Chapter::class.java)) {
                if (!entry.isHidden) {
                    add(VideoChapter(entry.title?.value.orEmpty(), entry.startTimeMs, entry.endTimeMs))
                }
            }
        }
    }
}.distinct()


/** Attach the audio returned by the existing resolver without losing it on subtitle changes. */
@OptIn(UnstableApi::class)
internal fun androidx.media3.exoplayer.source.MediaSource.Factory.withCompanionAudio(
    videoUri: android.net.Uri,
    audioUrl: String,
): androidx.media3.exoplayer.source.MediaSource.Factory {
    val delegate = this
    return object : androidx.media3.exoplayer.source.MediaSource.Factory by delegate {
        override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource {
            val video = delegate.createMediaSource(mediaItem)
            if (mediaItem.localConfiguration?.uri != videoUri) return video
            val audio = delegate.createMediaSource(androidx.media3.common.MediaItem.fromUri(audioUrl))
            return androidx.media3.exoplayer.source.MergingMediaSource(video, audio)
        }
    }
}
