package de.mm20.launcher2.ui.voice

import de.mm20.launcher2.ui.utils.formatRecordingDuration
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.utils.formatRecordingDuration
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import de.mm20.launcher2.search.GreekFold
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.recording.CallAudioRecorder
import de.mm20.launcher2.comms.recording.RecordingCrypto
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.SearchEmptyState
import de.mm20.launcher2.ui.component.TelosSearchTopBar
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.ListPreferenceItem
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.component.FileSelectionBar
import de.mm20.launcher2.ui.component.dragSelectList
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.theme.transparency.transparency
import de.mm20.launcher2.comms.recording.RecordingQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.max

@Composable
internal fun EmptyState(callsOnly: Boolean = false) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        // a microphone with a waveform, drawn here so that no picture is needed
        Box(Modifier.size(width = 180.dp, height = 120.dp), contentAlignment = Alignment.Center) {
            val bars = listOf(0.25f, 0.5f, 0.35f, 0.7f, 1f, 0.7f, 0.45f, 0.3f, 0.2f)
            val color = MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            Canvas(Modifier.fillMaxSize()) {
                val barWidth = 6.dp.toPx()
                val gap = 4.dp.toPx()
                val total = bars.size * barWidth + (bars.size - 1) * gap
                var x = (size.width - total) / 2
                for (b in bars) {
                    val h = size.height * b
                    drawRoundRect(color, Offset(x, (size.height - h) / 2), Size(barWidth, h), CornerRadius(barWidth / 2))
                    x += barWidth + gap
                }
            }
            Icon(
                painterResource(BaseR.drawable.ic_glyph_voice_recorder),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                modifier = Modifier.size(56.dp),
            )
        }
        Text(
            stringResource(if (callsOnly) I18nR.string.voice_no_call_recordings else I18nR.string.voice_no_recordings),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
internal fun RecordButton(onClick: () -> Unit) {
    val red = Color(0xFFE53935)
    val label = stringResource(I18nR.string.au_capture_record)
    Box(
        Modifier
            .size(64.dp)
            .semantics { contentDescription = label }
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(red), contentAlignment = Alignment.Center) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun RecordingRow(
    item: RecordingItem,
    selected: Boolean,
    shareSelected: Boolean,
    shareSelecting: Boolean,
    player: VoicePlayer,
    onClick: () -> Unit,
    onToggleShareSelection: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { if (shareSelecting) onToggleShareSelection() else onClick() }
            .semantics { this.onLongClick(action = { onToggleShareSelection(); true }) }
            .semantics { selectedSemantics = shareSelected }
            .background(
                when {
                    shareSelected -> MaterialTheme.colorScheme.secondaryContainer
                    selected -> MaterialTheme.colorScheme.surfaceContainer
                    else -> Color.Transparent
                },
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (shareSelecting) {
                Checkbox(checked = shareSelected, onCheckedChange = { onToggleShareSelection() })
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val duration = if (item.durationMs > 0) formatRecordingDuration(item.durationMs) + " · " else ""
                Text(
                    duration + format.format(Date(item.modified)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                IconButton(onClick = onClick) {
                    Icon(
                        painterResource(if (player.playing) BaseR.drawable.ic_voice_pause else BaseR.drawable.ic_voice_play),
                        contentDescription = stringResource(if (player.playing) I18nR.string.voice_pause else I18nR.string.voice_play),
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.voice_more))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = virtualAppPopup()) {
                    if (!item.isCall) DropdownMenuItem(text = { Text(stringResource(I18nR.string.voice_rename)) }, onClick = { menu = false; onRename() }, modifier = Modifier.heightIn(min = 48.dp))
                    DropdownMenuItem(text = { Text(stringResource(I18nR.string.voice_share)) }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text(stringResource(I18nR.string.voice_delete)) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        if (selected) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatRecordingDuration(player.positionMs), style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = player.positionMs.toFloat(),
                    onValueChange = { player.seekTo(it.toLong()) },
                    valueRange = 0f..max(1f, player.durationMs.toFloat()),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(formatRecordingDuration(player.durationMs), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

internal suspend fun shareRecording(context: Context, item: RecordingItem) {
    val shared = withContext(Dispatchers.IO) {
        val readable = if (item.isCall) RecordingCrypto.readableCopy(context, item.file) ?: return@withContext false else item.file
        ShareActions.shareFile(context, readable, item.mime, item.file.name)
    }
    if (!shared) {
        Toast.makeText(context, I18nR.string.voice_share_failed, Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun RecordingPage(state: VoiceRecorderState, onPauseResume: () -> Unit, onStop: () -> Unit, onDiscard: () -> Unit) {
    val paused = state.status == VoiceStatus.Paused
    val neonMagenta = Color(0xFFFF007F)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 420.dp
        Column(
            Modifier
                .fillMaxSize()
                .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        if (!compact) Spacer(Modifier.height(24.dp))
        Text(
            stringResource(if (paused) I18nR.string.voice_notification_paused else I18nR.string.voice_notification_recording),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TelosDotMatrixText(
            formatRecordingDuration(state.elapsedMs),
            fontSize = 14.sp,
            color = neonMagenta,
            modifier = Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()),
        )
        Text(formatRecordingDuration(state.elapsedMs), fontSize = 64.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), maxLines = 1, softWrap = false)
        Waveform(state.amplitudes, Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 120.dp))
        Spacer(Modifier.height(if (compact) 16.dp else 32.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDiscard, modifier = Modifier.size(56.dp).heightIn(min = 48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Icon(painterResource(BaseR.drawable.delete_24px), contentDescription = stringResource(I18nR.string.voice_discard))
            }
            Box(
                Modifier.size(80.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFFFF7A6E), Color(0xFFE53935))))
                    .clickable(onClickLabel = stringResource(I18nR.string.voice_stop), onClick = onStop),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Color.White))
            }
            IconButton(onClick = onPauseResume, modifier = Modifier.size(56.dp).heightIn(min = 48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Icon(
                    painterResource(if (paused) BaseR.drawable.ic_voice_play else BaseR.drawable.ic_voice_pause),
                    contentDescription = stringResource(if (paused) I18nR.string.voice_resume else I18nR.string.voice_pause),
                )
            }
        }
        }
    }
}

@Composable
internal fun Waveform(amplitudes: List<Int>, modifier: Modifier) {
    val cyan = Color(0xFF00F2FE)
    val pink = Color(0xFFFF007F)
    Canvas(modifier) {
        val barWidth = 5.dp.toPx()
        val gap = 3.dp.toPx()
        val count = (size.width / (barWidth + gap)).toInt().coerceAtLeast(1)
        val visible = amplitudes.takeLast(count)
        var x = size.width - visible.size * (barWidth + gap)
        for (amp in visible) {
            val h = (amp / 32768f).coerceIn(0.05f, 1f) * size.height
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(pink, cyan)),
                topLeft = Offset(x, (size.height - h) / 2),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2)
            )
            x += barWidth + gap
        }
    }
}

/** The settings of Telos Voice Recorder, in the layout of the settings of the OxygenOS Sound Recorder */
@Composable
fun VoiceSettingsScreen() {
    val context = LocalContext.current
    val settings = remember { VoiceRecorderSettings(context) }
    var format by remember { mutableStateOf(settings.format) }
    var mode by remember { mutableStateOf(settings.mode) }
    var quality by remember { mutableStateOf(settings.quality) }
    var speaker by remember { mutableStateOf(settings.speaker) }
    var hideFromMedia by remember { mutableStateOf(settings.hideFromMedia) }
    val comms: de.mm20.launcher2.preferences.comms.CommsSettings = org.koin.compose.koinInject()
    val lockCalls by comms.lockCallRecordings.collectAsStateWithLifecycle(true)
    val hideCallFromMedia by comms.hideCallRecordingsFromMedia.collectAsStateWithLifecycle(false)

    PreferenceScreen(title = stringResource(I18nR.string.voice_settings)) {
        item {
            PreferenceCategory(title = stringResource(I18nR.string.voice_settings_sound)) {
                ListPreference(
                    title = stringResource(I18nR.string.voice_format),
                    items = VoiceFormat.entries.filter { it.available }.map {
                        ListPreferenceItem(if (it == VoiceFormat.Aac) "AAC (.m4a)" else "Opus (.ogg)", it)
                    },
                    value = format,
                    onValueChanged = { format = it; settings.format = it },
                )
                ListPreference(
                    title = stringResource(I18nR.string.voice_mode),
                    items = listOf(
                        ListPreferenceItem(stringResource(I18nR.string.voice_mode_standard), VoiceMode.Standard),
                        ListPreferenceItem(stringResource(I18nR.string.voice_mode_voice), VoiceMode.Voice),
                    ),
                    value = mode,
                    onValueChanged = { mode = it; settings.mode = it },
                )
                ListPreference(
                    title = stringResource(I18nR.string.voice_quality),
                    items = listOf(
                        ListPreferenceItem(stringResource(I18nR.string.voice_quality_compact), RecordingQuality.COMPACT),
                        ListPreferenceItem(stringResource(I18nR.string.voice_quality_balanced), RecordingQuality.BALANCED),
                        ListPreferenceItem(stringResource(I18nR.string.voice_quality_high), RecordingQuality.HIGH),
                    ),
                    value = quality,
                    onValueChanged = { quality = it; settings.quality = it },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.voice_settings_playback)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.voice_speaker),
                    summary = stringResource(I18nR.string.voice_speaker_summary),
                    value = speaker,
                    onValueChanged = { speaker = it; settings.speaker = it },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.voice_settings_privacy)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.lock_call_recordings),
                    summary = stringResource(I18nR.string.lock_call_recordings_summary),
                    value = lockCalls,
                    onValueChanged = {
                        comms.setLockCallRecordings(it)
                        if (!it) de.mm20.launcher2.comms.privacy.PrivacySession.unlockRecordings()
                        else de.mm20.launcher2.comms.privacy.PrivacySession.lockRecordings()
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.voice_hide_from_media),
                    summary = stringResource(I18nR.string.voice_hide_from_media_summary),
                    value = hideFromMedia,
                    onValueChanged = {
                        hideFromMedia = it
                        settings.hideFromMedia = it
                        settings.applyNomedia(context)
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.call_recordings_hide_from_media),
                    summary = stringResource(I18nR.string.call_recordings_hide_from_media_summary),
                    value = hideCallFromMedia,
                    onValueChanged = {
                        comms.setHideCallRecordingsFromMedia(it)
                        de.mm20.launcher2.comms.recording.CallAudioRecorder.applyNomedia(context, it)
                    },
                )
                Text(
                    stringResource(I18nR.string.voice_privacy_text),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}
