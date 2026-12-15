package de.mm20.launcher2.ui.media.video

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun UnlockPillOverlay(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable { onUnlock() },
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.8f),
        border = androidx.compose.foundation.BorderStroke(1.dp, TelosCyber.NeonCyan)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(BaseR.drawable.lock_open_20px),
                contentDescription = stringResource(I18nR.string.video_tap_to_unlock),
                tint = TelosCyber.NeonCyan
            )
            Text(
                text = stringResource(I18nR.string.video_tap_to_unlock),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoCodecStatsOverlay(
    player: androidx.media3.exoplayer.ExoPlayer,
    modifier: Modifier = Modifier,
) {
    val format = player.videoFormat
    val audioFormat = player.audioFormat
    val width = format?.width ?: player.videoSize.width
    val height = format?.height ?: player.videoSize.height
    val frameRate = format?.frameRate ?: 0f
    val videoCodec = format?.sampleMimeType?.let { if (it.contains("/")) it.substring(it.indexOf('/') + 1).uppercase(java.util.Locale.US) else it.uppercase(java.util.Locale.US) } ?: "HW/SW"
    val audioCodec = audioFormat?.sampleMimeType?.let { if (it.contains("/")) it.substring(it.indexOf('/') + 1).uppercase(java.util.Locale.US) else it.uppercase(java.util.Locale.US) } ?: "AUDIO"

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.85f),
        border = androidx.compose.foundation.BorderStroke(1.dp, TelosCyber.NeonCyan)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "📹 ${width}x${height} @ ${java.lang.String.format(java.util.Locale.US, "%.1f", frameRate)} fps",
                style = MaterialTheme.typography.bodySmall,
                color = TelosCyber.NeonCyan
            )
            Text(
                stringResource(I18nR.string.video_stats_video, videoCodec),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White
            )
            Text(
                stringResource(I18nR.string.video_stats_audio, audioCodec, audioFormat?.channelCount ?: 2),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White
            )
        }
    }
}

@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun VideoThinHudOverlay(
    title: String,
    player: Player,
    currentPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    speed: Float,
    showCodecStats: Boolean,
    creditsSkip: de.mm20.launcher2.comms.media.video.CreditsSkip?,
    onClose: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onToggleCodecStats: () -> Unit,
    onToggleMenu: () -> Unit,
    onToggleSpeed: () -> Unit,
    onCycleAspect: () -> Unit,
    onPictureInPicture: () -> Unit,
    onLockScreen: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onSkipCredits: () -> Unit,
    onSeekTo: (Long) -> Unit,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(kotlin.collections.listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back), tint = Color.White)
            }
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )

            IconButton(onClick = onToggleCodecStats) {
                Icon(painterResource(BaseR.drawable.info_24px), contentDescription = "Video Stats", tint = if (showCodecStats) TelosCyber.NeonCyan else Color.White)
            }
            IconButton(onClick = onToggleMenu) {
                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_playback_options), tint = Color.White)
            }
        }

        VideoTransportControls(
            modifier = Modifier.align(Alignment.Center),
            previous = if (player.hasPreviousMediaItem()) {
                {
                    IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                        Icon(painterResource(BaseR.drawable.skip_previous_24px), contentDescription = stringResource(I18nR.string.hc_previous), tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            } else null,
            rewind = {
                IconButton(onClick = { onSeekTo((currentPositionMs - 5000L).coerceAtLeast(0L)) }) {
                    Icon(painterResource(BaseR.drawable.settings_backup_restore_24px), contentDescription = stringResource(I18nR.string.video_rewind_five), tint = Color.White, modifier = Modifier.size(32.dp))
                }
            },
            playPause = {
                IconButton(
                    onClick = { if (isPlaying) player.pause() else player.play() },
                    modifier = Modifier
                        .size(56.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        .border(1.dp, TelosCyber.NeonCyan, CircleShape)
                ) {
                    Icon(
                        painterResource(if (isPlaying) BaseR.drawable.pause_24px else BaseR.drawable.play_arrow_24px),
                        contentDescription = stringResource(if (isPlaying) I18nR.string.au_music_pause else I18nR.string.hc_play),
                        tint = TelosCyber.NeonCyan,
                        modifier = Modifier.size(32.dp)
                    )
                }
            },
            forward = {
                IconButton(onClick = { onSeekTo((currentPositionMs + 15000L).coerceAtMost(durationMs)) }) {
                    Icon(painterResource(BaseR.drawable.settings_backup_restore_24px), contentDescription = stringResource(I18nR.string.video_forward_fifteen), tint = Color.White, modifier = Modifier.size(32.dp).graphicsLayer(scaleX = -1f))
                }
            },
            next = if (player.hasNextMediaItem()) {
                {
                    IconButton(onClick = { player.seekToNextMediaItem() }) {
                        Icon(painterResource(BaseR.drawable.skip_next_24px), contentDescription = stringResource(I18nR.string.hc_next), tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            } else null,
        )

        // Bottom Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(kotlin.collections.listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = formatTime(currentPositionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)

                val fraction = if (durationMs > 0) (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                val enabled = player.isCurrentMediaItemSeekable && durationMs > 0
                val colors = SliderDefaults.colors(
                    thumbColor = TelosCyber.NeonCyan,
                    activeTrackColor = TelosCyber.NeonCyan,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                )
                Slider(
                    state = remember { SliderState() }.apply { value = fraction },
                    enabled = enabled,
                    onValueChange = { onScrub((durationMs * it).toLong()) },
                    onValueChangeFinished = onScrubFinished,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    colors = colors,
                    thumb = {
                        Box(Modifier.size(12.dp).background(
                            if (enabled) TelosCyber.NeonCyan else Color.Gray, CircleShape,
                        ))
                    },
                    track = { state ->
                        SliderDefaults.Track(
                            sliderState = state, modifier = Modifier.requiredHeight(3.dp),
                            enabled = enabled, colors = colors,
                        )
                    },
                )

                Text(text = formatTime(durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }

            if (creditsSkip != null) {
                VideoSkipButton(creditsSkip, onSkipCredits, Modifier.align(Alignment.End))
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onLockScreen) {
                    Icon(painterResource(BaseR.drawable.lock_24px), contentDescription = "Lock Controls", tint = Color.White, modifier = Modifier.size(22.dp))
                }

                IconButton(onClick = onCycleAspect) {
                    Icon(painterResource(BaseR.drawable.fit_page_height_24px), contentDescription = "Aspect Ratio", tint = Color.White, modifier = Modifier.size(22.dp))
                }

                IconButton(onClick = onToggleSubtitles) {
                    Icon(painterResource(BaseR.drawable.description_24px), contentDescription = stringResource(I18nR.string.hc_subtitles_2), tint = Color.White, modifier = Modifier.size(22.dp))
                }

                TextButton(onClick = onToggleSpeed) {
                    Text(
                        stringResource(I18nR.string.hc_speed) + " " + playbackSpeedLabel(speed),
                        color = Color.White,
                    )
                }

                IconButton(onClick = onPictureInPicture) {
                    Icon(painterResource(BaseR.drawable.crop_square_24px), contentDescription = "Picture in Picture", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}


@Composable
internal fun VideoSkipButton(
    skip: de.mm20.launcher2.comms.media.video.CreditsSkip,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        border = androidx.compose.foundation.BorderStroke(1.dp, TelosCyber.NeonCyan),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Black.copy(alpha = .8f),
            contentColor = Color.White,
        ),
    ) {
        Text(stringResource(if (skip.markedCredits) I18nR.string.video_skip_credits else I18nR.string.video_skip_to_end))
    }
}
