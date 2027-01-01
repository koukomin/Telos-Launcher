package de.mm20.launcher2.ui.tools

import de.mm20.launcher2.i18n.R as I18nR

import android.media.ToneGenerator
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import de.mm20.launcher2.ui.layout.UiRadius
import de.mm20.launcher2.ui.layout.UiSpacing
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One calm Material 3 section of the advanced sheet: a tonal surface with a
 * title, all colors taken from the theme. No hardcoded accent colors.
 */
@Composable
private fun FlashlightSection(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(UiRadius.Large),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(UiSpacing.Content),
            verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                trailing?.invoke()
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlashlightAdvancedSheet(
    outputMode: FlashlightOutputMode,
    onOutputMode: (FlashlightOutputMode) -> Unit,
    toneGeneratorReady: Boolean,
    morseText: String,
    onMorseText: (String) -> Unit,
    isMorsePlaying: Boolean,
    onPlayMorse: (String, Boolean) -> Unit,
    onSos: () -> Unit,
    strobeFreqHz: Float,
    onStrobe: (Float) -> Unit,
    isSirenPlaying: Boolean,
    sirenAlternatingColors: Boolean,
    onSirenAlternating: (Boolean) -> Unit,
    onSiren: () -> Unit,
    stopSignals: () -> Unit,
) {
    val conversion by produceState<Pair<String, MorseCodec.Encoded>?>(null, morseText) {
        val input = morseText
        value = input to withContext(Dispatchers.IO) { MorseCodec.encode(input) }
    }
    val encoded = conversion?.takeIf { it.first == morseText }?.second
    val morseCode = encoded?.code.orEmpty()

    val strobeTitle = stringResource(I18nR.string.app_polish_strobe)
    val strobeOffLabel = stringResource(I18nR.string.flashlight_strobe_off)
    val strobeHz = strobeFreqHz.roundToInt()
    val strobeLabel = if (strobeHz <= 0) strobeOffLabel else "$strobeHz Hz"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = UiSpacing.Content)
            .padding(bottom = UiSpacing.Large)
            .testTag("flashlight-advanced"),
        verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
    ) {
        Text(
            text = stringResource(I18nR.string.hc_more),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Strobe
        FlashlightSection(
            title = strobeTitle,
            trailing = {
                Text(
                    text = strobeLabel,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (strobeHz > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            },
        ) {
            Slider(
                value = strobeFreqHz,
                onValueChange = onStrobe,
                valueRange = 0f..15f,
                steps = 14,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = UiSpacing.TouchTarget)
                    .semantics {
                        contentDescription = strobeTitle
                        stateDescription = strobeLabel
                    },
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.Small),
            ) {
                listOf(0, 1, 3, 5, 10).forEach { presetHz ->
                    FilterChip(
                        selected = strobeHz == presetHz,
                        onClick = { onStrobe(presetHz.toFloat()) },
                        label = {
                            Text(
                                text = if (presetHz == 0) strobeOffLabel else "$presetHz Hz",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                    )
                }
            }
            Text(
                text = stringResource(I18nR.string.flashlight_strobe_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Siren
        FlashlightSection(title = stringResource(I18nR.string.app_polish_siren)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = UiSpacing.TouchTarget)
                    .toggleable(
                        value = sirenAlternatingColors,
                        role = Role.Switch,
                        onValueChange = onSirenAlternating,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
            ) {
                Text(
                    text = stringResource(I18nR.string.app_polish_alternating),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = sirenAlternatingColors,
                    onCheckedChange = null,
                )
            }
            Button(
                onClick = onSiren,
                colors = if (isSirenPlaying) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = UiSpacing.TouchTarget),
            ) {
                Text(
                    text = if (isSirenPlaying) {
                        stringResource(I18nR.string.hc_stop)
                    } else {
                        stringResource(I18nR.string.app_polish_siren)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Send Morse
        FlashlightSection(title = stringResource(I18nR.string.app_polish_morse)) {
            OutlinedTextField(
                value = morseText,
                onValueChange = onMorseText,
                label = { Text(stringResource(I18nR.string.app_polish_message)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("morse-input"),
            )
            Text(
                text = stringResource(I18nR.string.flashlight_output),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val outputModes = listOf(
                FlashlightOutputMode.SoundOnly,
                FlashlightOutputMode.LightOnly,
                FlashlightOutputMode.LightAndSound,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                outputModes.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = outputMode == mode,
                        onClick = { onOutputMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, outputModes.size),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = UiSpacing.TouchTarget)
                            // Distinct from MorseDecoderCard's optical "Light" button.
                            .testTag(
                                when (mode) {
                                    FlashlightOutputMode.LightOnly -> "morse-output-light"
                                    FlashlightOutputMode.SoundOnly -> "morse-output-sound"
                                    FlashlightOutputMode.LightAndSound -> "morse-output-light-sound"
                                },
                            ),
                        label = {
                            Text(
                                text = stringResource(
                                    when (mode) {
                                        FlashlightOutputMode.LightOnly -> I18nR.string.morse_light
                                        FlashlightOutputMode.SoundOnly -> I18nR.string.morse_sound
                                        FlashlightOutputMode.LightAndSound -> I18nR.string.morse_light_sound
                                    },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            if (!toneGeneratorReady) {
                Text(
                    text = stringResource(I18nR.string.virtual_telemetry_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                text = stringResource(I18nR.string.morse_language_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (encoded?.romanized == true) {
                Text(
                    text = encoded.readable,
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDirection = TextDirection.Ltr,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (encoded?.unsupported == true) {
                Text(
                    text = stringResource(I18nR.string.morse_unsupported),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(UiRadius.Medium),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    text = morseCode.ifBlank { "—" },
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        textDirection = TextDirection.Ltr,
                    ),
                    color = if (morseCode.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(
                        horizontal = UiSpacing.Content,
                        vertical = UiSpacing.Medium,
                    ),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = { onPlayMorse(morseCode, false) },
                    enabled = isMorsePlaying || morseCode.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = UiSpacing.TouchTarget),
                ) {
                    Text(
                        text = if (isMorsePlaying) {
                            stringResource(I18nR.string.hc_stop)
                        } else {
                            stringResource(I18nR.string.flashlight_send_morse)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val sosDescription = stringResource(I18nR.string.flashlight_sos_repeat)
                Button(
                    onClick = onSos,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = UiSpacing.TouchTarget)
                        .testTag("morse-sos")
                        .semantics { contentDescription = sosDescription },
                ) {
                    Text(
                        text = stringResource(I18nR.string.app_polish_sos),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        MorseDecoderCard()
        Spacer(Modifier.height(UiSpacing.Small))
    }
}

internal suspend fun playSiren(
    target: FlashlightTarget,
    alternating: Boolean,
    toneGenerator: ToneGenerator?,
    setTorch: (Boolean) -> Unit
) {
    var flashOn = false
    while (currentCoroutineContext().isActive) {
        flashOn = !flashOn
        if (target == FlashlightTarget.Flash || target == FlashlightTarget.Both) {
            setTorch(flashOn)
        }
        try {
            toneGenerator?.startTone(ToneGenerator.TONE_SUP_RINGTONE, 250)
        } catch (_: Exception) {}
        delay(200L)
    }
}

@Composable
internal fun MorseDecoderCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isAudioDecoding by remember { mutableStateOf(false) }
    var isOpticalDecoding by remember { mutableStateOf(false) }
    var decodedMorse by remember { mutableStateOf("") }
    var decodedText by remember { mutableStateOf("") }

    var audioJob by remember { mutableStateOf<Job?>(null) }
    var opticalJob by remember { mutableStateOf<Job?>(null) }

    fun stopDecoder() {
        audioJob?.cancel()
        isAudioDecoding = false
    }

    fun stopOpticalDecoder() {
        opticalJob?.cancel()
        isOpticalDecoding = false
    }

    fun startOpticalDecoder() {
        stopOpticalDecoder()
        isOpticalDecoding = true
        opticalJob = scope.launch(Dispatchers.IO) {
            val cameraProviderFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context)
            val cameraProvider = cameraProviderFuture.get()
            val imageAnalysis = androidx.camera.core.ImageAnalysis.Builder()
                .setBackpressureStrategy(androidx.camera.core.ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            var isHigh = false
            var pulseStartMs = System.currentTimeMillis()
            var gapStartMs = System.currentTimeMillis()
            var currentWordMorse = ""
            var baselineLuminance = 50.0

            imageAnalysis.setAnalyzer(androidx.core.content.ContextCompat.getMainExecutor(context)) { imageProxy ->
                val buffer = imageProxy.planes[0].buffer
                val data = ByteArray(buffer.remaining())
                buffer.get(data)

                var sum = 0L
                for(b in data) {
                    sum += (b.toInt() and 0xFF)
                }
                val avgLuminance = sum.toDouble() / data.size
                val now = System.currentTimeMillis()

                if (!isHigh) {
                    baselineLuminance = baselineLuminance * 0.95 + avgLuminance * 0.05
                }
                val isFlashOn = avgLuminance > maxOf(130.0, baselineLuminance + 25.0)

                if (isFlashOn) { // bright flash detected
                    if (!isHigh) {
                        isHigh = true
                        val gapDuration = now - gapStartMs
                        if (gapDuration > 600 && currentWordMorse.isNotBlank()) {
                            currentWordMorse += " / "
                        } else if (gapDuration > 180 && currentWordMorse.isNotBlank() && !currentWordMorse.endsWith(" ") && !currentWordMorse.endsWith("/ ")) {
                            currentWordMorse += " "
                        }
                        pulseStartMs = now
                    }
                } else { // dark
                    if (isHigh) {
                        isHigh = false
                        val pulseDuration = now - pulseStartMs
                        val symbol = if (pulseDuration > 160) "-" else "."
                        currentWordMorse += symbol
                        gapStartMs = now

                        scope.launch(Dispatchers.Main) {
                            decodedMorse = currentWordMorse
                            decodedText = MorseCodec.decode(currentWordMorse)
                        }
                    }
                }
                imageProxy.close()
            }

            try {
                withContext(Dispatchers.Main) {
                    val lifecycleOwner = context as androidx.lifecycle.LifecycleOwner
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA,
                        imageAnalysis
                    )
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { isOpticalDecoding = false }
            }

            // Cleanup on cancel
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                withContext(Dispatchers.Main) {
                    cameraProvider.unbindAll()
                }
            }
        }
    }

    fun startAudioDecoder() {
        stopDecoder()
        isAudioDecoding = true
        audioJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 8000
            val bufferSize = android.media.AudioRecord.getMinBufferSize(
                sampleRate,
                android.media.AudioFormat.CHANNEL_IN_MONO,
                android.media.AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)

            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        context.getString(I18nR.string.flashlight_mic_permission),
                        Toast.LENGTH_SHORT,
                    ).show()
                    isAudioDecoding = false
                }
                return@launch
            }

            var recorder: android.media.AudioRecord? = null
            try {
                recorder = android.media.AudioRecord(
                    android.media.MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    android.media.AudioFormat.CHANNEL_IN_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                recorder.startRecording()
                val buffer = ShortArray(bufferSize)

                var isHigh = false
                var pulseStartMs = System.currentTimeMillis()
                var gapStartMs = System.currentTimeMillis()

                var currentWordMorse = ""

                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) sum += buffer[i] * buffer[i]
                        val rms = Math.sqrt(sum / read)
                        val now = System.currentTimeMillis()

                        if (rms > 2500) { // Sound pulse detected
                            if (!isHigh) {
                                isHigh = true
                                val gapDuration = now - gapStartMs
                                if (gapDuration > 600 && currentWordMorse.isNotBlank()) {
                                    currentWordMorse += " / "
                                } else if (gapDuration > 180 && currentWordMorse.isNotBlank() && !currentWordMorse.endsWith(" ") && !currentWordMorse.endsWith("/ ")) {
                                    currentWordMorse += " "
                                }
                                pulseStartMs = now
                            }
                        } else { // Silence
                            if (isHigh) {
                                isHigh = false
                                val pulseDuration = now - pulseStartMs
                                val symbol = if (pulseDuration > 160) "-" else "."
                                currentWordMorse += symbol
                                gapStartMs = now

                                withContext(Dispatchers.Main) {
                                    decodedMorse = currentWordMorse
                                    decodedText = MorseCodec.decode(currentWordMorse)
                                }
                            }
                        }
                    }
                    delay(30L)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { isAudioDecoding = false }
            } finally {
                runCatching {
                    recorder?.stop()
                    recorder?.release()
                }
            }
        }
    }

    val decodeTitle = stringResource(I18nR.string.flashlight_decode_morse)
    val soundLabel = stringResource(I18nR.string.morse_sound)
    val lightLabel = stringResource(I18nR.string.morse_light)
    val stopLabel = stringResource(I18nR.string.hc_stop)

    FlashlightSection(title = decodeTitle) {
        Text(
            text = stringResource(I18nR.string.flashlight_decoder_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Two equal columns on their own row; Clear gets its own row below, so
        // the Sound/Light labels can never be squeezed into vertical text.
        Row(
            horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = { if (isAudioDecoding) stopDecoder() else startAudioDecoder() },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = UiSpacing.TouchTarget)
                    .semantics {
                        contentDescription =
                            if (isAudioDecoding) stopLabel else "$decodeTitle: $soundLabel"
                    },
                colors = if (isAudioDecoding) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(
                    text = if (isAudioDecoding) stopLabel else soundLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = { if (isOpticalDecoding) stopOpticalDecoder() else startOpticalDecoder() },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = UiSpacing.TouchTarget)
                    .semantics {
                        contentDescription =
                            if (isOpticalDecoding) stopLabel else "$decodeTitle: $lightLabel"
                    },
                colors = if (isOpticalDecoding) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(
                    text = if (isOpticalDecoding) stopLabel else lightLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        OutlinedButton(
            onClick = {
                if (decodedMorse.isNotBlank()) {
                    decodedMorse = ""
                    decodedText = ""
                }
            },
            enabled = decodedMorse.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = UiSpacing.TouchTarget),
        ) {
            Text(
                text = stringResource(I18nR.string.hc_clear),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (decodedMorse.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(UiRadius.Medium),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Column(
                    modifier = Modifier.padding(UiSpacing.Medium),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.XSmall),
                ) {
                    Text(
                        text = stringResource(I18nR.string.app_polish_morse),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = decodedMorse,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = TextDirection.Ltr,
                        ),
                    )
                    Spacer(Modifier.height(UiSpacing.XSmall))
                    Text(
                        text = stringResource(I18nR.string.app_polish_message),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = decodedText.ifBlank { "—" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
