package de.mm20.launcher2.ui.tools

import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.layout.UiRadius
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt
import kotlinx.coroutines.*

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
fun FlashlightScreen() {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    val cameraManager = remember { context.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    val cameraId = remember {
        try {
            val ids = cameraManager.cameraIdList
            ids.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    var isTorchOn by remember { mutableStateOf(false) }
    var targetMode by rememberSaveable { mutableStateOf(if (cameraId == null) FlashlightTarget.Screen else FlashlightTarget.Flash) }

    var screenBrightness by remember { mutableFloatStateOf(1.0f) }
    var selectedScreenColor by remember { mutableStateOf(Color.White) }
    var isScreenFlashOn by remember { mutableStateOf(false) }

    // Fraction of maxStrength in 0f..1f (see normalize fix in LaunchedEffect below).
    var torchStrength by remember { mutableFloatStateOf(1f) }
    var maxStrength by remember { mutableIntStateOf(1) }

    var outputMode by rememberSaveable { mutableStateOf(FlashlightOutputMode.LightAndSound) }
    var strobeFreqHz by remember { mutableFloatStateOf(0f) }
    var morseText by rememberSaveable { mutableStateOf("SOS") }
    var isMorsePlaying by remember { mutableStateOf(false) }

    var isSirenPlaying by remember { mutableStateOf(false) }
    var sirenAlternatingColors by remember { mutableStateOf(true) }

    var morseJob by remember { mutableStateOf<Job?>(null) }
    var strobeJob by remember { mutableStateOf<Job?>(null) }
    var sirenJob by remember { mutableStateOf<Job?>(null) }

    val toneGenerator = remember {
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 100) } catch (_: Exception) { null }
    }

    LaunchedEffect(toneGenerator) { if (toneGenerator == null) outputMode = FlashlightOutputMode.LightOnly }

    DisposableEffect(isMorsePlaying, isScreenFlashOn, isSirenPlaying) {
        val active = isMorsePlaying || isScreenFlashOn || isSirenPlaying
        val alreadyKept = activity?.window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        if (active) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { if (active && !alreadyKept) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(activity) {
        val previousStream = activity?.volumeControlStream ?: AudioManager.USE_DEFAULT_STREAM_TYPE
        activity?.volumeControlStream = AudioManager.STREAM_MUSIC
        onDispose { activity?.volumeControlStream = previousStream }
    }

    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation
            ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        onDispose {
            activity?.requestedOrientation = previous
        }
    }

    // Hardware Torch Strength (Dimming) API 33+ — default to saved or full brightness instead of dimmest level 1
    LaunchedEffect(cameraId) {
        if (cameraId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val chars = cameraManager.getCameraCharacteristics(cameraId)
                maxStrength = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                // BUGFIX: savedStrength() returns a strength LEVEL (1..maxStrength), not a
                // 0f..1f fraction. Normalize it; previously a saved level > 1 was stored as a
                // fraction > 1 and every later level computation overshot maxStrength.
                torchStrength = (FlashlightPowerTools.savedStrength(context, maxStrength) /
                    maxStrength.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            } catch (_: Exception) {}
        }
    }

    fun setHardwareTorch(on: Boolean, strengthLevel: Int = 1) {
        if (cameraId == null) return
        try {
            if (on) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrength > 1) {
                    cameraManager.turnOnTorchWithStrengthLevel(cameraId, strengthLevel.coerceIn(1, maxStrength))
                } else {
                    cameraManager.setTorchMode(cameraId, true)
                }
            } else {
                cameraManager.setTorchMode(cameraId, false)
            }
        } catch (_: Exception) {
            if (targetMode == FlashlightTarget.Flash) isTorchOn = false
        }
    }

    val originalBrightness = remember(activity) { activity?.window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    fun applyScreenBrightness(brightness: Float) {
        activity?.window?.attributes = activity?.window?.attributes?.apply {
            screenBrightness = if (brightness == WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) originalBrightness else brightness.coerceIn(0.01f, 1.0f)
        }
    }

    var signalGeneration by remember { mutableIntStateOf(0) }
    fun stopSignals() {
        signalGeneration++
        morseJob?.cancel(); strobeJob?.cancel(); sirenJob?.cancel()
        toneGenerator?.stopTone()
        setHardwareTorch(false)
        isTorchOn = false; isScreenFlashOn = false
        isMorsePlaying = false; isSirenPlaying = false; strobeFreqHz = 0f
        applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
    }

    fun startMorse(code: String, repeat: Boolean) {
        stopSignals()
        if (code.isBlank()) return
        val generation = signalGeneration
        val mode = outputMode
        val target = targetMode
        val screen = mode != FlashlightOutputMode.SoundOnly && target != FlashlightTarget.Flash
        isMorsePlaying = true
        val previous = morseJob
        morseJob = scope.launch {
            previous?.join()
            isMorsePlaying = true
            try {
                if (screen) applyScreenBrightness(screenBrightness)
                val pulses = withContext(Dispatchers.Default) { MorseCodec.pulses(code) }
                do {
                    for (pulse in pulses) {
                        ensureActive()
                        if (mode != FlashlightOutputMode.SoundOnly) {
                            if (target != FlashlightTarget.Screen) setHardwareTorch(pulse.on)
                            if (screen) isScreenFlashOn = pulse.on
                        }
                        if (mode != FlashlightOutputMode.LightOnly) {
                            if (pulse.on) toneGenerator?.startTone(ToneGenerator.TONE_DTMF_0)
                            else toneGenerator?.stopTone()
                        }
                        delay(pulse.units * 100L)
                    }
                    toneGenerator?.stopTone(); setHardwareTorch(false); isScreenFlashOn = false
                    if (repeat) delay(700L)
                } while (repeat && isActive)
            } finally {
                if (generation == signalGeneration) {
                    toneGenerator?.stopTone(); setHardwareTorch(false)
                    isScreenFlashOn = false; isMorsePlaying = false
                    applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                }
            }
        }
    }

    // Auto-switch Light Target Sources
    fun switchLightTarget(newTarget: FlashlightTarget) {
        targetMode = newTarget
        if (isTorchOn) {
            // Turn off camera flash if not needed
            if (newTarget != FlashlightTarget.Flash && newTarget != FlashlightTarget.Both) {
                setHardwareTorch(false)
            } else {
                setHardwareTorch(true, (torchStrength * maxStrength).roundToInt().coerceAtLeast(1))
            }

            // Turn off screen light if not needed
            if (newTarget != FlashlightTarget.Screen && newTarget != FlashlightTarget.Both) {
                applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                isScreenFlashOn = false
            } else {
                applyScreenBrightness(screenBrightness)
                isScreenFlashOn = true
            }
        }
    }

    fun togglePower() {
        val on = !isTorchOn
        stopSignals()
        isTorchOn = on
        if (targetMode == FlashlightTarget.Flash || targetMode == FlashlightTarget.Both) {
            setHardwareTorch(isTorchOn, (torchStrength * maxStrength).roundToInt().coerceAtLeast(1))
        }
        if (targetMode == FlashlightTarget.Screen || targetMode == FlashlightTarget.Both) {
            if (isTorchOn) {
                applyScreenBrightness(screenBrightness)
                isScreenFlashOn = true
            } else {
                applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                isScreenFlashOn = false
            }
        }
    }

    fun startStrobe(hz: Float) {
        stopSignals()
        strobeFreqHz = hz
        if (hz > 0f) {
            isTorchOn = false
            strobeJob = scope.launch {
                val intervalMs = (1000f / hz / 2f).toLong().coerceAtLeast(20L)
                var state = false
                while (isActive) {
                    state = !state
                    if (targetMode == FlashlightTarget.Flash || targetMode == FlashlightTarget.Both) {
                        setHardwareTorch(state)
                    }
                    delay(intervalMs)
                }
            }
        } else setHardwareTorch(false)
    }

    fun toggleSiren() {
        if (isSirenPlaying) {
            sirenJob?.cancel()
            isSirenPlaying = false
            setHardwareTorch(false)
            applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        } else {
            stopSignals()
            isSirenPlaying = true
            sirenJob = scope.launch {
                playSiren(
                    target = targetMode,
                    alternating = sirenAlternatingColors,
                    toneGenerator = toneGenerator,
                    setTorch = { setHardwareTorch(it) }
                )
                isSirenPlaying = false
            }
        }
    }

    fun startSos() {
        morseText = "SOS"
        startMorse("... --- ...", true)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        fun stopOutputs() {
            signalGeneration++
            strobeJob?.cancel()
            morseJob?.cancel()
            sirenJob?.cancel()
            toneGenerator?.stopTone()
            setHardwareTorch(false)
            applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            isTorchOn = false
            isScreenFlashOn = false
            isMorsePlaying = false
            isSirenPlaying = false
            strobeFreqHz = 0f
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stopOutputs()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopOutputs()
            strobeJob?.cancel()
            morseJob?.cancel()
            sirenJob?.cancel()
            toneGenerator?.release()
            setHardwareTorch(false)
            applyScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }

    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Fullscreen Screen Light Overlay
    if (isScreenFlashOn || (isMorsePlaying && outputMode != FlashlightOutputMode.SoundOnly && targetMode != FlashlightTarget.Flash)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isScreenFlashOn) selectedScreenColor else Color.Black)
                .clickable { stopSignals() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(I18nR.string.app_polish_exit_light),
                color = if (isScreenFlashOn && selectedScreenColor == Color.White) Color.Black else Color.White,
                style = MaterialTheme.typography.titleMedium
            )
        }
        return
    }

    val isActive = isTorchOn || isScreenFlashOn
    val isSignalActive = isMorsePlaying || isSirenPlaying || strobeFreqHz > 0f

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)
                    ) {
                        Text(
                            text = stringResource(I18nR.string.telos_flashlight_app_label),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (isActive || isSignalActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (isActive || isSignalActive) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        ) {
                            Text(
                                text = if (isActive || isSignalActive) {
                                    stringResource(I18nR.string.net_hub_state_on)
                                } else {
                                    stringResource(I18nR.string.hc_off)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                modifier = Modifier.padding(
                                    horizontal = UiSpacing.Medium,
                                    vertical = UiSpacing.XSmall
                                )
                            )
                        }
                    }
                },
                navigationIcon = {
                    val canShowBack = de.mm20.launcher2.ui.component.scaffold.rememberCanShowTelosBackButton()
                    val navigateBack = de.mm20.launcher2.ui.component.scaffold.rememberTelosNavigateBack()
                    if (canShowBack) {
                        IconButton(onClick = navigateBack) {
                            Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                },
                actions = {
                    var showFontDialog by remember { mutableStateOf(false) }
                    if (showFontDialog) {
                        de.mm20.launcher2.ui.component.PerAppFontScaleDialog(
                            appKey = "flashlight",
                            appName = stringResource(I18nR.string.telos_flashlight_app_label),
                            onDismiss = { showFontDialog = false }
                        )
                    }
                    IconButton(onClick = { showFontDialog = true }) {
                        Icon(painterResource(BaseR.drawable.settings_24px), contentDescription = stringResource(I18nR.string.per_app_font_size), tint = MaterialTheme.colorScheme.onSurface)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = Color.Transparent
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .testTag("flashlight-controls")
                .fillMaxSize()
                .padding(padding)
        ) {
            val sideBySide = AdaptiveLayoutPolicy.sideBySide(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale)

            @Composable
            fun ActiveSignalBanner() {
                if (!isSignalActive) return
                Surface(
                    shape = RoundedCornerShape(UiRadius.Large),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(
                            start = UiSpacing.Content,
                            end = UiSpacing.Small,
                            top = UiSpacing.Small,
                            bottom = UiSpacing.Small
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium)
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    isMorsePlaying -> I18nR.string.flashlight_active_morse
                                    isSirenPlaying -> I18nR.string.flashlight_active_siren
                                    else -> I18nR.string.flashlight_active_strobe
                                }
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                stopSignals()
                            },
                            modifier = Modifier.heightIn(min = UiSpacing.TouchTarget)
                        ) {
                            Text(stringResource(I18nR.string.hc_stop))
                        }
                    }
                }
            }

            @Composable
            fun PowerSection(modifier: Modifier = Modifier) {
                val glowAlpha by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0f,
                    label = "flashlightGlow"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    label = "flashlightPowerColor"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isActive) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "flashlightPowerContentColor"
                )
                val actionLabel = stringResource(
                    if (isActive) I18nR.string.flashlight_tap_to_turn_off
                    else I18nR.string.flashlight_tap_to_turn_on
                )
                val stateLabel = stringResource(
                    if (isActive) I18nR.string.net_hub_state_on else I18nR.string.hc_off
                )

                Column(
                    modifier = modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        // Soft glow rings, primary at low alpha, only while on.
                        Box(
                            modifier = Modifier
                                .size(204.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.07f * glowAlpha))
                        )
                        Box(
                            modifier = Modifier
                                .size(182.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f * glowAlpha))
                        )
                        Box(
                            modifier = Modifier
                                .size(160.dp)
                                .clip(CircleShape)
                                .background(containerColor)
                                .clickable(role = Role.Button) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    togglePower()
                                }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = actionLabel
                                    stateDescription = stateLabel
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(BaseR.drawable.power_settings_new_24px),
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = contentColor
                            )
                        }
                    }
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            @OptIn(ExperimentalMaterial3Api::class)
            @Composable
            fun ControlsSection(modifier: Modifier = Modifier) {
                val targets = FlashlightTarget.entries.filter {
                    cameraId != null || it == FlashlightTarget.Screen
                }
                val showTorchSlider = targetMode != FlashlightTarget.Screen && maxStrength > 1
                val showScreenSlider = !showTorchSlider && targetMode != FlashlightTarget.Flash

                Column(
                    modifier = modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.Large)
                ) {
                    // Light source: Flash / Screen / Both (Flash and Both hidden without a camera flash).
                    if (targets.size > 1) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            targets.forEachIndexed { index, target ->
                                SegmentedButton(
                                    selected = targetMode == target,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        stopSignals()
                                        switchLightTarget(target)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index, targets.size),
                                    modifier = Modifier.heightIn(min = UiSpacing.TouchTarget)
                                ) {
                                    Text(
                                        text = stringResource(
                                            when (target) {
                                                FlashlightTarget.Flash -> I18nR.string.flashlight_target_flash
                                                FlashlightTarget.Screen -> I18nR.string.flashlight_target_screen
                                                FlashlightTarget.Both -> I18nR.string.flashlight_target_both
                                            }
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Brightness: torch strength when the flash is in use and the hardware
                    // supports levels, otherwise screen brightness for Screen/Both.
                    if (showTorchSlider || showScreenSlider) {
                        Surface(
                            shape = RoundedCornerShape(UiRadius.Large),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(UiSpacing.Content),
                                verticalArrangement = Arrangement.spacedBy(UiSpacing.Small)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (showTorchSlider) I18nR.string.flashlight_torch_brightness
                                            else I18nR.string.flashlight_screen_brightness
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val fraction = if (showTorchSlider) torchStrength else screenBrightness
                                    Text(
                                        text = "${(fraction.coerceIn(0f, 1f) * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.titleSmall.tabularNumbers(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (showTorchSlider) {
                                    Slider(
                                        value = torchStrength.coerceIn(0f, 1f),
                                        onValueChange = { value ->
                                            torchStrength = value
                                            if (isTorchOn) {
                                                setHardwareTorch(
                                                    true,
                                                    (value * maxStrength).roundToInt().coerceAtLeast(1)
                                                )
                                            }
                                        },
                                        onValueChangeFinished = {
                                            // Persist as a strength LEVEL, matching savedStrength().
                                            FlashlightPowerTools.saveStrength(
                                                context,
                                                (torchStrength * maxStrength).roundToInt()
                                                    .coerceIn(1, maxStrength).toFloat()
                                            )
                                        },
                                        valueRange = (1f / maxStrength.coerceAtLeast(1))..1f,
                                        steps = (maxStrength - 2).coerceAtLeast(0),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Slider(
                                        value = screenBrightness.coerceIn(0f, 1f),
                                        onValueChange = { value ->
                                            screenBrightness = value
                                            if (isTorchOn) applyScreenBrightness(value)
                                        },
                                        valueRange = 0.05f..1f,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    // Screen light color.
                    if (targetMode != FlashlightTarget.Flash) {
                        Surface(
                            shape = RoundedCornerShape(UiRadius.Large),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(UiSpacing.Content),
                                verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium)
                            ) {
                                Text(
                                    text = stringResource(I18nR.string.flashlight_screen_color),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)
                                ) {
                                    SCREEN_COLORS.forEach { (name, color) ->
                                        val selected = selectedScreenColor == color
                                        val colorLabel = stringResource(
                                            when (name) {
                                                "Red" -> I18nR.string.flashlight_color_red
                                                "Blue" -> I18nR.string.flashlight_color_blue
                                                "Amber" -> I18nR.string.flashlight_color_amber
                                                "Green" -> I18nR.string.flashlight_color_green
                                                else -> I18nR.string.flashlight_color_white
                                            }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(UiSpacing.TouchTarget)
                                                .clip(CircleShape)
                                                .clickable(role = Role.RadioButton) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    selectedScreenColor = color
                                                }
                                                .semantics(mergeDescendants = true) {
                                                    contentDescription = colorLabel
                                                    this.selected = selected
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(color)
                                                    .then(
                                                        if (selected) {
                                                            Modifier.border(
                                                                width = 2.dp,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                shape = CircleShape
                                                            )
                                                        } else {
                                                            Modifier.border(
                                                                width = 1.dp,
                                                                color = MaterialTheme.colorScheme.outlineVariant,
                                                                shape = CircleShape
                                                            )
                                                        }
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        painter = painterResource(BaseR.drawable.check_24px),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp),
                                                        tint = if (color == Color.White || color == Color(0xFFFFBF00)) {
                                                            Color.Black
                                                        } else {
                                                            Color.White
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Signal modes, 2x2. Strobe/Morse/Siren open the advanced sheet;
                    // SOS starts repeating immediately.
                    Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium)) {
                        Text(
                            text = stringResource(I18nR.string.flashlight_modes),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium)
                        ) {
                            ModeCard(
                                title = stringResource(I18nR.string.flashlight_mode_strobe),
                                subtitle = stringResource(I18nR.string.flashlight_mode_strobe_desc),
                                highlighted = strobeFreqHz > 0f,
                                modifier = Modifier.weight(1f)
                            ) { showAdvanced = true }
                            ModeCard(
                                title = stringResource(I18nR.string.flashlight_mode_morse),
                                subtitle = stringResource(I18nR.string.flashlight_mode_morse_desc),
                                highlighted = isMorsePlaying,
                                modifier = Modifier.weight(1f)
                            ) { showAdvanced = true }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(UiSpacing.Medium)
                        ) {
                            ModeCard(
                                title = stringResource(I18nR.string.flashlight_mode_siren),
                                subtitle = stringResource(I18nR.string.flashlight_mode_siren_desc),
                                highlighted = isSirenPlaying,
                                modifier = Modifier.weight(1f)
                            ) { showAdvanced = true }
                            ModeCard(
                                title = stringResource(I18nR.string.flashlight_mode_sos),
                                subtitle = stringResource(I18nR.string.flashlight_mode_sos_desc),
                                highlighted = isMorsePlaying,
                                emphasized = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                startSos()
                            }
                        }
                    }
                }
            }

            if (sideBySide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(UiSpacing.Content),
                    horizontalArrangement = Arrangement.spacedBy(UiSpacing.Large)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        PowerSection()
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(UiSpacing.Large)
                    ) {
                        ActiveSignalBanner()
                        ControlsSection()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(UiSpacing.Content),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.Large)
                ) {
                    ActiveSignalBanner()
                    PowerSection()
                    ControlsSection()
                }
            }

            if (showAdvanced) {
                TelosBottomSheet(
                    onDismissRequest = { showAdvanced = false },
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    FlashlightAdvancedSheet(
                        outputMode = outputMode,
                        onOutputMode = { stopSignals(); outputMode = it },
                        toneGeneratorReady = toneGenerator != null,
                        morseText = morseText,
                        onMorseText = { morseText = it.take(2000) },
                        isMorsePlaying = isMorsePlaying,
                        onPlayMorse = { code, repeat -> if (isMorsePlaying) stopSignals() else startMorse(code, repeat) },
                        onSos = { startSos() },
                        strobeFreqHz = strobeFreqHz,
                        onStrobe = { hz -> startStrobe(hz) },
                        isSirenPlaying = isSirenPlaying,
                        sirenAlternatingColors = sirenAlternatingColors,
                        onSirenAlternating = { sirenAlternatingColors = it },
                        onSiren = { toggleSiren() },
                        stopSignals = { stopSignals() },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeCard(
    title: String,
    subtitle: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(UiRadius.Large),
        color = when {
            highlighted || emphasized -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (highlighted || emphasized) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier.heightIn(min = 88.dp)
    ) {
        Column(
            modifier = Modifier.padding(UiSpacing.Content),
            verticalArrangement = Arrangement.spacedBy(UiSpacing.XSmall)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (highlighted || emphasized) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
