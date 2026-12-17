package de.mm20.launcher2.comms.recording

import android.content.Context
import android.util.Log
import de.mm20.launcher2.comms.telephony.TelosCallSession
import de.mm20.launcher2.ktx.AccessibilityServiceRegistry
import de.mm20.launcher2.ktx.TelosShellEngine
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

/**
 * Coordinates call recording across non-root and privileged tiers:
 *  - Tier 1 (`shizuku` / `root`): Captures directly inside [ShizukuAudioCaptureService]
 *    running as UID 2000 (`com.android.shell`) or UID 0 (`root`), opening `VOICE_CALL`
 *    so both parties are captured even over Bluetooth HFP/SCO/LE Audio.
 *  - Tier 2 (`unprivileged`): Uses an active Telos `AccessibilityService` context when enabled
 *    for concurrent `VOICE_RECOGNITION` + gentle speech AGC (earpiece/speaker), falling back
 *    to standard app mic capture.
 */
object RecordingCoordinator : KoinComponent {
    private const val TAG = "RecordingCoordinator"

    private val commsSettings: CommsSettings by inject()

    private val _backend = MutableStateFlow("none")
    val activeBackend = _backend.asStateFlow()

    private val startMutex = kotlinx.coroutines.sync.Mutex()
    private val generation = java.util.concurrent.atomic.AtomicLong()

    /** Deletes recordings older than the configured retention (0 = keep forever). */
    suspend fun purgeOld(context: Context) {
        val days = commsSettings.recordingAutoDeleteDays.first()
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        // listing encrypts older recordings: file work, not for the main thread
        withContext(Dispatchers.IO) {
            for (rec in CallAudioRecorder.list(context)) {
                if (rec.file.lastModified() in 1 until cutoff) CallAudioRecorder.delete(rec.file)
            }
        }
    }

    suspend fun start(
        context: Context,
        phoneNumber: String,
        quality: RecordingQuality,
    ): Boolean {
        val appContext = context.applicationContext
        val requestedGeneration = generation.get()
        startMutex.lock()
        try {
            return withContext(Dispatchers.IO) {
                try {
                    if (CallAudioRecorder.isRecording.value) return@withContext true
                    CallAudioRecorder.applyNomedia(appContext, commsSettings.hideCallRecordingsFromMedia.first())
                    purgeOld(appContext)
                    val bluetooth = TelosCallSession.ui.value.bluetooth
                    val pref = commsSettings.recordingBackend.first()
                    val order = when (pref) {
                        "unprivileged" -> listOf("unprivileged")
                        "shizuku" -> listOf("shizuku", "unprivileged")
                        "root" -> listOf("root", "unprivileged")
                        else -> listOf("shizuku", "root", "unprivileged")
                    }
                    for (backend in order) {
                        if (generation.get() != requestedGeneration) return@withContext false
                        val ok = when (backend) {
                            "shizuku" -> tryShizuku(appContext, phoneNumber, quality, bluetooth)
                            "root" -> tryRoot(appContext, phoneNumber, quality, bluetooth)
                            else -> CallAudioRecorder.start(
                                context = appContext,
                                phoneNumber = phoneNumber,
                                quality = quality,
                                privilegedCapture = false,
                                bluetooth = bluetooth,
                            )
                        }
                        if (ok) {
                            if (generation.get() != requestedGeneration) {
                                CallAudioRecorder.stop()
                                return@withContext false
                            }
                            _backend.value = resolvedBackendName(backend)
                            Log.i(TAG, "Recording started via ${_backend.value} (mode=${CallAudioRecorder.captureMode.value}, bt=$bluetooth)")
                            return@withContext true
                        }
                        CallAudioRecorder.stop()
                    }
                    _backend.value = "none"
                    return@withContext false
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Optional call recording could not start", e)
                    _backend.value = "none"
                    false
                }
            }
        } finally {
            startMutex.unlock()
        }
    }

    fun stop(): File? {
        generation.incrementAndGet()
        _backend.value = "none"
        return CallAudioRecorder.stop()
    }

    private fun resolvedBackendName(requested: String): String = when (CallAudioRecorder.captureMode.value) {
        RecordingCaptureMode.SHIZUKU_VOICE_CALL -> "shizuku"
        RecordingCaptureMode.ROOT_VOICE_CALL -> "root"
        RecordingCaptureMode.ACCESSIBILITY_MIC -> "accessibility"
        RecordingCaptureMode.UNPRIVILEGED_MIC -> "unprivileged"
        RecordingCaptureMode.SIP_SOFTWARE_MIX -> "sip"
        RecordingCaptureMode.NONE -> requested
    }

    private fun tryShizuku(
        context: Context,
        phoneNumber: String,
        quality: RecordingQuality,
        bluetooth: Boolean,
    ): Boolean {
        if (!ShizukuAudioCaptureClient.isShizukuReady()) return false
        return CallAudioRecorder.startShizuku(
            context = context,
            phoneNumber = phoneNumber,
            quality = quality,
            bluetooth = bluetooth,
            allowLocalFallback = true,
        )
    }

    private suspend fun tryRoot(
        context: Context,
        phoneNumber: String,
        quality: RecordingQuality,
        bluetooth: Boolean,
    ): Boolean {
        // When Shizuku is running (in root UID 0 or shell UID 2000 mode), UserService capture
        // gives real AudioRecord access without needing invalid pm grant commands.
        if (ShizukuAudioCaptureClient.isShizukuReady()) {
            val ok = CallAudioRecorder.startShizuku(
                context = context,
                phoneNumber = phoneNumber,
                quality = quality,
                bluetooth = bluetooth,
                allowLocalFallback = false,
            )
            if (ok) return true
        }
        if (!TelosShellEngine.isRootAvailable()) return false
        return CallAudioRecorder.start(
            context = context,
            phoneNumber = phoneNumber,
            quality = quality,
            privilegedCapture = true,
            bluetooth = bluetooth,
        )
    }

    /** True when the device currently has a Bluetooth-capable non-root/privileged capture backend ready. */
    fun isShizukuCaptureReady(): Boolean = ShizukuAudioCaptureClient.isShizukuReady()

    /** True when an active Telos AccessibilityService can assist unprivileged earpiece recording. */
    fun isAccessibilityCaptureReady(): Boolean = AccessibilityServiceRegistry.isAnyActive()
}
