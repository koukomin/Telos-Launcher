package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraVideoRecoveryStore

import de.mm20.launcher2.services.camera.zoomStops

import de.mm20.launcher2.services.camera.rawBracket
import de.mm20.launcher2.services.camera.CameraCode
import de.mm20.launcher2.services.camera.CameraRawCapture
import de.mm20.launcher2.services.camera.CameraVideoMode
import de.mm20.launcher2.services.camera.CameraVideoOptions
import de.mm20.launcher2.services.camera.CameraVideoQuality
import de.mm20.launcher2.services.camera.CameraVideoSupport
import de.mm20.launcher2.services.camera.NativeCamera
import de.mm20.launcher2.services.camera.CameraSessionToken

import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.AppPermissionSettingsButton
import de.mm20.launcher2.ui.component.openPermissionSettings
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import de.mm20.launcher2.services.camera.CameraExtensionModes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.foundation.selection.selectableGroup
import de.mm20.launcher2.ui.layout.UiRadius
import de.mm20.launcher2.ui.layout.UiSpacing
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlin.math.roundToInt
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import de.mm20.launcher2.ui.component.tabularNumbers
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.media.photos.photoFilterLabels
import de.mm20.launcher2.ui.media.photos.photoFilterMatrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

/**
 * Fixed chrome colours for an arbitrary camera preview, not wallpaper/theme colours.
 * Keep the same white ink, black scrim and amber emphasis for status/control readability.
 */
private object CameraPreviewOverlayPalette {
    val ink = Color.White
    val backing = Color.Black
    val attention = Color(0xFFFFC047)
}

@Serializable data object CameraRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(onFoodBarcode: ((String) -> Unit)? = null) {
    val density = LocalDensity.current.density
    val cameraDensity = remember(density) { cameraControlDensity(density) }
    val base = MaterialTheme.typography
    val compact = remember(base) {
        base.copy(
            titleLarge = base.titleLarge.copy(fontSize = 17.sp, lineHeight = 22.sp),
            titleMedium = base.titleMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
            bodyLarge = base.bodyLarge.copy(fontSize = 14.sp, lineHeight = 19.sp),
            bodyMedium = base.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
            labelLarge = base.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp),
            labelMedium = base.labelMedium.copy(fontSize = 11.sp, lineHeight = 15.sp),
            labelSmall = base.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
        )
    }
    CompositionLocalProvider(LocalDensity provides cameraDensity) {
        MaterialTheme(typography = compact) { CameraContent(onFoodBarcode) }
    }
}

// INVARIANT: camera text stays fixed while screen density and touch targets follow the device.
fun cameraControlDensity(density: Float): Density = Density(density, fontScale = 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CameraContent(onFoodBarcode: ((String) -> Unit)?) {
    val scanner: DocumentScannerViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val scanPages by scanner.pages.collectAsStateWithLifecycle()
    val scanBusy by scanner.busy.collectAsStateWithLifecycle()
    var scanMode by remember { mutableStateOf(false) }
    var reviewScan by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val commsSettings: de.mm20.launcher2.preferences.comms.CommsSettings = koinInject()
    val disabledApps by remember(commsSettings) { commsSettings.disabledVirtualApps }.collectAsStateWithLifecycle(initialValue = null)
    val owner = LocalLifecycleOwner.current
    val backStack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    val preferences = remember { context.getSharedPreferences("native_camera", 0) }
    var permission by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var front by remember { mutableStateOf(false) }
    var lensId by remember(front) { mutableStateOf<String?>(null) }
    val foodScanner = onFoodBarcode != null
    var mode by rememberSaveable(foodScanner) {
        mutableIntStateOf(if (foodScanner) NativeCamera.MODE_CODE else NativeCamera.MODE_PHOTO)
    }
    val codeMode = mode == NativeCamera.MODE_CODE
    var scanTorch by remember { mutableStateOf(false) }
    LaunchedEffect(codeMode) { if (!codeMode) scanTorch = false }
    var ready by remember { mutableStateOf(false) }
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val captures = remember(owner, front, mode, lensId) { CameraSessionToken() }
    var supported by remember { mutableStateOf(emptySet<Int>()) }
    var settings by remember { mutableStateOf(false) }
    var colorLut by remember { mutableStateOf<CameraColorLut?>(null) }
    var burstHdr by remember(front, lensId, mode) { mutableStateOf(false) }
    var grid by remember { mutableStateOf(preferences.getBoolean("grid", false)) }
    var histogram by remember { mutableStateOf(false) }
    var exposureWarnings by remember { mutableStateOf(preferences.getBoolean("preview_exposure_warnings", true)) }
    var flash by remember { mutableStateOf(false) }
    var discreet by remember { mutableStateOf(false) }
    var videoOptions by remember { mutableStateOf(CameraVideoOptions(
        CameraVideoQuality.fromPreference(preferences.getString("video_quality", null)),
        preferences.getInt("video_fps", 0),
        preferences.getBoolean("video_cinematic", false),
        preferences.getBoolean("video_hevc", false),
    )) }
    var videoMode by rememberSaveable { mutableStateOf(CameraVideoMode.Standard) }
    var timeSpeed by rememberSaveable { mutableIntStateOf(10) }
    var creativeVideoQuality by rememberSaveable { mutableStateOf(CameraVideoQuality.FHD) }
    val currentVideoOptions = videoOptions.copy(
        mode = videoMode,
        quality = if (videoMode == CameraVideoMode.Standard) videoOptions.quality else creativeVideoQuality,
        timelapseSpeed = timeSpeed,
    )
    var videoSupport by remember { mutableStateOf(CameraVideoSupport()) }
    val windowSize = LocalWindowInfo.current.containerSize
    val landscapeVideo = windowSize.width > windowSize.height
    var framing by remember { mutableStateOf(CameraPhotoFraming.fromPreference(preferences.getString("photo_framing", null))) }
    fun setFraming(value: CameraPhotoFraming) {
        framing = value
        preferences.edit().putString("photo_framing", value.name).apply()
    }
    var macro by rememberSaveable { mutableStateOf(false) }
    var photoEffect by rememberSaveable { mutableStateOf(CameraPhotoEffect.None) }
    var tiltFocusY by rememberSaveable { mutableFloatStateOf(.5f) }
    var photoFilter by remember { mutableIntStateOf(preferences.getInt("photo_filter", 0).coerceIn(photoFilterLabels.indices)) }
    var highResolution by remember { mutableStateOf(preferences.getBoolean("photo_high_resolution", false)) }
    var watermarkEnabled by remember { mutableStateOf(preferences.getBoolean("photo_watermark", false)) }
    var watermark by remember { mutableStateOf(preferences.getString("photo_watermark_text", DEFAULT_CAMERA_WATERMARK) ?: DEFAULT_CAMERA_WATERMARK) }
    var keepExif by remember { mutableStateOf(preferences.getBoolean("exif", true)) }
    var audio by remember { mutableStateOf(true) }
    var format by remember { mutableStateOf(preferences.getString("format", "JPEG") ?: "JPEG") }
    var timer by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var exportingVideo by remember { mutableStateOf(false) }
    var bins by remember { mutableStateOf(emptyList<Float>()) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var aeLock by remember { mutableStateOf(false) }
    var holdAf by remember(front, mode, lensId) { mutableStateOf(false) }
    var lastFocusPoint by remember(front, mode, lensId, windowSize) { mutableStateOf<Offset?>(null) }
    var whiteBalance by remember { mutableIntStateOf(android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE_AUTO) }
    var manual by remember(front, mode, lensId) { mutableStateOf(false) }
    var focusDiopters by remember(front, mode, lensId, manual) { mutableStateOf<Float?>(null) }
    var iso by remember { mutableFloatStateOf(100f) }
    var shutter by remember { mutableFloatStateOf(10f) }
    var exposure by remember { mutableFloatStateOf(0f) }
    var rebind by remember { mutableIntStateOf(0) }
    var faceTrigger by remember { mutableStateOf(false) }
    var motionTrigger by remember { mutableStateOf(false) }
    var geotag by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf(false) }
    var panorama by remember { mutableStateOf(false) }
    val slices = remember { mutableStateListOf<android.net.Uri>() }
    var captureJob by remember { mutableStateOf<Job?>(null) }
    var webcamUrl by remember { mutableStateOf<String?>(null) }
    var webcamStarting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val videoRecovery = remember(context.applicationContext) { CameraVideoRecoveryStore.forContext(context) }
    var recoveryCount by remember { mutableIntStateOf(0) }
    var showVideoRecovery by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(resumed, videoRecovery) {
        if (resumed) recoveryCount = withContext(Dispatchers.IO) { videoRecovery.entries().size }
    }
    var lastPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var detectedCode by remember { mutableStateOf<CameraCode?>(null) }
    val preview = remember { NativeCamera.createPreview(context) }
    val camera = remember(owner) { NativeCamera(context, owner) }
    val captureLocks by camera.locks.collectAsStateWithLifecycle()
    fun setFocusHold(enabled: Boolean) {
        if (!enabled) {
            holdAf = false
            camera.releaseFocusHold()
            return
        }
        if (!ready || manual || !camera.afHoldAvailable || busy || recording) return
        val point = lastFocusPoint?.takeIf {
            it.x in 0f..preview.width.toFloat() && it.y in 0f..preview.height.toFloat()
        } ?: Offset(preview.width / 2f, preview.height / 2f)
        fun failed() {
            holdAf = false
            camera.releaseFocusHold()
            Toast.makeText(context, I18nR.string.camera_ui_af_hold_failed, Toast.LENGTH_SHORT).show()
        }
        holdAf = true
        if (!camera.holdFocus(preview, point.x, point.y, ::failed)) failed()
    }
    fun selectManual(enabled: Boolean) {
        if (enabled && holdAf) setFocusHold(false)
        if (enabled && !manual) {
            camera.meter.value?.let { (sensitivity, duration) ->
                camera.isoRange?.let { iso = it.clamp(sensitivity).toFloat() }
                camera.exposureRange?.let { shutter = it.clamp(duration) / 1_000_000f }
            }
        }
        manual = enabled
    }
    var webcam by remember { mutableStateOf<CameraWebcam?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    fun requestPermission() {
        permissions.launch(buildList { add(Manifest.permission.CAMERA); if (!codeMode && Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE) }.toTypedArray())
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> audio = granted }
    fun error(value: String) { busy = false; recording = false; exportingVideo = false; message = context.getString(I18nR.string.camera_native_failed, value) }
    val importLut = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                colorLut = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { CameraColorLut.read(it) }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) { message = context.getString(I18nR.string.camera_native_failed, ".cube") }
        }
    }
    fun saved() { busy = false; recording = false; exportingVideo = false; Toast.makeText(context, I18nR.string.camera_native_saved, Toast.LENGTH_SHORT).show() }
    fun canFinish(token: Any) =
        captures.accepts(token) && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    DisposableEffect(camera, captures) {
        onDispose { captures.invalidate() }
    }
    DisposableEffect(camera) {
        onDispose { webcam?.close(); webcam = null; camera.close() }
    }
    val currentCaptures by rememberUpdatedState(captures)
    DisposableEffect(owner, camera) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    permission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    resumed = false
                    detectedCode = null
                    scanTorch = false
                    currentCaptures.invalidate()
                    ready = false
                    bins = emptyList()
                    holdAf = false
                    lastFocusPoint = null
                    captureJob?.cancel()
                    countdown = 0
                    webcam?.close()
                    webcam = null
                    webcamUrl = null
                    camera.unbind()
                    recording = false
                    exportingVideo = false
                    busy = false
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val usePhotoOptions = !codeMode && mode != NativeCamera.MODE_VIDEO && !scanMode && !raw && !panorama
    val highResolutionActive = usePhotoOptions && highResolution
    val activePhotoEffect = if (usePhotoOptions) photoEffect else CameraPhotoEffect.None
    val macroActive = usePhotoOptions && macro
    val previewFilter = if (usePhotoOptions) photoFilter else 0
    val previewLut = if (usePhotoOptions) colorLut else null
    LaunchedEffect(preview, previewLut, previewFilter) {
        if (Build.VERSION.SDK_INT >= 33) {
            val effect = withContext(Dispatchers.Default) { previewLut?.let { runCatching { cameraLutPreview(it) }.getOrNull() } }
            val filter = if (previewFilter == 0) null else android.graphics.RenderEffect.createColorFilterEffect(
                android.graphics.ColorMatrixColorFilter(photoFilterMatrix(previewFilter)))
            preview.setRenderEffect(if (effect != null && filter != null) android.graphics.RenderEffect.createChainEffect(effect, filter) else effect ?: filter)
        }
    }
    LaunchedEffect(preview, previewFilter) {
        val paint = if (previewFilter == 0 || Build.VERSION.SDK_INT >= 33) null else android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(photoFilterMatrix(previewFilter))
        }
        preview.setLayerType(if (paint == null) android.view.View.LAYER_TYPE_NONE else android.view.View.LAYER_TYPE_HARDWARE, paint)
    }
    val canFuseRaw = raw && manual && camera.rawHdrAvailable && camera.manualAvailable &&
        camera.exposureRange?.let { rawBracket((shutter * 1_000_000.0).toLong(), it.lower, it.upper) } != null
    var rawHdr by remember(raw, manual, lensId, front, mode) { mutableStateOf(false) }
    var rawExport by remember(rawHdr) { mutableStateOf(false) }
    val burstActive = burstHdr && mode == NativeCamera.MODE_PHOTO && usePhotoOptions && !manual && !flash && !aeLock
    val automaticPhoto = usePhotoOptions && !manual && !flash && !burstActive
    LaunchedEffect(permission, front, mode, rebind, resumed, highResolutionActive, videoOptions, videoMode, creativeVideoQuality, automaticPhoto, lensId) {
        if (!permission || !resumed) return@LaunchedEffect
        ready = false; supported = emptySet(); zoom = 1f; exposure = 0f
        bins = emptyList()
        holdAf = false
        lastFocusPoint = null
        camera.bind(preview, front, mode, highResolutionActive, currentVideoOptions, landscapeVideo, automaticPhoto, lensId,
            onVideoSupport = {
                videoSupport = it
                if ((videoMode == CameraVideoMode.Hyperlapse && !it.stabilization) ||
                    (videoMode == CameraVideoMode.Portrait && !it.portrait)) videoMode = CameraVideoMode.Standard
            }, onReady = {
            supported = it
            if (!camera.manualAvailable) manual = false
            camera.isoRange?.let { iso = it.clamp(iso.toInt()).toFloat() }
            camera.exposureRange?.let { shutter = it.clamp((shutter * 1_000_000.0).toLong()) / 1_000_000f }
            if (!camera.hasFlashUnit()) flash = false
            if (!camera.aeLockAvailable) aeLock = false
            if (whiteBalance !in camera.awbModes) whiteBalance = android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE_AUTO
            if (!camera.faceAvailable) faceTrigger = false
            if (!camera.analysisAvailable) { motionTrigger = false; histogram = false }
            if (!camera.macroAvailable) macro = false
            if (mode != NativeCamera.MODE_PHOTO || !camera.rawAvailable) raw = false
            if (mode != NativeCamera.MODE_PHOTO && mode != NativeCamera.MODE_VIDEO && !codeMode && mode !in it) {
                mode = NativeCamera.MODE_PHOTO
            } else ready = true
        }, onHistogram = { bins = it }, onError = { failure ->
            holdAf = false
            bins = emptyList()
            lensId = null
            if (mode == CameraExtensionModes.HDR || mode == CameraExtensionModes.NIGHT || mode == CameraExtensionModes.BOKEH) {
                mode = NativeCamera.MODE_PHOTO
            }
            error(failure)
        })
    }
    LaunchedEffect(codeMode, ready, scanTorch) {
        if (codeMode && ready && camera.hasFlashUnit()) {
            camera.setTorch(scanTorch)
        }
    }
    LaunchedEffect(manual, macroActive) {
        if ((manual || macroActive) && holdAf) setFocusHold(false)
    }
    LaunchedEffect(manual, iso, shutter, ready, aeLock, whiteBalance, macroActive, codeMode, focusDiopters) {
        if (ready && !codeMode) camera.manual(manual, iso.toInt(), shutter, aeLock && !manual, whiteBalance, macroActive, focusDiopters)
    }
    fun freshLocation(): android.location.Location? {
        if (!geotag || !keepExif || format != "JPEG" || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val manager = context.getSystemService(android.location.LocationManager::class.java)
        return runCatching { manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
            .filter { System.currentTimeMillis() - it.time in 0..600_000 && it.accuracy <= 500f }
            .minByOrNull { it.accuracy } }.getOrNull()
    }
    var retakePage by remember { mutableStateOf<String?>(null) }
    fun capture() {
        if (codeMode || busy || !ready || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (Build.VERSION.SDK_INT <= 28 && !hidden && !raw && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermission(); return
        }
        val token = captures.snapshot()
        if (scanMode) {
            if (scanBusy) return
            val replacement = retakePage
            scanner.prepareCapture(replacement) { file ->
                if (!scanMode || mode != NativeCamera.MODE_PHOTO || !canFinish(token)) {
                    scanner.discardCapture(file)
                    return@prepareCapture
                }
                busy = true
                camera.captureDocument(file, onDone = {
                    if (canFinish(token)) {
                        scanner.acceptCapture(file, replacement); retakePage = null; busy = false; reviewScan = true
                    } else scanner.discardCapture(file)
                }, onError = {
                    if (canFinish(token)) { scanner.failedCapture(file); error(it) }
                    else scanner.discardCapture(file)
                })
            }
            return
        }
        if (mode == NativeCamera.MODE_VIDEO) {
            if (recording) { camera.stopRecording(); return }
            val withAudio = audio && !videoMode.silent
            if (withAudio && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                microphone.launch(Manifest.permission.RECORD_AUDIO); return
            }
            busy = true
            camera.startVideo(
                currentVideoOptions, withAudio, flash,
                onStarted = { if (canFinish(token)) { busy = false; recording = true } },
                onProcessing = { if (canFinish(token)) { recording = false; busy = true; exportingVideo = true } },
                onDone = { if (canFinish(token)) saved() },
                onError = {
                    if (canFinish(token)) {
                        error(it)
                        scope.launch {
                            recoveryCount = withContext(Dispatchers.IO) { videoRecovery.entries().size }
                            if (recoveryCount > 0) showVideoRecovery = true
                        }
                    }
                },
            )
        } else {
            val photoOptions = if (usePhotoOptions) CameraPhotoOptions(
                lut = colorLut,
                aspect = if (framing != CameraPhotoFraming.Standard && preview.width > 0 && preview.height > 0)
                    framing.aspect(preview.width.toFloat() / preview.height) else null,
                watermark = if (watermarkEnabled) watermark else null,
                filter = photoFilter,
                highResolution = highResolutionActive,
                effect = activePhotoEffect,
                focusY = tiltFocusY,
            ) else CameraPhotoOptions()
            busy = true
            captureJob = scope.launch {
                for (second in timer downTo 1) { countdown = second; delay(1000) }
                countdown = 0
                if (!canFinish(token)) return@launch
                val id = camera.cameraId
                if (raw && id != null && camera.rawAvailable) {
                    val rotation = camera.sensorRotationDegrees(preview.display?.rotation ?: 0)
                    val rawExposure = if (manual && camera.manualAvailable) {
                        CameraRawCapture.Exposure(iso.toInt(), (shutter * 1_000_000.0).toLong(), focusDiopters, whiteBalance, canFuseRaw && rawHdr)
                    } else null
                    val export = rawExport && rawExposure?.hdr == true && Build.VERSION.SDK_INT >= 29
                    camera.unbind()
                    try {
                        val queued = withContext(Dispatchers.IO) {
                            val pair = CameraRawCapture.capture(context, id, rotation, rawExposure)
                            if (!export) true else try {
                                RawRenderWorker.enqueue(context.applicationContext, pair.first(), pair.last())
                                true
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                android.util.Log.w("RawRender", "Cannot enqueue optional render", failure)
                                false
                            }
                        }
                        if (canFinish(token)) {
                            saved()
                            if (!queued) message = context.getString(I18nR.string.camera_native_failed, context.getString(I18nR.string.camera_n17_render))
                        }
                    }
                    catch (timedOut: TimeoutCancellationException) { if (canFinish(token)) error(timedOut.message.orEmpty()) }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (failure: Exception) { if (canFinish(token)) error(failure.message.orEmpty()) }
                    finally { if (canFinish(token)) rebind++ }
                } else {
                    val frames = try {
                        val ev = camera.exposureCompensation()
                        if (burstActive && ev != null && ev[0] == 1 && ev[1] > ev[2] && ev[1] < ev[3]) camera.bracketFrames() else emptyList()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        if (cancelled is TimeoutCancellationException && canFinish(token)) error(cancelled.message.orEmpty())
                        throw cancelled
                    } catch (failure: Exception) {
                        if (canFinish(token)) error(failure.message.orEmpty())
                        return@launch
                    }
                    val captureOptions = photoOptions.copy(brackets = frames.drop(1))
                    val captureLocation = freshLocation()
                    camera.capture(format, keepExif, flash, hidden, captureLocation,
                        passthrough = captureOptions.canKeepOriginalJpeg(format, keepExif),
                        brackets = captureOptions.brackets,
                        encode = { source, target -> encodeCameraPhoto(source, target, format, keepExif, captureLocation, captureOptions) },
                        reference = frames.firstOrNull(), onDone = { uri ->
                            if (canFinish(token)) {
                                if (panorama && uri != null) { if (slices.size < 8) slices.add(uri); busy = false } else {
                                    if (!hidden && uri != null) lastPhoto = uri.toString()
                                    saved(); if (hidden) Toast.makeText(context, I18nR.string.camera_native_hidden_saved, Toast.LENGTH_LONG).show()
                                }
                            }
                        }, onError = { failure -> if (canFinish(token)) error(failure) })
                }
            }
        }
    }
    SideEffect {
        val canAnalyze = resumed && ready && !busy && !recording && !reviewScan && !settings &&
            !showVideoRecovery && detectedCode == null
        val standardPhoto = mode == NativeCamera.MODE_PHOTO && !raw && !panorama && !scanMode
        camera.onCode = if (canAnalyze && (codeMode || standardPhoto)) ({ detectedCode = it }) else null
        camera.onFace = if (canAnalyze && standardPhoto && faceTrigger) ({ capture() }) else null
        camera.onMotion = if (canAnalyze && standardPhoto && motionTrigger) ({ capture() }) else null
    }
    if (reviewScan) DocumentScannerDialog(scanner, onDismiss = { reviewScan = false }, onCapture = {
        scanMode = true; raw = false; panorama = false; mode = NativeCamera.MODE_PHOTO; reviewScan = false; retakePage = null
    }, onRetake = { page -> retakePage = page; reviewScan = false })
    detectedCode?.let { code ->
        val action = remember(code) { cameraCodeAction(code) }
        val webAddress = action.web
        TelosDialog(
            scrollableBody = false,
            onDismissRequest = { detectedCode = null },
            containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
            title = { TelosCyberHeading {  Text(stringResource(I18nR.string.camera_scan_code))  } },
            text = { androidx.compose.foundation.text.selection.SelectionContainer {
                Text(action.preview, Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()))
            } },
            confirmButton = { if (action.wifi == null) TextButton(onClick = {
                context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(code.format.name, action.preview))
                detectedCode = null
            }) { Text(stringResource(I18nR.string.hc_copy)) } },
            dismissButton = { FlowRow {
                action.store?.let { url ->
                    TextButton(onClick = {
                        detectedCode = null
                        backStack.add(de.mm20.launcher2.ui.store.StoreDashboardRoute(addUrl = url))
                    }) { Text(stringResource(I18nR.string.hf_store_title)) }
                }
                action.product?.let { barcode ->
                    TextButton(onClick = {
                        detectedCode = null
                        if (onFoodBarcode != null) onFoodBarcode(barcode)
                        else backStack.add(de.mm20.launcher2.ui.fit.FitDashboardRoute(barcode))
                    }) { Text(stringResource(I18nR.string.fit_food_search_title)) }
                }
                action.wifi?.let { network ->
                    TextButton(onClick = {
                        runCatching { context.startActivity(network.intent()) }
                            .onFailure { message = context.getString(I18nR.string.pdft_error_title) }
                        detectedCode = null
                    }) { Text(stringResource(I18nR.string.hc_open)) }
                }
                if (webAddress != null) TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, webAddress)) }
                        .onFailure { message = context.getString(I18nR.string.pdft_error_title) }
                    detectedCode = null
                }) { Text(stringResource(I18nR.string.hc_open)) }
                TextButton(onClick = { detectedCode = null }) { Text(stringResource(I18nR.string.hc_close)) }
            } })
    }
    if (showVideoRecovery) CameraVideoRecoveryDialog(
        store = videoRecovery,
        onCountChanged = { recoveryCount = it },
        onDismiss = { showVideoRecovery = false },
    )
    var toolsOpen by remember { mutableStateOf(false) }
    var evOpen by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = (toolsOpen || evOpen) && !settings && !reviewScan) {
        toolsOpen = false
        evOpen = false
    }
    Scaffold(containerColor = Color.Black, contentColor = Color.White) { padding ->
        if (!permission) {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text(stringResource(I18nR.string.camera_need_permission))
                Button(onClick = ::requestPermission) { Text(stringResource(I18nR.string.hc_allow)) }
                AppPermissionSettingsButton { context.openPermissionSettings() }
            }
        } else BoxWithConstraints(Modifier.fillMaxSize()) {
            val cameraWidth = maxWidth
            val cameraHeight = maxHeight
            val landscape = cameraWidth > cameraHeight
            val turn = cameraEdgeRotation(landscape)
            val upright by androidx.compose.animation.core.animateFloatAsState(
                targetValue = -turn.toFloat(),
                animationSpec = androidx.compose.animation.core.tween(220),
                label = "Camera controls",
            )
            @Composable fun Viewfinder(modifier: Modifier) {
                Box(modifier.background(Color.Black)) {
                    AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
                    if (ready && !codeMode && !discreet && (grid || toolsOpen)) {
                        CameraLevelIndicator(Modifier.align(Alignment.Center))
                    }
                    var marker by remember(ready, mode, front, lensId) { mutableStateOf<Offset?>(null) }
                    var metered by remember(ready, mode, front, lensId) { mutableStateOf<Offset?>(null) }
                    LaunchedEffect(marker, metered) {
                        if (marker != null) { delay(5000); marker = null; metered = null }
                    }
                    Box(Modifier.fillMaxSize().pointerInput(ready) {
                        detectTransformGestures { _, _, scale, _ ->
                            val range = camera.zoomRange()
                            zoom = (zoom * scale).coerceIn(range?.first ?: 1f, range?.second ?: 4f)
                            camera.zoom(zoom)
                        }
                    }.pointerInput(ready, activePhotoEffect, focusDiopters, toolsOpen, evOpen, manual, aeLock, holdAf, windowSize) {
                        detectTapGestures(onLongPress = { target ->
                            if (ready && !toolsOpen && !evOpen && !manual && !aeLock && !holdAf && focusDiopters == null) {
                                val focus = marker ?: Offset(size.width / 2f, size.height / 2f)
                                if (camera.focus(preview, focus.x, focus.y, target.x to target.y)) {
                                    marker = focus
                                    lastFocusPoint = focus
                                    metered = target
                                }
                            }
                        }) {
                            if (toolsOpen || evOpen) {
                                toolsOpen = false
                                evOpen = false
                                return@detectTapGestures
                            }
                            if (ready && !holdAf && focusDiopters == null && camera.focus(preview, it.x, it.y)) {
                                marker = it
                                lastFocusPoint = it
                                metered = null
                            }
                            if (activePhotoEffect == CameraPhotoEffect.TiltShift && size.height > 0) {
                                tiltFocusY = (it.y / size.height).coerceIn(0f, 1f)
                            }
                        }
                    })
                    if (activePhotoEffect == CameraPhotoEffect.TiltShift && !discreet) Canvas(Modifier.fillMaxSize()) {
                        val dashes = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                        for (edge in listOf(tiltFocusY - .12f, tiltFocusY + .12f)) {
                            if (edge in 0f..1f) drawLine(Color.White.copy(alpha = .8f),
                                Offset(0f, size.height * edge), Offset(size.width, size.height * edge),
                                2.dp.toPx(), pathEffect = dashes)
                        }
                    }
                    marker?.let { center ->
                        val focusLabel = stringResource(
                            if (metered != null) I18nR.string.camera_ui_focus_metering
                            else I18nR.string.camera_ui_focus_point)
                        Canvas(Modifier.fillMaxSize().semantics { contentDescription = focusLabel }) {
                            drawCircle(Color.White, 29.dp.toPx(), center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                            drawCircle(Color(0xFFFFAA23), 19.dp.toPx(), metered ?: center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                        }
                    }
                    if (discreet) Box(Modifier.fillMaxSize().background(Color.Black))
                    if (grid && !discreet) Canvas(Modifier.fillMaxSize()) {
                        for (third in 1..2) {
                            drawLine(Color.White.copy(alpha = .5f), Offset(size.width * third / 3f, 0f), Offset(size.width * third / 3f, size.height), 1.dp.toPx())
                            drawLine(Color.White.copy(alpha = .5f), Offset(0f, size.height * third / 3f), Offset(size.width, size.height * third / 3f), 1.dp.toPx())
                        }
                    }
                    if (ready && resumed && mode == NativeCamera.MODE_PHOTO && !discreet) {
                        val histogramLabel = stringResource(I18nR.string.camera_native_histogram)
                        val clipping = remember(bins, exposureWarnings, ready, resumed) {
                            if (exposureWarnings && camera.analysisAvailable) cameraPreviewClipping(bins) else null
                        }
                        val clippingLabel = when {
                            clipping?.shadows == true && clipping?.highlights == true -> I18nR.string.camera_ui_clipping_both
                            clipping?.shadows == true -> I18nR.string.camera_ui_clipping_shadows
                            clipping?.highlights == true -> I18nR.string.camera_ui_clipping_highlights
                            else -> null
                        }
                        val lockLabels = buildList<Int> {
                            if (!manual && camera.aeLockAvailable) {
                                if (captureLocks.aeLocked == true) add(I18nR.string.camera_ui_ae_locked)
                                else if (aeLock) add(I18nR.string.camera_ui_ae_pending)
                            }
                            if (!manual) {
                                when (captureLocks.af) {
                                    NativeCamera.FocusLock.Focused -> add(I18nR.string.camera_ui_af_locked)
                                    NativeCamera.FocusLock.NotFocused -> add(I18nR.string.camera_ui_af_unfocused)
                                    else -> if (holdAf) { add(I18nR.string.camera_ui_af_pending) } else Unit
                                }
                            }
                        }
                        // Preview analysis and capture-result feedback are separate:
                        // the Y histogram cannot establish RAW/sensor saturation.
                        if (histogram && bins.isNotEmpty() || clippingLabel != null || lockLabels.isNotEmpty()) {
                            Column(
                                Modifier.align(Alignment.TopStart)
                                    .padding(start = if (landscape) 64.dp else UiSpacing.Medium,
                                        top = if (landscape) UiSpacing.Small else 56.dp)
                                    .widthIn(max = 200.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (histogram && camera.analysisAvailable && bins.isNotEmpty()) {
                                    Canvas(Modifier.size(128.dp, 56.dp)
                                        .background(CameraPreviewOverlayPalette.backing.copy(alpha = .5f))
                                        .semantics { contentDescription = histogramLabel }) {
                                        bins.forEachIndexed { index, height ->
                                            drawRect(CameraPreviewOverlayPalette.ink.copy(alpha = .8f),
                                                Offset(index * size.width / bins.size, size.height * (1f - height)),
                                                Size(size.width / bins.size, size.height * height))
                                        }
                                    }
                                }
                                clippingLabel?.let { label ->
                                    Text(
                                        stringResource(label), color = CameraPreviewOverlayPalette.attention,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.background(CameraPreviewOverlayPalette.backing.copy(alpha = .76f), RoundedCornerShape(UiRadius.Small))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                                lockLabels.forEach { label ->
                                    Text(
                                        stringResource(label), color = CameraPreviewOverlayPalette.ink,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.background(CameraPreviewOverlayPalette.backing.copy(alpha = .76f), RoundedCornerShape(UiRadius.Small))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (!discreet && (codeMode && ready || detectedCode != null)) Canvas(Modifier.fillMaxSize()) {
                        drawRect(
                            color = if (detectedCode != null) Color(0xFF00FF66) else Color.White,
                            topLeft = Offset(size.width * 0.15f, size.height * 0.25f),
                            size = Size(size.width * 0.7f, size.height * 0.5f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                        )
                    }
                    if (countdown > 0) Text(countdown.toString(), Modifier.align(Alignment.Center), style = MaterialTheme.typography.displayLarge, color = Color.White)
                    message?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()).background(CameraPreviewOverlayPalette.backing.copy(alpha = .64f), RoundedCornerShape(UiRadius.Medium)).padding(horizontal = UiSpacing.Medium, vertical = UiSpacing.Small), style = MaterialTheme.typography.bodyMedium, color = CameraPreviewOverlayPalette.ink) }
                    if (!ready && message == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    if (exportingVideo) Column(
                        Modifier.align(Alignment.Center).background(CameraPreviewOverlayPalette.backing.copy(alpha = .64f), RoundedCornerShape(UiRadius.Medium)).padding(UiSpacing.Content),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(I18nR.string.au_viewer_saving), color = CameraPreviewOverlayPalette.ink)
                    }
                }
            }
            @Composable fun ToolPanel(modifier: Modifier) {
                Column(modifier.padding(horizontal = UiSpacing.Small, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    if (toolsOpen || panorama || evOpen) Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth()
                            .background(Color.Black.copy(alpha = .56f), RoundedCornerShape(UiRadius.Medium))
                            .verticalScroll(rememberScrollState()).padding(
                                start = if (turn == 180) 58.dp else 10.dp,
                                end = if (turn == 0) 58.dp else 10.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val ev = camera.exposureSnapshot()
                        if (evOpen && !manual && ev?.isExposureCompensationSupported == true) {
                            val range = ev.exposureCompensationRange
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("EV ${"%+.1f".format(exposure * ev.exposureCompensationStep.toFloat())}",
                                    style = MaterialTheme.typography.labelMedium.tabularNumbers(), color = Color.White,
                                    maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 64.dp))
                                Slider(exposure, { val index = it.roundToInt(); if (index != exposure.toInt()) { exposure = index.toFloat(); camera.exposure(index) } },
                                    Modifier.weight(1f), valueRange = range.lower.toFloat()..range.upper.toFloat(),
                                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)))
                            }
                        }
                        if (toolsOpen) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                                if (usePhotoOptions && permission) {
                                    var framingMenu by remember { mutableStateOf(false) }
                                    Box {
                                        val framingLabel = stringResource(I18nR.string.camera_ui_framing, cameraFramingLabel(framing))
                                        TextButton(onClick = { framingMenu = true }, enabled = !busy && !recording,
                                            modifier = Modifier.heightIn(min = UiSpacing.TouchTarget)
                                                .semantics { contentDescription = framingLabel },
                                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                            Text(cameraFramingLabel(framing), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        }
                                        TelosDropdownMenu(expanded = framingMenu, onDismissRequest = { framingMenu = false }) {
                                            CameraPhotoFraming.entries.forEach { choice ->
                                                DropdownMenuItem(text = { Text(cameraFramingLabel(choice)) },
                                                    modifier = Modifier.semantics { selectedSemantics = choice == framing },
                                                    onClick = { setFraming(choice); framingMenu = false })
                                            }
                                        }
                                    }
                                }
                                if (!codeMode) IconButton(onClick = { timer = when (timer) { 0 -> 3; 3 -> 5; 5 -> 10; else -> 0 } }, enabled = !recording && !busy, modifier = Modifier.size(UiSpacing.TouchTarget)) {
                                    BadgedBox(badge = { if (timer > 0) Badge { Text(timer.toString()) } }) {
                                        CameraToggleGlyph(BaseR.drawable.timer_24px,
                                            if (timer > 0) stringResource(I18nR.string.camera_ui_timer_on, timer)
                                            else stringResource(I18nR.string.camera_ui_timer_off), timer > 0)
                                    }
                                }
                                IconButton(onClick = { reviewScan = true }, enabled = !busy && !recording, modifier = Modifier.size(UiSpacing.TouchTarget)) {
                                    BadgedBox(badge = { if (scanPages.isNotEmpty()) Badge { Text(scanPages.size.toString()) } }) {
                                        Icon(painterResource(BaseR.drawable.description_24px), stringResource(I18nR.string.camera_scan_pdf), tint = Color.White, modifier = Modifier.size(24.dp))
                                    }
                                }
                                IconButton(onClick = { grid = !grid; preferences.edit().putBoolean("grid", grid).apply() }, modifier = Modifier.size(UiSpacing.TouchTarget)) {
                                    val label = stringResource(I18nR.string.camera_grid)
                                    Canvas(Modifier.size(24.dp).semantics { contentDescription = label; selectedSemantics = grid }) {
                                        val ink = if (grid) Color(0xFFFFBA33) else Color.White
                                        for (i in 1..2) {
                                            val d = size.width * i / 3f
                                            drawLine(ink, Offset(d, 0f), Offset(d, size.height), 1.dp.toPx())
                                            drawLine(ink, Offset(0f, d), Offset(size.width, d), 1.dp.toPx())
                                        }
                                    }
                                }
                            }
                            // Centered and wrapping: modes are never cut off at the right
                            // edge, whatever the locale label lengths are.
                            FlowRow(Modifier.fillMaxWidth().selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(UiSpacing.XSmall, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val modes = buildList<Pair<Int, Int>> {
                                    add(NativeCamera.MODE_VIDEO to I18nR.string.camera_mode_video)
                                    add(NativeCamera.MODE_PHOTO to I18nR.string.camera_mode_photo)
                                    add(NativeCamera.MODE_CODE to I18nR.string.camera_scan_code)
                                    if (CameraExtensionModes.BOKEH in supported) add(CameraExtensionModes.BOKEH to I18nR.string.camera_mode_portrait)
                                    if (CameraExtensionModes.NIGHT in supported) add(CameraExtensionModes.NIGHT to I18nR.string.camera_mode_night)
                                    if (CameraExtensionModes.HDR in supported) add(CameraExtensionModes.HDR to I18nR.string.camera_hdr)
                                }
                                @Composable fun ModeChip(label: String, selected: Boolean, action: () -> Unit) {
                                    val description = if (selected) {
                                        stringResource(I18nR.string.camera_ui_mode_selected, label)
                                    } else label
                                    Surface(
                                        onClick = action, enabled = !recording && !busy,
                                        shape = RoundedCornerShape(UiRadius.Pill),
                                        // Selected mode must read at a glance over the preview, not by text colour alone.
                                        color = if (selected) CameraPreviewOverlayPalette.attention else CameraPreviewOverlayPalette.ink.copy(alpha = .14f),
                                        contentColor = if (selected) Color.Black else Color.White,
                                        modifier = Modifier.heightIn(min = UiSpacing.TouchTarget)
                                            .semantics { selectedSemantics = selected; contentDescription = description },
                                    ) {
                                        Box(Modifier.padding(horizontal = UiSpacing.Medium, vertical = UiSpacing.XSmall),
                                            contentAlignment = Alignment.Center) {
                                            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                modes.forEach { (value, label) ->
                                    ModeChip(stringResource(label), mode == value && !scanMode && !manual) {
                                        manual = false
                                        message = null
                                        detectedCode = null
                                        scanMode = false
                                        if (value != NativeCamera.MODE_PHOTO) {
                                            raw = false
                                            panorama = false
                                            slices.clear()
                                        }
                                        mode = value
                                        toolsOpen = false
                                    }
                                }
                                if (ready && camera.manualAvailable && !scanMode && !panorama) {
                                    ModeChip(stringResource(I18nR.string.camera_mode_pro), manual) { selectManual(!manual) }
                                }
                                ModeChip(stringResource(I18nR.string.camera_scan_pdf), scanMode) {
                                    manual = false
                                    message = null
                                    scanMode = !scanMode; raw = false; panorama = false; mode = NativeCamera.MODE_PHOTO
                                }
                            }
                            if (manual && ready && camera.manualAvailable) {
                                CameraProBar(camera, iso, shutter, focusDiopters, whiteBalance,
                                    onIso = { iso = it }, onShutter = { shutter = it },
                                    onFocus = { focusDiopters = it }, onBalance = { whiteBalance = it })
                            }
                            val zoomRange = camera.zoomRange()
                            if (ready && camera.lenses.size > 1) {
                                // Two physical lenses can share a focal length (e.g. twin
                                // 5,6 mm): keep both selectable, but number duplicates so
                                // the chips are distinguishable instead of identical.
                                val focalLabels = camera.lenses.map { "%.1f".format(it.focalLengthMm) }
                                CameraChipFlow(centered = true) {
                                    camera.lenses.forEachIndexed { index, lens ->
                                        val focal = focalLabels[index]
                                        val duplicate = focalLabels.count { it == focal } > 1
                                        val ordinal = focalLabels.take(index + 1).count { it == focal }
                                        val label = if (duplicate) "$focal mm · $ordinal" else "$focal mm"
                                        val description = stringResource(I18nR.string.camera_settings_lens, label)
                                        CameraPanelChip(camera.cameraId == lens.id, { lensId = lens.id }, label,
                                            enabled = !busy && !recording,
                                            modifier = Modifier.semantics { contentDescription = description })
                                    }
                                }
                            }
                            val minZoom = zoomRange?.first ?: 1f
                            val maxZoom = zoomRange?.second?.coerceAtLeast(minZoom + 0.01f) ?: 4f
                            if (ready && zoomRange != null) {
                                val id = camera.cameraId
                                var physical by remember(id) { mutableStateOf(emptyList<Float>()) }
                                LaunchedEffect(id) {
                                    if (id != null) physical = withContext(Dispatchers.IO) {
                                        physicalZoomStops(context.applicationContext, id)
                                    }
                                }
                                val presets = remember(minZoom, zoomRange.second, physical) {
                                    zoomStops(minZoom, zoomRange.second, physical)
                                }
                                if (presets.size > 1) CameraChipFlow(centered = true) {
                                    presets.forEach { target ->
                                        val selected = kotlin.math.abs(zoom - target) < .05f
                                        val label = if (kotlin.math.abs(target - kotlin.math.round(target)) < 0.05f) {
                                            "${kotlin.math.round(target).toInt()}×"
                                        } else {
                                            "${"%.1f".format(target)}×"
                                        }
                                        // Every stop is the same chip, 1× included; the
                                        // selected container is amber, not near-black.
                                        val zoomLabel = stringResource(I18nR.string.camera_ui_zoom_level, label)
                                        CameraPanelChip(selected, { zoom = target; camera.zoom(target) }, label,
                                            modifier = Modifier.semantics { contentDescription = zoomLabel })
                                    }
                                }
                            }
                            if (ready && zoomRange != null && zoomRange.second > minZoom) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${"%.1f".format(zoom)}×", color = Color.White, maxLines = 1, softWrap = false,
                                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                                        modifier = Modifier.widthIn(min = 44.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.End)
                                    val zoomSliderLabel = stringResource(I18nR.string.camera_ui_zoom)
                                    Slider(value = zoom.coerceIn(minZoom, maxZoom), onValueChange = { zoom = it; camera.zoom(it) },
                                        modifier = Modifier.weight(1f).semantics { contentDescription = zoomSliderLabel },
                                        valueRange = minZoom..maxZoom, enabled = ready,
                                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White,
                                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)))
                                }
                                // EV is its own row under the zoom slider instead of a
                                // pill squeezed onto the same line; tapping it opens the
                                // EV slider.
                                val evState = camera.exposureSnapshot()
                                if (!manual && evState?.isExposureCompensationSupported == true) {
                                    val ev = exposure * evState.exposureCompensationStep.toFloat()
                                    val evText = if (ev > 0.05f) "EV +${"%.1f".format(ev)}" else "EV ${"%.1f".format(ev)}"
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(I18nR.string.camera_native_exposure),
                                            color = Color.White.copy(alpha = 0.75f), maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.weight(1f))
                                        Surface(
                                            onClick = { evOpen = !evOpen },
                                            shape = RoundedCornerShape(UiRadius.Pill),
                                            color = Color.Black.copy(alpha = 0.42f),
                                            contentColor = if (kotlin.math.abs(ev) > 0.05f) CameraPreviewOverlayPalette.attention else CameraPreviewOverlayPalette.ink,
                                            modifier = Modifier.heightIn(min = 36.dp)
                                                .semantics { selectedSemantics = evOpen },
                                        ) {
                                            Box(Modifier.padding(horizontal = UiSpacing.Medium, vertical = 6.dp),
                                                contentAlignment = Alignment.Center) {
                                                Text(evText, maxLines = 1, softWrap = false,
                                                    style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                                                        fontWeight = FontWeight.SemiBold))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (panorama) {
                            Text(stringResource(I18nR.string.camera_native_panorama_hint), color = Color.White, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = {
                                busy = true
                                scope.launch {
                                    try { withContext(Dispatchers.IO) { CameraPanorama.stitch(context, slices.toList()) }; slices.clear(); saved() }
                                    catch (failure: Exception) { error(failure.message.orEmpty()) }
                                }
                            }, enabled = slices.size >= 2 && !busy) { Text(stringResource(I18nR.string.camera_pano_done, slices.size)) }
                        }
                    }
                    if (mode == NativeCamera.MODE_VIDEO && videoMode != CameraVideoMode.Standard) {
                        Text(stringResource(videoMode.label), color = Color.White,
                            style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false,
                            modifier = Modifier.background(Color.Black.copy(alpha = .42f), RoundedCornerShape(UiRadius.Pill))
                                .padding(horizontal = UiSpacing.Medium, vertical = UiSpacing.XSmall))
                    }
                }
            }
            @Composable fun ShutterBar(modifier: Modifier) {
                Box(modifier.padding(horizontal = UiSpacing.Small, vertical = 6.dp)) {
                    Box(Modifier.fillMaxWidth().height(80.dp)) {
                        Box(Modifier.align(Alignment.CenterStart).padding(start = if (landscape) UiSpacing.XSmall else UiSpacing.Medium).rotate(upright)) {
                            IconButton(onClick = { disabledApps?.let { runCatching { context.startActivity(cameraGalleryIntent(context, it)) } } }, enabled = disabledApps != null && !recording && !busy, modifier = Modifier.size(UiSpacing.TouchTarget)) {
                                Box(Modifier.size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = .35f)), contentAlignment = Alignment.Center) {
                                    Icon(painterResource(BaseR.drawable.photo_24px), if (lastPhoto == null) stringResource(I18nR.string.camera_native_gallery) else null, tint = Color.White, modifier = Modifier.size(24.dp))
                                    if (lastPhoto != null) coil.compose.AsyncImage(model = lastPhoto, contentDescription = stringResource(I18nR.string.camera_ui_gallery_latest),
                                        modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                }
                            }
                        }
                        val captureLabel = stringResource(if (recording) I18nR.string.camera_native_stop else if (mode == NativeCamera.MODE_VIDEO) I18nR.string.camera_native_record else I18nR.string.camera_native_capture)
                        val shutterInteraction = remember { MutableInteractionSource() }
                        val shutterPressed by shutterInteraction.collectIsPressedAsState()
                        if (!codeMode) IconButton(onClick = ::capture, enabled = ready && (!busy || recording),
                            interactionSource = shutterInteraction,
                            modifier = Modifier.align(Alignment.Center).size(76.dp).semantics { contentDescription = captureLabel }) {
                            val fill = if (mode == NativeCamera.MODE_VIDEO) Color(0xFFE83446) else Color.White
                            // Clean shutter: white ring, transparent gap, solid core; core shrinks while pressed.
                            Box(Modifier.size(68.dp)
                                .border(3.dp, Color.White.copy(alpha = if (ready) 1f else .45f), CircleShape)
                                .padding(6.dp)
                                .scale(if (shutterPressed) .90f else 1f)
                                .background(
                                    if (ready) fill.copy(alpha = if (shutterPressed) .85f else 1f)
                                    else Color.LightGray.copy(alpha = .6f),
                                    CircleShape,
                                ),
                                contentAlignment = Alignment.Center) {
                                if (recording) Box(Modifier.size(22.dp).background(Color.White, RoundedCornerShape(3.dp)))
                            }
                        }
                        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(UiSpacing.XSmall)) {
                            if (camera.hasFlashUnit()) IconButton(
                                onClick = { if (codeMode) scanTorch = !scanTorch else flash = !flash },
                                enabled = ready && !recording && !busy,
                                modifier = Modifier.size(UiSpacing.TouchTarget),
                            ) {
                                Box(Modifier.rotate(upright)) { CameraToggleGlyph(
                                    BaseR.drawable.bolt_24px,
                                    stringResource(when {
                                        codeMode && scanTorch -> I18nR.string.camera_ui_torch_on
                                        codeMode -> I18nR.string.camera_ui_torch_off
                                        flash -> I18nR.string.camera_ui_flash_on
                                        else -> I18nR.string.camera_ui_flash_off
                                    }),
                                    if (codeMode) scanTorch else flash,
                                ) }
                            }
                            IconButton(onClick = { front = !front }, enabled = !busy && !recording,
                                modifier = Modifier.size(UiSpacing.TouchTarget)) {
                                Box(Modifier.rotate(upright)) {
                                    CameraSwitchGlyph(stringResource(
                                        if (front) I18nR.string.camera_ui_switch_back
                                        else I18nR.string.camera_ui_switch_front))
                                }
                            }
                        }
                    }
                }
            }
            val windowAspect = cameraWidth.value / cameraHeight.value.coerceAtLeast(1f)
            val photoAspect = when {
                mode == NativeCamera.MODE_VIDEO -> (if (videoOptions.cinematic) 21f / 9f else 16f / 9f).let {
                    if (landscapeVideo) it else 1f / it
                }
                usePhotoOptions -> framing.aspect(windowAspect)
                else -> null
            }
            val frame = when {
                photoAspect == null || (usePhotoOptions && framing == CameraPhotoFraming.Full) -> Modifier.fillMaxSize()
                photoAspect >= windowAspect -> Modifier.fillMaxWidth().aspectRatio(photoAspect)
                else -> Modifier.fillMaxHeight().aspectRatio(photoAspect, matchHeightConstraintsFirst = true)
            }
            Viewfinder(frame.align(Alignment.Center))
            if (toolsOpen || panorama || evOpen || (mode == NativeCamera.MODE_VIDEO && videoMode != CameraVideoMode.Standard)) {
                // INVARIANT: in landscape the rotated chrome puts the shutter strip on one physical
                // side (turn -90 = end, 90 = start); reserve clearance only on that side.
                Box(Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.displayCutout).then(
                    if (landscape) Modifier.padding(
                        start = if (turn == 90) 104.dp else 56.dp,
                        end = if (turn == 90) 56.dp else 104.dp,
                        top = UiSpacing.Small, bottom = UiSpacing.Small,
                    )
                    else if (turn == 180) Modifier.padding(top = 92.dp, bottom = 54.dp)
                    else Modifier.padding(top = 54.dp, bottom = 92.dp)
                )) {
                    ToolPanel(Modifier.align(if (landscape) Alignment.Center else if (turn == 180) Alignment.TopCenter else Alignment.BottomCenter)
                        .widthIn(max = if (landscape) 560.dp else 480.dp).fillMaxWidth()
                        .heightIn(max = minOf(344.dp, (cameraHeight - UiSpacing.Large).coerceAtLeast(160.dp))))
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.displayCutout).cameraEdge(turn)) {
                val glass = Color.Black.copy(alpha = .42f)
                // Rotated chrome swaps constraints in landscape: maxHeight is the physical width.
                // Height-gated controls must use the real (short) dimension or they all stack up.
                val usableHeight = if (landscape) cameraHeight else maxHeight
                Row(Modifier.align(Alignment.TopStart).padding(UiSpacing.XSmall).background(glass, RoundedCornerShape(UiRadius.Large)).border(1.dp, Color.White.copy(alpha = .14f), RoundedCornerShape(UiRadius.Large))) {
                    if (backStack.size > 1) {
                        IconButton(onClick = { backStack.removeLastOrNull() }, modifier = Modifier.size(UiSpacing.TouchTarget).rotate(upright)) { Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back), tint = Color.White, modifier = Modifier.size(24.dp)) }
                    }
                    if (recoveryCount > 0) IconButton(onClick = { showVideoRecovery = true }, enabled = !busy && !recording, modifier = Modifier.size(UiSpacing.TouchTarget).rotate(upright)) {
                        BadgedBox(badge = { Badge { Text(recoveryCount.toString()) } }) {
                            Icon(painterResource(BaseR.drawable.save_24px),
                                stringResource(I18nR.string.hc_export_failed) + " · " + stringResource(I18nR.string.camera_mode_video), tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(92.dp).background(Color.Black.copy(alpha = .20f)))
                ShutterBar(Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).fillMaxWidth())
                Column(Modifier.align(Alignment.TopEnd).padding(UiSpacing.XSmall)
                    .background(glass, RoundedCornerShape(UiRadius.Large)).border(1.dp, Color.White.copy(alpha = .14f), RoundedCornerShape(UiRadius.Large)),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    // Always the settings action: a menu glyph here read as a second tools menu.
                    IconButton(onClick = { settings = true }, modifier = Modifier.size(UiSpacing.TouchTarget).rotate(upright)) {
                        Icon(painterResource(BaseR.drawable.settings_24px),
                            stringResource(I18nR.string.camera_native_settings), tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    if (!foodScanner && usableHeight >= (if (landscape) 168.dp else 310.dp)) {
                        val video = mode == NativeCamera.MODE_VIDEO
                        IconButton(onClick = {
                            manual = false
                            scanMode = false
                            raw = false
                            panorama = false
                            slices.clear()
                            message = null
                            detectedCode = null
                            evOpen = false
                            toolsOpen = false
                            mode = if (video) NativeCamera.MODE_PHOTO else NativeCamera.MODE_VIDEO
                        }, enabled = !busy && !recording, modifier = Modifier.size(UiSpacing.TouchTarget)) {
                            val modeLabel = stringResource(I18nR.string.camera_ui_mode_switch,
                                stringResource(if (video) I18nR.string.camera_mode_video else I18nR.string.camera_mode_photo),
                                stringResource(if (video) I18nR.string.camera_mode_photo else I18nR.string.camera_mode_video))
                            Icon(painterResource(if (video) BaseR.drawable.ic_glyph_camera else BaseR.drawable.videocam_24px),
                                modeLabel,
                                tint = Color.White, modifier = Modifier.size(24.dp).rotate(upright)
                                    .semantics { selectedSemantics = video })
                        }
                    }
                }
                if (ready && !toolsOpen && !evOpen && !panorama && !discreet && mode == NativeCamera.MODE_PHOTO &&
                    usableHeight >= (if (landscape) 330.dp else 442.dp)) {
                    // One-line exposure readout in its own pill above the shutter bar;
                    // it used to stack S/speed/ISO/value inside the narrow side column.
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp)
                        .background(glass, RoundedCornerShape(UiRadius.Pill))
                        .border(1.dp, Color.White.copy(alpha = .14f), RoundedCornerShape(UiRadius.Pill))) {
                        CameraMeter(camera)
                    }
                }
                Column(Modifier.align(Alignment.BottomEnd).padding(end = UiSpacing.XSmall, bottom = 96.dp)
                    .background(glass, RoundedCornerShape(UiRadius.Large))
                    .border(1.dp, Color.White.copy(alpha = .14f), RoundedCornerShape(UiRadius.Large)),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!manual && !codeMode && !toolsOpen && usableHeight >= (if (landscape) 222.dp else 310.dp) &&
                        camera.exposureSnapshot()?.isExposureCompensationSupported == true) {
                        IconButton(onClick = { evOpen = !evOpen }, enabled = ready && !busy, modifier = Modifier.size(UiSpacing.TouchTarget).rotate(upright)) {
                            val label = stringResource(I18nR.string.camera_native_exposure)
                            Canvas(Modifier.size(24.dp).semantics { contentDescription = label; selectedSemantics = evOpen }) {
                                val ink = if (evOpen) Color(0xFFFFBD28) else Color.White
                                drawCircle(ink, size.width * .26f)
                                for (i in 0..7) {
                                    val angle = i * Math.PI / 4
                                    val dir = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
                                    drawLine(ink, center + dir * (size.width * .36f), center + dir * (size.width * .49f), 1.5.dp.toPx())
                                }
                            }
                        }
                    }
                    IconButton(onClick = { evOpen = false; toolsOpen = !toolsOpen },
                        modifier = Modifier.size(UiSpacing.TouchTarget)) {
                        Icon(painterResource(BaseR.drawable.more_vert_24px),
                            stringResource(if (toolsOpen) I18nR.string.camera_ui_tools_open
                                else I18nR.string.camera_ui_tools_closed),
                            tint = if (toolsOpen) Color(0xFFFFBD28) else Color.White,
                            modifier = Modifier.size(24.dp).rotate(90f + upright)
                                .semantics { selectedSemantics = toolsOpen })
                    }
                }
            }
        }
    }
    if (settings) TelosBottomSheet(onDismissRequest = { settings = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(I18nR.string.camera_native_settings),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
            @Composable fun Toggle(label: Int, value: Boolean, change: (Boolean) -> Unit) {
                CameraSwitchRow(stringResource(label), value, change)
            }

            // ---- Photo ----
            if (mode == NativeCamera.MODE_PHOTO || usePhotoOptions) {
                CameraSettingsSection(stringResource(I18nR.string.camera_mode_photo))
                if (mode == NativeCamera.MODE_PHOTO) {
                    val rawSupported = camera.rawAvailable
                    if (rawSupported && !hidden) Toggle(I18nR.string.camera_raw, raw) { raw = it; if (it) panorama = false }
                    // RAW HDR requires RAW; usePhotoOptions excludes RAW captures.
                    if (canFuseRaw && (ready || (rawHdr && Build.VERSION.SDK_INT >= 29))) {
                        CameraChipFlow {
                            if (ready) CameraSettingChip(rawHdr, { rawHdr = !rawHdr },
                                stringResource(I18nR.string.camera_raw_hdr_format) + " · " + stringResource(I18nR.string.camera_burst, 4),
                                enabled = !busy)
                            if (rawHdr && Build.VERSION.SDK_INT >= 29) {
                                CameraSettingChip(rawExport, { rawExport = !rawExport },
                                    stringResource(I18nR.string.hc_save) + " · " + stringResource(I18nR.string.camera_n17_render),
                                    enabled = !busy)
                            }
                        }
                    }
                    Toggle(I18nR.string.camera_mode_pano, panorama) { panorama = it; if (it) { raw = false; hidden = false } else slices.clear() }
                }
                if (usePhotoOptions) {
                    val ev = camera.exposureSnapshot()
                    CameraChipFlow {
                        if (ready && mode == NativeCamera.MODE_PHOTO && !manual && !flash && !aeLock &&
                            ev?.isExposureCompensationSupported == true && ev.exposureCompensationIndex > ev.exposureCompensationRange.lower &&
                            ev.exposureCompensationIndex < ev.exposureCompensationRange.upper) {
                            CameraSettingChip(burstHdr, { burstHdr = !burstHdr },
                                stringResource(I18nR.string.camera_burst, 3) + " HDR", enabled = !busy)
                        }
                        CameraSettingChip(colorLut === CameraColorLut.natural, {
                            colorLut = if (colorLut === CameraColorLut.natural) null else CameraColorLut.natural
                        }, stringResource(I18nR.string.camera_n17_lut))
                        CameraSettingChip(colorLut != null && colorLut !== CameraColorLut.natural, {
                            if (colorLut != null && colorLut !== CameraColorLut.natural) colorLut = null else importLut.launch(arrayOf("*/*"))
                        }, "LUT (.cube)")
                    }
                    CameraCreativePhotoSettings(photoEffect, camera.macroAvailable, macro, enabled = ready && !busy,
                        onEffect = { photoEffect = it }, onMacro = { macro = it })
                    CameraPhotoSettings(
                        framing, onFraming = ::setFraming,
                        photoFilter, onFilter = { photoFilter = it; preferences.edit().putInt("photo_filter", it).apply() },
                        highResolution, onHighResolution = { highResolution = it; preferences.edit().putBoolean("photo_high_resolution", it).apply() },
                        watermarkEnabled, onWatermarkEnabled = { watermarkEnabled = it; preferences.edit().putBoolean("photo_watermark", it).apply() },
                        watermark, onWatermark = { watermark = it; preferences.edit().putString("photo_watermark_text", it).apply() },
                        enabled = !busy && !recording,
                    )
                }
            }

            // ---- Video ----
            if (mode == NativeCamera.MODE_VIDEO) {
                CameraSettingsSection(stringResource(I18nR.string.camera_mode_video))
                if (!videoMode.silent) Toggle(I18nR.string.camera_native_audio, audio) { audio = it }
                CameraVideoSettings(currentVideoOptions, videoSupport, enabled = !recording && !busy) {
                    if (it.mode == videoMode) {
                        if (it.mode != CameraVideoMode.Standard) creativeVideoQuality = it.quality
                        videoOptions = videoOptions.copy(
                            quality = if (it.mode == CameraVideoMode.Standard) it.quality else videoOptions.quality,
                            fps = it.fps, cinematic = it.cinematic, hevc = it.hevc,
                        )
                        preferences.edit().putString("video_quality", videoOptions.quality.name).putInt("video_fps", it.fps)
                            .putBoolean("video_cinematic", it.cinematic).putBoolean("video_hevc", it.hevc).apply()
                    }
                    videoMode = it.mode
                    timeSpeed = it.timelapseSpeed
                }
            }

            // ---- Capture ----
            CameraSettingsSection(stringResource(I18nR.string.camera_settings_section_capture))
            if (!codeMode && camera.hasFlashUnit()) CameraSwitchRow(stringResource(I18nR.string.camera_native_flash),
                flash, { flash = it }, enabled = !recording)
            CameraSettingsLabel(stringResource(I18nR.string.camera_native_timer))
            CameraChipFlow {
                listOf(0, 3, 5, 10).forEach { seconds ->
                    CameraSettingChip(timer == seconds, { timer = seconds }, "${seconds}s")
                }
            }
            Toggle(I18nR.string.camera_grid, grid) { grid = it; preferences.edit().putBoolean("grid", it).apply() }
            if (!codeMode && camera.analysisAvailable) {
                Toggle(I18nR.string.camera_native_histogram, histogram) { histogram = it }
                Toggle(I18nR.string.camera_ui_clipping_warning, exposureWarnings) {
                    exposureWarnings = it
                    preferences.edit().putBoolean("preview_exposure_warnings", it).apply()
                }
                CameraSettingsHint(stringResource(I18nR.string.camera_ui_clipping_hint))
            }
            Toggle(I18nR.string.camera_discreet, discreet) { discreet = it }
            if (discreet) CameraSettingsHint(stringResource(I18nR.string.camera_native_discreet_hint))
            if (mode == NativeCamera.MODE_PHOTO && !raw && !panorama) {
                if (camera.faceAvailable) Toggle(I18nR.string.camera_native_face_trigger, faceTrigger) { faceTrigger = it }
                if (camera.analysisAvailable) Toggle(I18nR.string.camera_native_motion_trigger, motionTrigger) { motionTrigger = it }
                if (faceTrigger || motionTrigger) CameraSettingsHint(stringResource(I18nR.string.camera_native_trigger_hint))
            }

            // ---- Storage & privacy ----
            CameraSettingsSection(stringResource(I18nR.string.camera_settings_section_storage))
            CameraSettingsLabel(stringResource(I18nR.string.camera_format))
            CameraChipFlow {
                listOf("JPEG", "PNG", "WebP").forEach { value ->
                    CameraSettingChip(format == value, { format = value; preferences.edit().putString("format", value).apply() }, value)
                }
            }
            Toggle(I18nR.string.camera_exif, keepExif) { keepExif = it; preferences.edit().putBoolean("exif", it).apply() }
            CameraSettingsHint(stringResource(I18nR.string.camera_native_formats))
            if (!raw) {
                Toggle(I18nR.string.camera_hide_folder, hidden) { hidden = it; if (it) panorama = false }
                Toggle(I18nR.string.camera_geotag, geotag) { requested ->
                    geotag = requested
                    if (requested && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
                if (geotag) CameraSettingsHint(stringResource(I18nR.string.camera_native_geo_hint))
            }

            // ---- Exposure & white balance ----
            CameraSettingsSection(stringResource(I18nR.string.camera_settings_section_exposure))
            camera.exposureSnapshot()?.let { state ->
                if (!manual && state.isExposureCompensationSupported) {
                    CameraSliderLabel(stringResource(I18nR.string.camera_native_exposure),
                        "EV ${"%+.1f".format(exposure * state.exposureCompensationStep.toFloat())}")
                    Slider(exposure, { val index = it.roundToInt(); if (index != exposure.toInt()) { exposure = index.toFloat(); camera.exposure(index) } }, valueRange = state.exposureCompensationRange.lower.toFloat()..state.exposureCompensationRange.upper.toFloat(), enabled = !manual)
                }
            }
            if (!manual && camera.aeLockAvailable) {
                CameraSwitchRow(stringResource(I18nR.string.camera_ae_lock), aeLock,
                    onCheckedChange = { aeLock = it }, enabled = ready && !busy && !recording)
                if (ready && aeLock && mode == NativeCamera.MODE_PHOTO) CameraSettingsHint(
                    stringResource(if (captureLocks.aeLocked == true) I18nR.string.camera_ui_ae_locked
                        else I18nR.string.camera_ui_ae_pending))
            }
            if (!manual && !macroActive && ready && camera.afHoldAvailable) {
                CameraSwitchRow(stringResource(I18nR.string.camera_ui_af_hold), holdAf,
                    onCheckedChange = ::setFocusHold, enabled = !busy && !recording)
                CameraSettingsHint(stringResource(when {
                    !holdAf -> I18nR.string.camera_ui_af_hold_hint
                    captureLocks.af == NativeCamera.FocusLock.Focused -> I18nR.string.camera_ui_af_locked
                    captureLocks.af == NativeCamera.FocusLock.NotFocused -> I18nR.string.camera_ui_af_unfocused
                    else -> I18nR.string.camera_ui_af_pending
                }))
            }
            CameraBalanceOptions(camera.awbModes, whiteBalance, onBalance = { whiteBalance = it })
            if (camera.manualAvailable) {
                Toggle(I18nR.string.camera_native_auto, !manual) { selectManual(!it) }
                if (manual) {
                    camera.isoRange?.let { range ->
                        CameraSliderLabel(stringResource(I18nR.string.camera_native_iso), iso.toInt().toString())
                        Slider(iso.coerceIn(range.lower.toFloat(), range.upper.toFloat()), { iso = it }, valueRange = range.lower.toFloat()..range.upper.toFloat())
                    }
                    camera.exposureRange?.let { range ->
                        val low = range.lower / 1_000_000f; val high = minOf(range.upper / 1_000_000f, 30_000f)
                        val actual = shutter.coerceIn(low, high)
                        CameraSliderLabel(stringResource(I18nR.string.camera_native_shutter), "%.1f".format(actual))
                        Slider(kotlin.math.ln(actual), { shutter = kotlin.math.exp(it) },
                            valueRange = kotlin.math.ln(low)..kotlin.math.ln(high))
                        val longExposures = listOf(8, 15, 30).filter { (it * 1000f) in low..high }
                        if (longExposures.isNotEmpty()) CameraChipFlow {
                            longExposures.forEach { seconds ->
                                val duration = seconds * 1000f
                                CameraSettingChip(shutter == duration, { shutter = duration }, "${seconds}s")
                            }
                        }
                    }
                    val currentId = camera.cameraId
                    if (ready && currentId != null && !scanMode && !panorama) {
                        CameraProPresetControls(
                            preferences, currentId, enabled = !busy && !recording,
                            current = CameraProPreset(iso.roundToInt(), shutter, whiteBalance, focusDiopters),
                            onRestore = { preset ->
                                val sensitivity = camera.isoRange
                                val duration = camera.exposureRange
                                if (sensitivity != null && duration != null) {
                                    preset.forCapabilities(
                                        sensitivity.lower, sensitivity.upper,
                                        duration.lower / 1_000_000f, minOf(duration.upper / 1_000_000f, 30_000f),
                                        camera.awbModes, android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE_AUTO,
                                        camera.maxFocusDiopters,
                                    )?.let { restored ->
                                        iso = restored.iso.toFloat()
                                        shutter = restored.shutterMs
                                        whiteBalance = restored.whiteBalance
                                        focusDiopters = restored.focusDiopters
                                    }
                                }
                            },
                        )
                    }
                }
            }

            // ---- Webcam ----
            CameraSettingsSection(stringResource(I18nR.string.camera_settings_section_webcam))
            if (webcamUrl == null) Button(onClick = {
                webcamStarting = true
                webcam?.close()
                val server = CameraWebcam(context) { NativeCamera.previewBitmap(preview) }
                webcam = server
                scope.launch {
                    try {
                        val url = withContext(Dispatchers.IO) { server.start() }
                        if (webcam === server && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) webcamUrl = url
                        else server.close()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        server.close(); throw cancelled
                    } catch (failure: Exception) {
                        server.close()
                        if (webcam === server) {
                            webcam = null
                            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) error(failure.message.orEmpty())
                        }
                    } finally { webcamStarting = false }
                }
            }, enabled = ready && !recording && !busy && !webcamStarting,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(I18nR.string.camera_webcam_start)) }
            else {
                Text(webcamUrl.orEmpty(), style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                    modifier = Modifier.fillMaxWidth())
                Button(onClick = { webcam?.close(); webcam = null; webcamUrl = null },
                    modifier = Modifier.fillMaxWidth()) { Text(stringResource(I18nR.string.camera_webcam_stop)) }
                CameraSettingsHint(stringResource(I18nR.string.camera_native_webcam_lan))
            }
            CameraSettingsHint(stringResource(I18nR.string.camera_native_capabilities))
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CameraToggleGlyph(icon: Int, label: String, enabled: Boolean) {
    Box(Modifier.size(24.dp).semantics { selectedSemantics = enabled }, contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = if (enabled) Color(0xFFFF8A2B) else Color.White, modifier = Modifier.size(24.dp))
        if (!enabled) Canvas(Modifier.matchParentSize()) {
            drawLine(Color.Black, Offset(size.width * 0.13f, size.height * 0.13f), Offset(size.width * 0.87f, size.height * 0.87f), strokeWidth = 4.dp.toPx())
            drawLine(Color.White, Offset(size.width * 0.13f, size.height * 0.13f), Offset(size.width * 0.87f, size.height * 0.87f), strokeWidth = 2.dp.toPx())
        }
    }
}

/** Camera-switch arrows are drawn independently of the app icon. */
@Composable
private fun CameraSwitchGlyph(label: String) {
    Canvas(Modifier.size(24.dp).semantics { contentDescription = label }) {
        val stroke = 2.dp.toPx()
        drawArc(Color.White, 30f, 145f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawArc(Color.White, 210f, 145f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawCircle(Color.White, size.minDimension * 0.17f)
        val a = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.03f, size.height * 0.52f); lineTo(size.width * 0.03f, size.height * 0.27f); lineTo(size.width * 0.25f, size.height * 0.36f); close() }
        val b = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.97f, size.height * 0.48f); lineTo(size.width * 0.97f, size.height * 0.73f); lineTo(size.width * 0.75f, size.height * 0.64f); close() }
        drawPath(a, Color.White); drawPath(b, Color.White)
    }
}

@Composable
private fun CameraMeter(camera: NativeCamera) {
    val reading by camera.meter.collectAsStateWithLifecycle()
    val (iso, ns) = reading ?: return
    val speed = remember(ns) { if (ns < 500_000_000L) "1/${(1_000_000_000.0 / ns).toInt()}" else "%.1fs".format(ns / 1e9) }
    val description = stringResource(I18nR.string.camera_native_shutter) + " " + "%.2f".format(ns / 1e6) +
        ", " + stringResource(I18nR.string.camera_native_iso) + " " + iso
    Row(
        Modifier.padding(horizontal = UiSpacing.Medium, vertical = UiSpacing.Small)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
    ) {
        Text("S", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f),
            maxLines = 1, softWrap = false)
        Text("$speed · ISO $iso",
            style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(fontWeight = FontWeight.SemiBold),
            color = Color.White, maxLines = 1, softWrap = false)
    }
}
