package de.mm20.launcher2.ui.media.hub
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import de.mm20.launcher2.comms.media.HeadsetPlayback
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.State
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import de.mm20.launcher2.ui.component.frostedGlass
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.comms.RadioViewModel
import de.mm20.launcher2.ui.media.music.MusicViewModel
import de.mm20.launcher2.ui.media.tv.TvViewModel

/** Telos Media. [space] is music, radio, tv or video; empty = the space that was open last. */


/**
 * Mini player for music and radio (they are separate players with separate sessions). Shows the
 * player of the open space, or else the one that plays. Hidden on the video space.
 */
@Composable
internal fun HubMiniPlayer(
    space: MediaSpace,
    musicVm: MusicViewModel,
    radioVm: RadioViewModel,
    tvVm: TvViewModel,
    reduceAnimations: Boolean,
    haze: de.mm20.launcher2.ui.component.VirtualAppBlur,
    blurRadius: Int,
    onOpen: (MediaSpace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionMs by musicVm.positionMs.collectAsStateWithLifecycle()
    val musicNow by musicVm.nowPlaying.collectAsStateWithLifecycle()
    val musicPlaying by musicVm.isPlaying.collectAsStateWithLifecycle()
    val radioVisible by radioVm.isVisible.collectAsStateWithLifecycle()
    val radioPlaying by radioVm.isPlaying.collectAsStateWithLifecycle()
    val stationName by radioVm.stationName.collectAsStateWithLifecycle()
    val radioMeta by radioVm.nowPlayingMetadata.collectAsStateWithLifecycle()
    val radioError by radioVm.error.collectAsStateWithLifecycle()
    val recordingState by radioVm.recordingState.collectAsStateWithLifecycle()
    val isRecording = recordingState is de.mm20.launcher2.comms.radio.RadioRecorder.State.Recording
    val context = LocalContext.current

    val tvChannel by tvVm.controller.currentChannel.collectAsStateWithLifecycle()
    val tvPlaying by tvVm.controller.isPlaying.collectAsStateWithLifecycle()
    val tvPlayerOpen by tvVm.playerOpen.collectAsStateWithLifecycle()

    val hasMusic = musicNow != null
    val hasTv = tvChannel != null
    val shown: MediaSpace? = when {
        space == MediaSpace.Music && hasMusic -> MediaSpace.Music
        // RadioDashboard owns its station bar (including scrollable controls).
        space == MediaSpace.Radio -> null
        space == MediaSpace.Tv && hasTv && !tvPlayerOpen -> MediaSpace.Tv
        else -> null
    }

    // keeps the last content while the bar slides out
    var last by remember { mutableStateOf(MediaSpace.Music) }
    LaunchedEffect(shown) { if (shown != null) last = shown }
    val display = shown ?: last

    AnimatedVisibility(
        visible = shown != null,
        enter = if (reduceAnimations) EnterTransition.None else slideInVertically(spring(0.8f, 400f)) { it } + fadeIn(),
        exit = if (reduceAnimations) ExitTransition.None else slideOutVertically(spring(0.8f, 400f)) { it } + fadeOut(),
        modifier = modifier,
    ) {
        val isMusic = display == MediaSpace.Music
        val isTv = display == MediaSpace.Tv
        val playing = if (isMusic) musicPlaying else if (isTv) tvPlaying else radioPlaying
        val unknownStation = stringResource(I18nR.string.au_radio_unknown_station)
        val unknownTitle = stringResource(I18nR.string.au9_mediahub_unknown_title)
        val tvSubtitle = stringResource(I18nR.string.au12_tvui_mini_subtitle)
        // the last TV channel stays while the bar slides out
        var lastTv by remember { mutableStateOf<de.mm20.launcher2.comms.tv.TvChannel?>(null) }
        if (tvChannel != null) lastTv = tvChannel
        val title = if (isMusic) musicNow?.title?.ifBlank { unknownTitle } ?: unknownTitle
        else if (isTv) lastTv?.name.orEmpty()
        else stationName.ifEmpty { unknownStation }
        val subtitle = if (isMusic) musicNow?.artist.orEmpty()
        else if (isTv) tvSubtitle
        else radioError?.let { stringResource(it) } ?: radioMeta

        val scheme = MaterialTheme.colorScheme
        val artUrl = if (isMusic) musicNow?.artUri?.toString() else null
        val haptic = LocalHapticFeedback.current
        val duration = musicNow?.durationMs ?: 0L
        val isRecordingLabel = if (isRecording) I18nR.string.au2_radio2_stop_recording else I18nR.string.au2_radio2_record
        val recordIcon = if (isRecording) BaseR.drawable.radio_button_checked_24px else BaseR.drawable.radio_button_unchecked_24px
        val secondaryActions = when {
            isMusic -> listOf(MiniPlayerAction(BaseR.drawable.skip_next_24px, I18nR.string.hc_next) { musicVm.next() })
            isTv -> listOf(MiniPlayerAction(BaseR.drawable.close_24px, I18nR.string.hc_stop) { tvVm.stop() })
            else -> listOf(
                MiniPlayerAction(recordIcon, isRecordingLabel) {
                    radioVm.toggleRecording(context)?.let {
                        android.widget.Toast.makeText(context, context.getString(it), android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                MiniPlayerAction(BaseR.drawable.close_24px, I18nR.string.hc_stop) { radioVm.stop() },
            )
        }
        val miniShape = RoundedCornerShape(24.dp)
        var more by remember(display) { mutableStateOf(false) }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = miniShape,
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                BoxWithConstraints {
                    val compact = maxWidth < 320.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    Row(
                        Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(onClickLabel = stringResource(I18nR.string.au9_mediahub_open_player)) { onOpen(display) }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!compact) {
                                if (isTv && lastTv != null) {
                                    de.mm20.launcher2.ui.media.tv.TvLogo(lastTv!!, modifier = Modifier.size(48.dp), corner = 8.dp, plate = false)
                                } else {
                                    Box(
                                        Modifier.size(48.dp).clip(MaterialTheme.shapes.small).background(scheme.secondaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painterResource(if (isMusic) BaseR.drawable.music_note_24px else BaseR.drawable.ic_glyph_radio),
                                            contentDescription = null,
                                            tint = scheme.onSecondaryContainer,
                                        )
                                        if (artUrl != null) AsyncImage(
                                            model = artUrl,
                                            contentDescription = null,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (subtitle.isNotEmpty()) {
                                    Text(
                                        subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (!isMusic && !isTv && radioError != null) scheme.error else scheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when {
                                isMusic -> musicVm.togglePlayPause()
                                isTv -> if (tvPlaying) tvVm.controller.pause() else tvVm.controller.resume()
                                else -> radioVm.togglePlayPause()
                            }
                        }) {
                            Icon(
                                painterResource(if (playing) BaseR.drawable.pause_24px else BaseR.drawable.play_arrow_24px),
                                contentDescription = stringResource(if (playing) I18nR.string.au_music_pause else I18nR.string.hc_play),
                            )
                        }
                        if (compact) {
                            Box {
                                IconButton(onClick = { more = true }) {
                                    Icon(
                                        painterResource(BaseR.drawable.more_vert_24px),
                                        contentDescription = stringResource(I18nR.string.hc_more),
                                        tint = if (isRecording) scheme.error else scheme.onSurface,
                                    )
                                }
                                DropdownMenu(expanded = more, onDismissRequest = { more = false }, containerColor = virtualAppPopup()) {
                                    secondaryActions.forEach { action ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(action.label)) },
                                            leadingIcon = { Icon(painterResource(action.icon), contentDescription = null) },
                                            onClick = { more = false; action.run() },
                                        )
                                    }
                                }
                            }
                        } else {
                            secondaryActions.forEach { action ->
                                IconButton(onClick = action.run) {
                                    Icon(
                                        painterResource(action.icon),
                                        contentDescription = stringResource(action.label),
                                        tint = if (action.icon == BaseR.drawable.radio_button_checked_24px) scheme.error else scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (isMusic && duration > 0L) {
                        val fraction = (positionMs.toFloat() / duration).coerceIn(0f, 1f)
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(scheme.onSurface.copy(alpha = 0.08f))) {
                            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(scheme.primary))
                        }
                    }
                }
            }
        }
    }
}

private data class MiniPlayerAction(val icon: Int, val label: Int, val run: () -> Unit)

@Suppress("UNUSED_PARAMETER")
internal fun Modifier.hubGlass(haze: de.mm20.launcher2.ui.component.VirtualAppBlur, blur: Int, color: Color): Modifier =
    this.frostedGlass(color)

@Composable
internal fun HeadsetSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf<HeadsetPlayback.Options?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        options = withContext(Dispatchers.IO) { HeadsetPlayback.load(context) }
    }
    val current = options ?: return
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.telos_headset_playback_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(I18nR.string.telos_headset_playback_summary))
                HeadsetOption(
                    stringResource(I18nR.string.telos_headset_playback_enable),
                    current.enabled,
                    !saving,
                ) { options = current.copy(enabled = it) }
                HeadsetPlayback.Source.entries.forEach { source ->
                    HeadsetOption(
                        stringResource(MediaSpace.valueOf(source.name).label),
                        source in current.sources,
                        current.enabled && !saving,
                    ) { checked ->
                        options = current.copy(
                            sources = if (checked) current.sources + source else current.sources - source,
                        )
                    }
                }
                if (failed) Text(stringResource(I18nR.string.telos_headset_playback_save_failed))
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                saving = true
                failed = false
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { HeadsetPlayback.save(context, current) }
                        onDismiss()
                    } catch (_: java.io.IOException) {
                        failed = true
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun HeadsetOption(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, Modifier.padding(start = 12.dp))
    }
}

@Composable
internal fun TelosMediaErrorBoundary(spaceName: String, content: @Composable () -> Unit) {
    var hasError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    if (hasError) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⚠️ $spaceName encountered a temporary issue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (errorMessage.isNotBlank()) Text(errorMessage, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { hasError = false }) { Text(stringResource(I18nR.string.hc_retry)) }
            }
        }
    } else {
        content()
    }
}
