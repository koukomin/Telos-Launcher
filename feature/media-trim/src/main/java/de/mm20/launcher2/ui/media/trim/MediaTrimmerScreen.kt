package de.mm20.launcher2.ui.media.trim

import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR

import androidx.core.content.FileProvider
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaTrimmerScreen(
    inputUri: Uri,
    isVideo: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var durationMs by remember { mutableLongStateOf(0L) }
    var durationLoading by remember { mutableStateOf(true) }
    var durationFailed by remember { mutableStateOf(false) }
    var durationReload by remember { mutableIntStateOf(0) }
    var startMs by remember { mutableLongStateOf(0L) }
    var endMs by remember { mutableLongStateOf(0L) }
    var sliderRange by remember { mutableStateOf(0f..100f) }

    var removeAudio by rememberSaveable { mutableStateOf(false) }
    var playbackSpeed by rememberSaveable { mutableFloatStateOf(1.0f) }

    var isProcessing by remember { mutableStateOf(false) }
    var lastErrorRes by remember { mutableIntStateOf(0) }
    var trimmedFile by remember { mutableStateOf<File?>(null) }
    var extractedAudioFile by remember { mutableStateOf<File?>(null) }

    // Retrieve media duration
    LaunchedEffect(inputUri, durationReload) {
        durationLoading = true
        durationFailed = false
        val dur = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, inputUri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrDefault(0L)
        }
        durationLoading = false
        durationMs = dur
        durationFailed = dur <= 0L
        startMs = 0L
        endMs = if (dur > 0L) dur else 30000L
        sliderRange = 0f..(if (dur > 0L) dur.toFloat() else 30000f)
    }

    // Player setup; a new input must not keep playing the previous clip.
    val player = remember(context, inputUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(inputUri))
            prepare()
        }
    }

    LaunchedEffect(playbackSpeed) {
        player.playbackParameters = PlaybackParameters(playbackSpeed)
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    val rangeValid = MediaTrimRange.isValid(startMs, endMs, durationMs)
    val canTrim = !isProcessing && !durationLoading && rangeValid

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    TelosCyberHeading {
                        Text(
                            stringResource(if (isVideo) I18nR.string.mrec_trim_title_video else I18nR.string.mrec_trim_title_audio),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose, enabled = !isProcessing) {
                        Icon(
                            painterResource(de.mm20.launcher2.base.R.drawable.arrow_back_24px),
                            contentDescription = stringResource(I18nR.string.hc_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (durationLoading) {
                item(key = "duration_loading") {
                    Column(
                        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(I18nR.string.mrec_trim_loading), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (durationFailed && !durationLoading) {
                item(key = "duration_error") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(I18nR.string.mrec_trim_duration_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            TextButton(onClick = { durationReload++ }) {
                                Text(stringResource(I18nR.string.hc_retry))
                            }
                        }
                    }
                }
            }
            if (lastErrorRes != 0) {
                item(key = "last_error") {
                    Text(
                        stringResource(lastErrorRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
            }

            // Player View / Audio Header
            item {
                if (isVideo) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    this.player = player
                                    useController = true
                                }
                            },
                            update = { it.player = player },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painterResource(de.mm20.launcher2.base.R.drawable.ic_app_music_fg),
                                contentDescription = stringResource(I18nR.string.mrec_trim_audio_file),
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(I18nR.string.mrec_trim_audio_duration, MediaTrimRange.formatTime(durationMs)),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Speed Control Selector
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(I18nR.string.mrec_trim_playback_speed), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { speed ->
                                FilterChip(
                                    selected = playbackSpeed == speed,
                                    onClick = { playbackSpeed = speed },
                                    label = { Text(stringResource(I18nR.string.mrec_trim_speed_value, speed.toString())) },
                                    modifier = Modifier.semantics {
                                        contentDescription = context.getString(I18nR.string.mrec_trim_speed_option, speed.toString())
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Timeline & Range Slider
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stringResource(I18nR.string.mrec_trim_start, MediaTrimRange.formatTime(startMs)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(I18nR.string.mrec_trim_end, MediaTrimRange.formatTime(endMs)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        if (sliderRange.endInclusive > sliderRange.start) {
                            RangeSlider(
                                value = startMs.toFloat()..endMs.toFloat(),
                                onValueChange = { range ->
                                    val clamped = MediaTrimRange.clamp(
                                        range.start.toLong(),
                                        range.endInclusive.toLong(),
                                        durationMs,
                                    )
                                    startMs = clamped.first
                                    endMs = clamped.last
                                },
                                // Seek once the thumb settles instead of on every drag frame.
                                onValueChangeFinished = { player.seekTo(startMs) },
                                valueRange = sliderRange,
                                enabled = !isProcessing && !durationLoading,
                                modifier = Modifier.semantics {
                                    contentDescription = context.getString(I18nR.string.mrec_trim_range)
                                },
                            )
                        }

                        Text(
                            stringResource(
                                I18nR.string.mrec_trim_selected_duration,
                                MediaTrimRange.formatTime((endMs - startMs).coerceAtLeast(0L)),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        if (!durationLoading && !rangeValid) {
                            Text(
                                stringResource(I18nR.string.mrec_trim_range_invalid),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            // Video Specific Options (Mute Audio)
            if (isVideo) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(value = removeAudio, role = Role.Switch) { removeAudio = it }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(I18nR.string.mrec_trim_mute), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(I18nR.string.mrec_trim_mute_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = removeAudio, onCheckedChange = null)
                        }
                    }
                }
            }

            // Action Buttons
            item {
                if (isProcessing) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(I18nR.string.mrec_trim_processing), style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                isProcessing = true
                                lastErrorRes = 0
                                trimmedFile = null
                                scope.launch {
                                    val outputDir = File(context.cacheDir, "trimmed_clips").apply { mkdirs() }
                                    val ext = if (isVideo) "mp4" else "m4a"
                                    val outFile = File(outputDir, "libre_cut_${System.currentTimeMillis()}.$ext")
                                    val result = MediaTrimmerEngine.trimMedia(
                                        context = context,
                                        inputUri = inputUri,
                                        startMs = startMs,
                                        endMs = endMs,
                                        outputFile = outFile,
                                        removeAudio = removeAudio,
                                    )
                                    isProcessing = false
                                    if (result != null) {
                                        trimmedFile = result
                                        Toast.makeText(context, I18nR.string.mrec_trim_done, Toast.LENGTH_SHORT).show()
                                    } else {
                                        lastErrorRes = I18nR.string.mrec_trim_failed
                                    }
                                }
                            },
                            enabled = canTrim,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(I18nR.string.mrec_trim_action))
                        }

                        if (isVideo) {
                            OutlinedButton(
                                onClick = {
                                    isProcessing = true
                                    lastErrorRes = 0
                                    extractedAudioFile = null
                                    scope.launch {
                                        val outputDir = File(context.cacheDir, "trimmed_clips").apply { mkdirs() }
                                        val outFile = File(outputDir, "audio_${System.currentTimeMillis()}.m4a")
                                        val result = MediaTrimmerEngine.extractAudio(
                                            context = context,
                                            inputUri = inputUri,
                                            outputFile = outFile,
                                        )
                                        isProcessing = false
                                        if (result != null) {
                                            extractedAudioFile = result
                                            Toast.makeText(context, I18nR.string.mrec_trim_extract_done, Toast.LENGTH_SHORT).show()
                                        } else {
                                            lastErrorRes = I18nR.string.mrec_trim_extract_failed
                                        }
                                    }
                                },
                                enabled = !durationLoading,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(I18nR.string.mrec_trim_extract_action))
                            }
                        }

                        val targetFile = trimmedFile ?: extractedAudioFile
                        targetFile?.let { clip ->
                            val isAudioClip = clip.name.endsWith(".m4a") || clip.name.endsWith(".mp3")
                            val mime = if (isAudioClip) "audio/m4a" else "video/mp4"

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val shared = withContext(Dispatchers.IO) {
                                            de.mm20.launcher2.ui.common.share.ShareActions.shareFile(
                                                context,
                                                clip,
                                                mime,
                                                clip.name,
                                            )
                                        }
                                        if (!shared) {
                                            Toast.makeText(context, I18nR.string.au20_viewer_share_failed, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(I18nR.string.mrec_trim_share))
                            }

                            if (isAudioClip) {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            val clipUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", clip)
                                            RingtoneManager.setActualDefaultRingtoneUri(
                                                context,
                                                RingtoneManager.TYPE_RINGTONE,
                                                clipUri,
                                            )
                                            Toast.makeText(context, I18nR.string.mrec_trim_ringtone_done, Toast.LENGTH_SHORT).show()
                                        } catch (_: Exception) {
                                            lastErrorRes = I18nR.string.mrec_trim_ringtone_failed
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(I18nR.string.mrec_trim_ringtone))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
