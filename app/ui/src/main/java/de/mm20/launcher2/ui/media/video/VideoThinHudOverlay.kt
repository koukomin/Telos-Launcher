package de.mm20.launcher2.ui.media.video

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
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
    player: Player,
    modifier: Modifier = Modifier,
) {
    var format: androidx.media3.common.Format? = null
    var audioFormat: androidx.media3.common.Format? = null
    player.currentTracks.groups.forEach { g ->
        if (g.type == androidx.media3.common.C.TRACK_TYPE_VIDEO && g.isSelected) {
            format = g.getTrackFormat(0)
        } else if (g.type == androidx.media3.common.C.TRACK_TYPE_AUDIO && g.isSelected) {
            audioFormat = g.getTrackFormat(0)
        }
    }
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

@OptIn(UnstableApi::class)
@Composable
internal fun VideoThinHudOverlay(
    title: String,
    player: Player,
    playerView: PlayerView?,
    currentPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    showCodecStats: Boolean,
    onClose: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onToggleCodecStats: () -> Unit,
    onToggleMenu: () -> Unit,
    onLockScreen: () -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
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

            TextButton(onClick = onToggleSubtitles) {
                Text(stringResource(I18nR.string.hc_subtitles_2), color = TelosCyber.NeonCyan)
            }
            IconButton(onClick = onToggleCodecStats) {
                Icon(painterResource(BaseR.drawable.info_24px), contentDescription = "Video Stats", tint = if (showCodecStats) TelosCyber.NeonCyan else Color.White)
            }
            IconButton(onClick = onToggleMenu) {
                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_playback_options), tint = Color.White)
            }
        }

        // Center Controls
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (player.hasPreviousMediaItem()) {
                IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                    Icon(painterResource(BaseR.drawable.skip_previous_24px), contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
            IconButton(onClick = { onSeekTo((currentPositionMs - 5000L).coerceAtLeast(0L)) }) {
                Icon(painterResource(BaseR.drawable.settings_backup_restore_24px), contentDescription = "Rewind -5s", tint = Color.White, modifier = Modifier.size(32.dp))
            }

            IconButton(
                onClick = { if (isPlaying) player.pause() else player.play() },
                modifier = Modifier
                    .size(56.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .border(1.dp, TelosCyber.NeonCyan, CircleShape)
            ) {
                Icon(
                    painterResource(if (isPlaying) BaseR.drawable.pause_24px else BaseR.drawable.play_arrow_24px),
                    contentDescription = "Play/Pause",
                    tint = TelosCyber.NeonCyan,
                    modifier = Modifier.size(32.dp)
                )
            }

            IconButton(onClick = { onSeekTo((currentPositionMs + 15000L).coerceAtMost(durationMs)) }) {
                Icon(painterResource(BaseR.drawable.settings_backup_restore_24px), contentDescription = "Forward +15s", tint = Color.White, modifier = Modifier.size(32.dp))
            }
            if (player.hasNextMediaItem()) {
                IconButton(onClick = { player.seekToNextMediaItem() }) {
                    Icon(painterResource(BaseR.drawable.skip_next_24px), contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
        }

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
                Slider(
                    value = fraction,
                    onValueChange = { f ->
                        onScrubbingChanged(true)
                        onSeekTo((durationMs * f).toLong())
                    },
                    onValueChangeFinished = {
                        onScrubbingChanged(false)
                        onSeekTo(currentPositionMs)
                    },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = TelosCyber.NeonCyan,
                        activeTrackColor = TelosCyber.NeonCyan,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                    )
                )

                Text(text = formatTime(durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onLockScreen) {
                    Icon(painterResource(BaseR.drawable.lock_24px), contentDescription = "Lock Controls", tint = Color.White, modifier = Modifier.size(22.dp))
                }

                IconButton(onClick = {
                    val modes = kotlin.collections.listOf(
                        AspectRatioFrameLayout.RESIZE_MODE_FIT,
                        AspectRatioFrameLayout.RESIZE_MODE_FILL,
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                        AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
                        AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT,
                    )
                    val currentMode = playerView?.resizeMode ?: AspectRatioFrameLayout.RESIZE_MODE_FIT
                    val idx = modes.indexOf(currentMode)
                    val nextIndex = if (idx < 0 || idx >= modes.size - 1) 0 else (idx + 1)
                    val nextMode = modes.get(nextIndex)
                    playerView?.resizeMode = nextMode
                }) {
                    Icon(painterResource(BaseR.drawable.fit_page_height_24px), contentDescription = "Aspect Ratio", tint = Color.White, modifier = Modifier.size(22.dp))
                }

                IconButton(onClick = onToggleSubtitles) {
                    Icon(painterResource(BaseR.drawable.description_24px), contentDescription = "Subtitles & Audio", tint = Color.White, modifier = Modifier.size(22.dp))
                }

                IconButton(onClick = onToggleMenu) {
                    Icon(painterResource(BaseR.drawable.speed_24px), contentDescription = "Playback Speed", tint = Color.White, modifier = Modifier.size(22.dp))
                }

                IconButton(onClick = {
                    val context = playerView?.context
                    val activity = (context as? android.app.Activity)
                    if (activity != null) {
                        activity.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().build())
                    }
                }) {
                    Icon(painterResource(BaseR.drawable.crop_square_24px), contentDescription = "Picture in Picture", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}
