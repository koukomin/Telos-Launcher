package de.mm20.launcher2.comms.recording

import android.content.Context
import android.os.Process
import android.util.Log
import com.tutpro.baresip.Api
import com.tutpro.baresip.BaresipService
import de.mm20.launcher2.base.containedScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Tier 3: Native two-way SIP call recorder tapping decoded RX and raw TX S16LE PCM frames
 * directly inside baresip's audio filter (`aufilt`).
 *
 * Works with zero root, zero Shizuku, and full two-way clarity over Bluetooth headsets, wired
 * headsets, earpiece, and speakerphone. Saves encrypted `.m4a` files in the shared
 * `CallRecordings` directory alongside cellular recordings.
 */
object SipCallRecorder {
    private const val TAG = "SipCallRecorder"
    private const val MAX_QUEUE_BYTES = 64_000 // ~2s at 16 kHz PCM16 mono

    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private val _duration = MutableStateFlow(0)
    val durationSeconds = _duration.asStateFlow()

    private val lock = ReentrantLock()
    private val dataAvailable = lock.newCondition()
    private val scope = containedScope(Dispatchers.Main)

    private var txBuffer = ByteArray(0)
    private var rxBuffer = ByteArray(0)
    private var encoderSampleRate = 0
    private var activeFile: File? = null
    private var workerThread: Thread? = null
    private val stopRequested = AtomicBoolean(false)
    private var timerJob: Job? = null

    fun start(
        context: Context,
        peerNumber: String,
        quality: RecordingQuality = RecordingQuality.BALANCED,
    ): Boolean {
        if (!BaresipService.available) return false
        val appContext = context.applicationContext
        lock.withLock {
            if (_isRecording.value) return true
            val file = CallAudioRecorder.createRecordingFile(appContext, peerNumber)
            txBuffer = ByteArray(0)
            rxBuffer = ByteArray(0)
            encoderSampleRate = 0
            stopRequested.set(false)
            activeFile = file
            CallAudioRecorder.registerExternalActiveFile(file)
            runCatching { Api.telos_set_recording(true) }.onFailure {
                Log.w(TAG, "Failed to enable baresip recording hook", it)
                CallAudioRecorder.registerExternalActiveFile(null)
                activeFile = null
                return false
            }
            _isRecording.value = true
            _duration.value = 0
            timerJob?.cancel()
            timerJob = scope.launch {
                while (isActive) {
                    delay(1_000)
                    if (_isRecording.value) _duration.value += 1
                }
            }
            val worker = Thread(
                { encodeLoop(file, quality) },
                "TelosSipRecEncoder",
            ).apply {
                isDaemon = true
                start()
            }
            workerThread = worker
            return true
        }
    }

    /** Invoked from baresip's TX/RX audio threads via [BaresipService.audioFrame]. */
    fun onAudioFrame(rx: Boolean, sampleRate: Int, pcm: ByteArray) {
        if (!_isRecording.value || stopRequested.get() || pcm.size < 2 || sampleRate <= 0) return
        lock.withLock {
            if (!_isRecording.value || stopRequested.get()) return
            if (encoderSampleRate == 0) {
                encoderSampleRate = sampleRate.coerceIn(8_000, 48_000)
            }
            val aligned = if (sampleRate == encoderSampleRate) {
                pcm
            } else {
                PcmAudioProcessing.resamplePcm16(pcm, pcm.size, sampleRate, encoderSampleRate)
            }
            if (rx) {
                rxBuffer = appendBounded(rxBuffer, aligned)
            } else {
                txBuffer = appendBounded(txBuffer, aligned)
            }
            dataAvailable.signalAll()
        }
    }

    fun stop(): File? {
        val worker: Thread?
        val file: File?
        lock.withLock {
            if (!_isRecording.value) return null
            stopRequested.set(true)
            timerJob?.cancel()
            timerJob = null
            if (BaresipService.available) {
                runCatching { Api.telos_set_recording(false) }
            }
            worker = workerThread
            workerThread = null
            file = activeFile
            dataAvailable.signalAll()
        }
        if (worker != null && worker !== Thread.currentThread()) {
            runCatching { worker.join(2_000L) }
        }
        lock.withLock {
            activeFile = null
            txBuffer = ByteArray(0)
            rxBuffer = ByteArray(0)
            encoderSampleRate = 0
            _isRecording.value = false
            _duration.value = 0
        }
        CallAudioRecorder.registerExternalActiveFile(null)
        return CallAudioRecorder.finalizeCompletedFile(file)
    }

    private fun encodeLoop(file: File, quality: RecordingQuality) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
        var encoder: PcmToM4aEncoder? = null
        var mixOut = ByteArray(0)

        try {
            while (true) {
                var txChunk: ByteArray? = null
                var rxChunk: ByteArray? = null
                var rate = 0
                var draining = false

                lock.withLock {
                    if (!stopRequested.get() && txBuffer.isEmpty() && rxBuffer.isEmpty()) {
                        runCatching { dataAvailable.await(30L, TimeUnit.MILLISECONDS) }
                    }
                    rate = encoderSampleRate
                    draining = stopRequested.get()
                    if (rate > 0) {
                        val frameBytes = ((rate / 50) * 2).coerceAtLeast(320) // 20ms mono PCM16
                        val bothReady = txBuffer.isNotEmpty() && rxBuffer.isNotEmpty()
                        val txBackedUp = txBuffer.size >= frameBytes * 2
                        val rxBackedUp = rxBuffer.size >= frameBytes * 2
                        if (bothReady || txBackedUp || rxBackedUp || draining) {
                            if (txBuffer.isNotEmpty()) {
                                val take = if (draining) txBuffer.size else minOf(txBuffer.size, frameBytes)
                                txChunk = txBuffer.copyOfRange(0, take)
                                txBuffer = txBuffer.copyOfRange(take, txBuffer.size)
                            }
                            if (rxBuffer.isNotEmpty()) {
                                val take = if (draining) rxBuffer.size else minOf(rxBuffer.size, frameBytes)
                                rxChunk = rxBuffer.copyOfRange(0, take)
                                rxBuffer = rxBuffer.copyOfRange(take, rxBuffer.size)
                            }
                        } else if (!stopRequested.get()) {
                            runCatching { dataAvailable.await(20L, TimeUnit.MILLISECONDS) }
                        }
                    }
                }

                val hasData = (txChunk != null && txChunk.isNotEmpty()) || (rxChunk != null && rxChunk.isNotEmpty())
                if (hasData && rate > 0) {
                    if (encoder == null) {
                        encoder = runCatching {
                            PcmToM4aEncoder(file, rate, quality.bitRate)
                        }.onFailure {
                            Log.w(TAG, "Failed to initialize SIP AAC encoder", it)
                        }.getOrNull()
                        if (encoder == null) break
                    }
                    val tx = txChunk ?: ByteArray(0)
                    val rx = rxChunk ?: ByteArray(0)
                    val needed = maxOf(tx.size, rx.size)
                    if (mixOut.size < needed) mixOut = ByteArray(needed)
                    val mixedLen = PcmAudioProcessing.mixPcm16(tx, tx.size, rx, rx.size, mixOut)
                    encoder.write(mixOut, 0, mixedLen)
                } else if (draining) {
                    break
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "SIP recording loop failed", t)
        } finally {
            encoder?.finish()
        }
    }

    private fun appendBounded(existing: ByteArray, incoming: ByteArray): ByteArray {
        val total = existing.size + incoming.size
        if (total <= MAX_QUEUE_BYTES) {
            val combined = ByteArray(total)
            System.arraycopy(existing, 0, combined, 0, existing.size)
            System.arraycopy(incoming, 0, combined, existing.size, incoming.size)
            return combined
        }
        val keepExisting = (MAX_QUEUE_BYTES - incoming.size).coerceAtLeast(0)
        val drop = existing.size - keepExisting
        val combined = ByteArray(keepExisting + minOf(incoming.size, MAX_QUEUE_BYTES))
        if (keepExisting > 0) {
            System.arraycopy(existing, drop, combined, 0, keepExisting)
        }
        val inStart = (incoming.size - (combined.size - keepExisting)).coerceAtLeast(0)
        System.arraycopy(incoming, inStart, combined, keepExisting, combined.size - keepExisting)
        return combined
    }
}
