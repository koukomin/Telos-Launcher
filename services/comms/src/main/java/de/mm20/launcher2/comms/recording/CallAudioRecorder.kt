package de.mm20.launcher2.comms.recording

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Process
import android.util.Log
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.ktx.AccessibilityServiceRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

enum class RecordingQuality(val key: String, val bitRate: Int, val sampleRate: Int) {
    COMPACT("COMPACT", 24_000, 16_000),
    BALANCED("BALANCED", 48_000, 16_000),
    HIGH("HIGH", 96_000, 44_100),
    ;

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key.equals(key, true) } ?: BALANCED
    }
}

enum class RecordingCaptureMode {
    NONE,
    SHIZUKU_VOICE_CALL,
    ROOT_VOICE_CALL,
    ACCESSIBILITY_MIC,
    UNPRIVILEGED_MIC,
    SIP_SOFTWARE_MIX,
    ;

    val supportsBluetoothTwoWay: Boolean
        get() = this == SHIZUKU_VOICE_CALL || this == ROOT_VOICE_CALL || this == SIP_SOFTWARE_MIX
}

data class CallRecordingFile(
    val file: File,
    val number: String,
    val durationHintSeconds: Long,
    val modifiedAtMillis: Long,
)

object CallAudioRecorder {
    private const val TAG = "CallAudioRecorder"

    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private val _duration = MutableStateFlow(0)
    val durationSeconds = _duration.asStateFlow()

    private val _captureMode = MutableStateFlow(RecordingCaptureMode.NONE)
    val captureMode = _captureMode.asStateFlow()

    private val _bluetoothLimited = MutableStateFlow(false)
    val bluetoothLimited = _bluetoothLimited.asStateFlow()

    private val stateLock = Any()
    private val scope = containedScope(Dispatchers.Main)
    private val stopping = AtomicBoolean(false)

    @Volatile private var activeSession: CaptureSession? = null
    @Volatile private var externalActiveFile: File? = null
    @Volatile private var lastCompletedFile: File? = null
    @Volatile private var currentBluetooth: Boolean = false
    private var timerJob: Job? = null

    private class CaptureSession(
        val stopRequested: AtomicBoolean = AtomicBoolean(false),
    ) {
        @Volatile var currentFile: File? = null
        @Volatile var activeShizukuStream: ShizukuAudioCaptureClient.CaptureStream? = null
        @Volatile var activeAudioRecord: AudioRecord? = null
        @Volatile var activeMediaRecorder: MediaRecorder? = null
        @Volatile var workerThread: Thread? = null
    }

    /**
     * Updates live Bluetooth routing state during a call so the UI can surface a clear hint
     * if the active recording backend cannot capture the remote caller over Bluetooth.
     */
    fun updateBluetoothRoute(bluetooth: Boolean) {
        currentBluetooth = bluetooth
        refreshBluetoothWarning()
    }

    private fun refreshBluetoothWarning() {
        val mode = _captureMode.value
        _bluetoothLimited.value = _isRecording.value && currentBluetooth && !mode.supportsBluetoothTwoWay
    }

    /**
     * Tier 1: Captures call audio via [ShizukuAudioCaptureService] (UID 2000 `com.android.shell`
     * or UID 0 `root`), opening `VOICE_CALL` to capture both call sides including over Bluetooth.
     *
     * Must be called off the main thread. If all privileged sources return digital silence and
     * [allowLocalFallback] is true, seamlessly falls through to Tier 2 local capture.
     */
    fun startShizuku(
        context: Context,
        phoneNumber: String,
        quality: RecordingQuality = RecordingQuality.BALANCED,
        bluetooth: Boolean = false,
        allowLocalFallback: Boolean = true,
    ): Boolean {
        val appContext = context.applicationContext
        val sources = PcmAudioProcessing.candidateSources(
            privileged = true,
            bluetooth = bluetooth,
            sampleRate = quality.sampleRate,
        )
        var initialStream: ShizukuAudioCaptureClient.CaptureStream? = null
        var initialIndex = -1
        for ((index, candidate) in sources.withIndex()) {
            val (src, rate) = candidate
            val stream = ShizukuAudioCaptureClient.openCaptureStream(appContext, src, rate)
            if (stream != null) {
                initialStream = stream
                initialIndex = index
                break
            }
        }
        val firstStream = initialStream ?: return false

        val mode = if (firstStream.uid == 0) {
            RecordingCaptureMode.ROOT_VOICE_CALL
        } else {
            RecordingCaptureMode.SHIZUKU_VOICE_CALL
        }
        val session = CaptureSession()
        val firstFile = createRecordingFile(appContext, phoneNumber)
        synchronized(stateLock) {
            if (_isRecording.value) {
                firstStream.close()
                runCatching { firstFile.delete() }
                return true
            }
            stopping.set(false)
            currentBluetooth = bluetooth
            lastCompletedFile = null
            session.currentFile = firstFile
            session.activeShizukuStream = firstStream
            activeSession = session
            _captureMode.value = mode
            _isRecording.value = true
            _duration.value = 0
            refreshBluetoothWarning()
            startTimerLocked()
        }

        val worker = Thread({
            runShizukuLoop(
                appContext = appContext,
                session = session,
                phoneNumber = phoneNumber,
                quality = quality,
                bluetooth = bluetooth,
                sources = sources,
                initialIndex = initialIndex,
                initialStream = firstStream,
                initialFile = firstFile,
                allowLocalFallback = allowLocalFallback,
            )
        }, "TelosShizukuRecWorker").apply {
            isDaemon = true
        }
        session.workerThread = worker
        worker.start()
        return true
    }

    /**
     * Tier 2: Captures call audio in-process without root/Shizuku.
     * Uses an active Telos [AccessibilityService] context when available (allowing concurrent
     * `VOICE_RECOGNITION` capture on Android 10+) with gentle speech AGC for earpiece calls,
     * never mutates `AudioManager.mode`, and advances cleanly to the next candidate source on
     * digital silence.
     */
    fun start(
        context: Context,
        phoneNumber: String,
        quality: RecordingQuality = RecordingQuality.BALANCED,
        privilegedCapture: Boolean = false,
        bluetooth: Boolean = false,
    ): Boolean {
        val appContext = context.applicationContext
        val a11yService = AccessibilityServiceRegistry.activeService()
        val captureContext: Context = a11yService ?: appContext
        val hasA11y = a11yService != null
        val sources = PcmAudioProcessing.candidateSources(
            privileged = privilegedCapture,
            bluetooth = bluetooth,
            sampleRate = quality.sampleRate,
            hasAccessibilityContext = hasA11y,
        )

        // Prefer AudioRecord + PcmToM4aEncoder for real PCM silence detection and gentle AGC.
        var openedRecord: AudioRecord? = null
        var openedIndex = -1
        for ((index, candidate) in sources.withIndex()) {
            val (src, rate) = candidate
            val rec = openLocalAudioRecord(captureContext, src, rate)
            if (rec != null) {
                openedRecord = rec
                openedIndex = index
                break
            }
        }

        if (openedRecord != null) {
            val mode = when {
                privilegedCapture -> RecordingCaptureMode.ROOT_VOICE_CALL
                hasA11y -> RecordingCaptureMode.ACCESSIBILITY_MIC
                else -> RecordingCaptureMode.UNPRIVILEGED_MIC
            }
            val session = CaptureSession()
            val firstFile = createRecordingFile(appContext, phoneNumber)
            synchronized(stateLock) {
                if (_isRecording.value) {
                    runCatching { openedRecord.stop() }
                    runCatching { openedRecord.release() }
                    runCatching { firstFile.delete() }
                    return true
                }
                stopping.set(false)
                currentBluetooth = bluetooth
                lastCompletedFile = null
                session.currentFile = firstFile
                session.activeAudioRecord = openedRecord
                activeSession = session
                _captureMode.value = mode
                _isRecording.value = true
                _duration.value = 0
                refreshBluetoothWarning()
                startTimerLocked()
            }

            val worker = Thread({
                runLocalAudioRecordLoop(
                    appContext = appContext,
                    captureContext = captureContext,
                    session = session,
                    phoneNumber = phoneNumber,
                    quality = quality,
                    bluetooth = bluetooth,
                    sources = sources,
                    initialIndex = openedIndex,
                    initialRecorder = openedRecord,
                    initialFile = firstFile,
                )
            }, "TelosLocalRecWorker").apply {
                isDaemon = true
            }
            session.workerThread = worker
            worker.start()
            return true
        }

        // Last-resort fallback to MediaRecorder if AudioRecord/MediaCodec fails on an exotic HAL.
        return startMediaRecorderFallback(
            appContext = appContext,
            captureContext = captureContext,
            phoneNumber = phoneNumber,
            quality = quality,
            bluetooth = bluetooth,
            sources = sources,
            mode = if (hasA11y) RecordingCaptureMode.ACCESSIBILITY_MIC else RecordingCaptureMode.UNPRIVILEGED_MIC,
        )
    }

    fun stop(): File? {
        val session: CaptureSession?
        val mediaRec: MediaRecorder?
        val mediaFile: File?
        synchronized(stateLock) {
            if (!_isRecording.value || !stopping.compareAndSet(false, true)) {
                return lastCompletedFile?.takeIf { it.exists() && it.length() > 128L }
            }
            timerJob?.cancel()
            timerJob = null
            session = activeSession
            activeSession = null
            mediaRec = session?.activeMediaRecorder
            mediaFile = if (mediaRec != null) session.currentFile else null
            session?.stopRequested?.set(true)
            session?.activeShizukuStream?.let { runCatching { it.close() } }
            session?.activeAudioRecord?.let { runCatching { it.stop() } }
            ShizukuAudioCaptureClient.stopRemoteCapture()
        }

        if (mediaRec != null) {
            runCatching { mediaRec.stop() }
            runCatching { mediaRec.reset() }
            runCatching { mediaRec.release() }
            session?.activeMediaRecorder = null
            val saved = finalizeCompletedFile(mediaFile)
            finishState(saved)
            return saved
        }

        val worker = session?.workerThread
        if (worker != null && worker !== Thread.currentThread()) {
            runCatching { worker.join(2_000L) }
        }
        val saved = lastCompletedFile?.takeIf { it.exists() && it.length() > 128L }
        finishState(saved)
        return saved
    }

    private fun finishState(saved: File?) {
        synchronized(stateLock) {
            _isRecording.value = false
            _duration.value = 0
            _captureMode.value = RecordingCaptureMode.NONE
            _bluetoothLimited.value = false
            stopping.set(false)
            if (saved != null) lastCompletedFile = saved
        }
    }

    private fun startTimerLocked() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1_000)
                if (_isRecording.value) {
                    _duration.value += 1
                }
            }
        }
    }

    private fun runShizukuLoop(
        appContext: Context,
        session: CaptureSession,
        phoneNumber: String,
        quality: RecordingQuality,
        bluetooth: Boolean,
        sources: List<Pair<Int, Int>>,
        initialIndex: Int,
        initialStream: ShizukuAudioCaptureClient.CaptureStream,
        initialFile: File,
        allowLocalFallback: Boolean,
    ) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
        var stream: ShizukuAudioCaptureClient.CaptureStream? = initialStream
        var currentFile = initialFile
        var idx = initialIndex

        try {
            while (!session.stopRequested.get() && stream != null) {
                val sampleRate = stream.sampleRate
                val encoder = runCatching {
                    PcmToM4aEncoder(currentFile, sampleRate, quality.bitRate)
                }.getOrNull()
                if (encoder == null) {
                    stream.close()
                    runCatching { currentFile.delete() }
                    break
                }

                val hasNextCandidate = idx + 1 < sources.size || allowLocalFallback
                val silenceDetector = InitialSilenceDetector(sampleRate = sampleRate)
                val buf = ByteArray(4_096)
                var switchedDueToSilence = false

                try {
                    val input = stream.inputStream
                    while (!session.stopRequested.get()) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        encoder.write(buf, 0, read)
                        if (hasNextCandidate && silenceDetector.feed(buf, 0, read)) {
                            Log.w(TAG, "Shizuku source=${stream.audioSource} produced digital silence; advancing")
                            switchedDueToSilence = true
                            break
                        }
                    }
                } catch (_: Throwable) {
                    // Stream closed on stop or Binder drop.
                } finally {
                    stream.close()
                    if (session.activeShizukuStream === stream) {
                        session.activeShizukuStream = null
                    }
                }

                if (switchedDueToSilence && !session.stopRequested.get()) {
                    encoder.finish()
                    runCatching { currentFile.delete() }
                    stream = null
                    while (++idx < sources.size && !session.stopRequested.get()) {
                        val (nextSrc, nextRate) = sources[idx]
                        val nextStream = ShizukuAudioCaptureClient.openCaptureStream(appContext, nextSrc, nextRate)
                        if (nextStream != null) {
                            currentFile = createRecordingFile(appContext, phoneNumber)
                            session.currentFile = currentFile
                            session.activeShizukuStream = nextStream
                            stream = nextStream
                            break
                        }
                    }
                    if (stream == null && allowLocalFallback && !session.stopRequested.get()) {
                        // All privileged sources were muted by OEM HAL; seamlessly drop to Tier 2.
                        val a11y = AccessibilityServiceRegistry.activeService()
                        val captureContext: Context = a11y ?: appContext
                        val localSources = PcmAudioProcessing.candidateSources(
                            privileged = false,
                            bluetooth = bluetooth,
                            sampleRate = quality.sampleRate,
                            hasAccessibilityContext = a11y != null,
                        )
                        for ((localIdx, candidate) in localSources.withIndex()) {
                            val localRec = openLocalAudioRecord(captureContext, candidate.first, candidate.second)
                            if (localRec != null) {
                                val nextFile = createRecordingFile(appContext, phoneNumber)
                                session.currentFile = nextFile
                                session.activeAudioRecord = localRec
                                _captureMode.value = if (a11y != null) {
                                    RecordingCaptureMode.ACCESSIBILITY_MIC
                                } else {
                                    RecordingCaptureMode.UNPRIVILEGED_MIC
                                }
                                refreshBluetoothWarning()
                                runLocalAudioRecordLoop(
                                    appContext = appContext,
                                    captureContext = captureContext,
                                    session = session,
                                    phoneNumber = phoneNumber,
                                    quality = quality,
                                    bluetooth = bluetooth,
                                    sources = localSources,
                                    initialIndex = localIdx,
                                    initialRecorder = localRec,
                                    initialFile = nextFile,
                                )
                                return
                            }
                        }
                    }
                } else {
                    val encodedOk = encoder.finish()
                    val saved = if (encodedOk) finalizeCompletedFile(currentFile) else {
                        runCatching { currentFile.delete() }
                        null
                    }
                    lastCompletedFile = saved
                    break
                }
            }
        } finally {
            if (!session.stopRequested.get()) {
                // Capture ended unexpectedly (e.g. Shizuku died): clean up UI state.
                synchronized(stateLock) {
                    if (activeSession === session) {
                        timerJob?.cancel()
                        timerJob = null
                        activeSession = null
                        _isRecording.value = false
                        _duration.value = 0
                        _captureMode.value = RecordingCaptureMode.NONE
                        _bluetoothLimited.value = false
                    }
                }
            }
        }
    }

    private fun runLocalAudioRecordLoop(
        appContext: Context,
        captureContext: Context,
        session: CaptureSession,
        phoneNumber: String,
        quality: RecordingQuality,
        bluetooth: Boolean,
        sources: List<Pair<Int, Int>>,
        initialIndex: Int,
        initialRecorder: AudioRecord,
        initialFile: File,
    ) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
        var recorder: AudioRecord? = initialRecorder
        var currentFile = initialFile
        var idx = initialIndex

        try {
            while (!session.stopRequested.get() && recorder != null) {
                val sampleRate = sources[idx].second
                val encoder = runCatching {
                    PcmToM4aEncoder(currentFile, sampleRate, quality.bitRate)
                }.getOrNull()
                if (encoder == null) {
                    releaseAudioRecord(recorder)
                    runCatching { currentFile.delete() }
                    break
                }

                val hasNextCandidate = idx + 1 < sources.size
                val silenceDetector = InitialSilenceDetector(sampleRate = sampleRate)
                val agc = if (!bluetooth) GentleSpeechAgc() else null
                val buf = ByteArray(4_096)
                var switchedDueToSilence = false

                try {
                    while (!session.stopRequested.get()) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0) {
                            if (hasNextCandidate && silenceDetector.feed(buf, 0, read)) {
                                Log.w(TAG, "Local source=${sources[idx].first} produced digital silence; advancing")
                                switchedDueToSilence = true
                                break
                            }
                            agc?.processInPlace(buf, 0, read)
                            encoder.write(buf, 0, read)
                        } else if (read < 0) {
                            break
                        }
                    }
                } catch (_: Throwable) {
                    // Recorder stopped or interrupted.
                } finally {
                    releaseAudioRecord(recorder)
                    if (session.activeAudioRecord === recorder) {
                        session.activeAudioRecord = null
                    }
                }

                if (switchedDueToSilence && !session.stopRequested.get()) {
                    encoder.finish()
                    runCatching { currentFile.delete() }
                    recorder = null
                    while (++idx < sources.size && !session.stopRequested.get()) {
                        val (nextSrc, nextRate) = sources[idx]
                        val nextRec = openLocalAudioRecord(captureContext, nextSrc, nextRate)
                        if (nextRec != null) {
                            currentFile = createRecordingFile(appContext, phoneNumber)
                            session.currentFile = currentFile
                            session.activeAudioRecord = nextRec
                            recorder = nextRec
                            break
                        }
                    }
                } else {
                    val encodedOk = encoder.finish()
                    val saved = if (encodedOk) finalizeCompletedFile(currentFile) else {
                        runCatching { currentFile.delete() }
                        null
                    }
                    lastCompletedFile = saved
                    break
                }
            }
        } finally {
            if (!session.stopRequested.get()) {
                synchronized(stateLock) {
                    if (activeSession === session) {
                        timerJob?.cancel()
                        timerJob = null
                        activeSession = null
                        _isRecording.value = false
                        _duration.value = 0
                        _captureMode.value = RecordingCaptureMode.NONE
                        _bluetoothLimited.value = false
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openLocalAudioRecord(
        captureContext: Context,
        audioSource: Int,
        sampleRate: Int,
    ): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return null
        val bufferBytes = maxOf(minBuf * 2, sampleRate / 5 * 2)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val attempts = mutableListOf<() -> AudioRecord>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            attempts += {
                AudioRecord.Builder()
                    .setContext(captureContext)
                    .setAudioSource(audioSource)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .build()
            }
        }
        attempts += {
            AudioRecord.Builder()
                .setAudioSource(audioSource)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .build()
        }

        for (attempt in attempts) {
            var rec: AudioRecord? = null
            try {
                rec = attempt()
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    runCatching { rec.release() }
                    continue
                }
                rec.startRecording()
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    return rec
                }
                runCatching { rec.release() }
            } catch (_: Throwable) {
                runCatching { rec?.release() }
            }
        }
        return null
    }

    private fun releaseAudioRecord(recorder: AudioRecord) {
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
    }

    private fun startMediaRecorderFallback(
        appContext: Context,
        captureContext: Context,
        phoneNumber: String,
        quality: RecordingQuality,
        bluetooth: Boolean,
        sources: List<Pair<Int, Int>>,
        mode: RecordingCaptureMode,
    ): Boolean {
        val file = createRecordingFile(appContext, phoneNumber)
        var recorder: MediaRecorder? = null
        for ((src, rate) in sources) {
            var rec: MediaRecorder? = null
            try {
                rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(captureContext)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                rec.setAudioSource(src)
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setAudioSamplingRate(rate)
                rec.setAudioEncodingBitRate(quality.bitRate)
                rec.setOutputFile(file.absolutePath)
                rec.prepare()
                rec.start()
                recorder = rec
                break
            } catch (_: Exception) {
                runCatching { rec?.release() }
                recorder = null
            }
        }
        if (recorder == null) {
            runCatching { if (file.exists() && file.length() == 0L) file.delete() }
            return false
        }

        val session = CaptureSession().apply {
            currentFile = file
            activeMediaRecorder = recorder
        }
        synchronized(stateLock) {
            if (_isRecording.value) {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                runCatching { file.delete() }
                return true
            }
            stopping.set(false)
            currentBluetooth = bluetooth
            lastCompletedFile = null
            activeSession = session
            _captureMode.value = mode
            _isRecording.value = true
            _duration.value = 0
            refreshBluetoothWarning()
            startTimerLocked()
        }
        return true
    }

    internal fun createRecordingFile(context: Context, phoneNumber: String): File {
        val dir = recordingsDir(context)
        val digits = de.mm20.launcher2.ktx.PhoneNumberKey.of(phoneNumber).ifEmpty { "Unknown" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return File(dir, "REC_${digits}_$stamp.m4a")
    }

    internal fun finalizeCompletedFile(file: File?): File? {
        if (file == null || !file.exists() || file.length() <= 128L) {
            runCatching { file?.delete() }
            return null
        }
        // Encrypt off the calling thread so call hangup never blocks Main; list() finishes if process dies first.
        Thread({ RecordingCrypto.encryptInPlace(file) }, "TelosRecEncrypt").apply {
            isDaemon = true
            start()
        }
        return file
    }

    internal fun registerExternalActiveFile(file: File?) {
        synchronized(stateLock) {
            externalActiveFile = file
        }
    }

    fun recordingsDir(context: Context): File = File(context.filesDir, "CallRecordings").apply { mkdirs() }

    /** Write or remove `.nomedia` in the call recordings folder. Off unless the user turns it on. */
    fun applyNomedia(context: Context, hideFromMedia: Boolean) {
        val dir = recordingsDir(context)
        val marker = File(dir, ".nomedia")
        if (hideFromMedia) {
            if (!marker.exists()) runCatching { marker.createNewFile() }
        } else if (marker.exists()) {
            runCatching { marker.delete() }
        }
    }

    fun list(context: Context): List<CallRecordingFile> {
        val dir = File(context.filesDir, "CallRecordings")
        if (!dir.exists()) return emptyList()
        val activePath = synchronized(stateLock) { activeSession?.currentFile?.absolutePath }
        val externalPath = synchronized(stateLock) { externalActiveFile?.absolutePath }
        return dir.listFiles()
            ?.filter {
                it.extension.equals("m4a", true) &&
                    it.length() > 128L &&
                    it.absolutePath != activePath &&
                    it.absolutePath != externalPath
            }
            // recordings of an older version are encrypted now (not the one that is being recorded)
            ?.onEach { RecordingCrypto.encryptInPlace(it) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val digits = file.nameWithoutExtension.removePrefix("REC_").split("_").firstOrNull().orEmpty()
                CallRecordingFile(file, digits.ifBlank { "Unknown" }, 0L, file.lastModified())
            }
            .orEmpty()
    }

    fun isActiveFile(file: File): Boolean = synchronized(stateLock) {
        val target = file.absolutePath
        (_isRecording.value && activeSession?.currentFile?.absolutePath == target) ||
            externalActiveFile?.absolutePath == target
    }

    fun delete(file: File): Boolean = try {
        file.delete()
    } catch (_: Exception) {
        false
    }
}
