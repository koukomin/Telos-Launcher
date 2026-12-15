package de.mm20.launcher2.ui.tools

import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.Activity
import android.content.Context
import android.widget.Toast
import android.content.pm.ActivityInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.TelosRadialGauge
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

@Serializable
data object FlashlightRoute : NavKey

enum class FlashlightTarget(val label: String) {
    Flash("Camera Flash"),
    Screen("Screen Light"),
    Both("Flash + Screen")
}

enum class FlashlightOutputMode(val label: String) {
    LightOnly("Light Only"),
    SoundOnly("Sound Only"),
    LightAndSound("Light + Sound")
}

val SCREEN_COLORS = listOf(
    "White" to Color.White,
    "Red" to Color(0xFFFF0000),
    "Blue" to Color(0xFF0000FF),
    "Amber" to Color(0xFFFFBF00),
    "Green" to Color(0xFF00FF00)
)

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
    val neonCyan = Color(0xFF00F0FF)
    val neonOrange = Color(0xFFFF9100)
    val neonMagenta = Color(0xFFFF007F)
    val conversion by produceState<Pair<String, MorseCodec.Encoded>?>(null, morseText) {
        val input = morseText
        value = input to withContext(Dispatchers.IO) { MorseCodec.encode(input) }
    }
    val encoded = conversion?.takeIf { it.first == morseText }?.second
    val morseCode = encoded?.code.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
            .testTag("flashlight-advanced"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TelosDotMatrixText(stringResource(I18nR.string.hc_more), fontSize = 11.sp, color = neonCyan)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .telosTechCard(borderColor = neonOrange, alpha = 0.4f)
                .padding(12.dp)
        ) {
            Text(stringResource(I18nR.string.app_polish_strobe), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Slider(value = strobeFreqHz, onValueChange = onStrobe, valueRange = 0f..15f)
            Text("${strobeFreqHz.toInt()} Hz", color = MaterialTheme.colorScheme.onSurface)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .telosTechCard(borderColor = MaterialTheme.colorScheme.error, alpha = 0.5f)
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(I18nR.string.app_polish_siren), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = sirenAlternatingColors, onCheckedChange = onSirenAlternating)
                Text(stringResource(I18nR.string.app_polish_alternating), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = onSiren,
                colors = ButtonDefaults.buttonColors(containerColor = if (isSirenPlaying) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(if (isSirenPlaying) stringResource(I18nR.string.hc_stop) else stringResource(I18nR.string.app_polish_siren), fontWeight = FontWeight.Bold)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .telosTechCard(borderColor = neonMagenta, alpha = 0.4f)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(I18nR.string.app_polish_morse), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            OutlinedTextField(
                value = morseText,
                onValueChange = onMorseText,
                label = { Text(stringResource(I18nR.string.app_polish_message)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("morse-input")
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlashlightOutputMode.entries.forEach { mode ->
                    TelosTechPill(
                        text = stringResource(
                            when (mode) {
                                FlashlightOutputMode.LightOnly -> I18nR.string.morse_light
                                FlashlightOutputMode.SoundOnly -> I18nR.string.morse_sound
                                FlashlightOutputMode.LightAndSound -> I18nR.string.morse_light_sound
                            }
                        ),
                        isSelected = outputMode == mode,
                        onClick = { onOutputMode(mode) },
                        accentColor = neonCyan,
                        // Distinct from MorseDecoderCard's optical "Light" button.
                        modifier = Modifier.testTag(
                            when (mode) {
                                FlashlightOutputMode.LightOnly -> "morse-output-light"
                                FlashlightOutputMode.SoundOnly -> "morse-output-sound"
                                FlashlightOutputMode.LightAndSound -> "morse-output-light-sound"
                            },
                        ),
                    )
                }
            }
            if (!toneGeneratorReady) Text(stringResource(I18nR.string.virtual_telemetry_unavailable), color = MaterialTheme.colorScheme.error)
            Text(stringResource(I18nR.string.morse_language_help), style = MaterialTheme.typography.bodySmall)
            if (encoded?.romanized == true) Text(encoded.readable, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
            if (encoded?.unsupported == true) Text(stringResource(I18nR.string.morse_unsupported), color = MaterialTheme.colorScheme.error)
            Text(morseCode, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onPlayMorse(morseCode, false) },
                    enabled = isMorsePlaying || morseCode.isNotBlank(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(if (isMorsePlaying) stringResource(I18nR.string.hc_stop) else stringResource(I18nR.string.hc_send))
                }
                Button(
                    onClick = onSos,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("morse-sos"),
                ) {
                    Text(stringResource(I18nR.string.app_polish_sos))
                }
            }
        }
        MorseDecoderCard()
        Spacer(Modifier.height(8.dp))
    }
}

private suspend fun playSiren(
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
                    Toast.makeText(context, "Microphone permission required for audio Morse decoding", Toast.LENGTH_SHORT).show()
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .telosTechCard(borderColor = Color(0xFF00E676), alpha = 0.4f)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TelosDotMatrixText(stringResource(I18nR.string.app_polish_morse), fontSize = 10.sp, color = Color(0xFF00E676))
        Text(
            stringResource(I18nR.string.morse_language_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { if (isAudioDecoding) stopDecoder() else startAudioDecoder() },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (isAudioDecoding) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            ) {
                Text(if (isAudioDecoding) stringResource(I18nR.string.hc_stop) else stringResource(I18nR.string.morse_sound))
            }
            Button(
                onClick = { if (isOpticalDecoding) stopOpticalDecoder() else startOpticalDecoder() },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (isOpticalDecoding) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            ) {
                Text(if (isOpticalDecoding) stringResource(I18nR.string.hc_stop) else stringResource(I18nR.string.morse_light))
            }
            OutlinedButton(
                onClick = {
                    if (decodedMorse.isNotBlank()) {
                        decodedMorse = ""
                        decodedText = ""
                    }
                },
                enabled = decodedMorse.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(I18nR.string.hc_clear))
            }
        }
        if (decodedMorse.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(I18nR.string.app_polish_morse), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        decodedMorse,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(I18nR.string.app_polish_message), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        decodedText.ifBlank { "—" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
