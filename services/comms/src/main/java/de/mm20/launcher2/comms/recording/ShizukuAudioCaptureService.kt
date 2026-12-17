package de.mm20.launcher2.comms.recording

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Shizuku UserService executing inside UID 2000 (`com.android.shell`) or UID 0 (`root`).
 *
 * Unlike `pm grant CAPTURE_AUDIO_OUTPUT` (which Android rejects for signature|privileged
 * permissions), running `AudioRecord` directly inside UID 2000 attributes audio capture to
 * `com.android.shell`, which holds `CAPTURE_AUDIO_OUTPUT` on standard AOSP builds and can
 * open `AudioSource.VOICE_CALL` to capture both call parties — including over Bluetooth.
 *
 * Raw 16-bit mono PCM is streamed back to Telos over a [ParcelFileDescriptor] pipe; this
 * privileged process never reads or writes Telos's private encrypted storage.
 */
class ShizukuAudioCaptureService : IAudioCaptureService.Stub {

    private val baseContext: Context?
    private val lock = Any()
    private val running = AtomicBoolean(false)

    @Volatile
    private var lastErrorMessage: String = ""

    private var activeRecorder: AudioRecord? = null
    private var readerThread: Thread? = null
    private var readPipe: ParcelFileDescriptor? = null
    private var writePipe: ParcelFileDescriptor? = null

    @Suppress("unused")
    constructor() : super() {
        this.baseContext = null
    }

    @Suppress("unused")
    constructor(context: Context) : super() {
        this.baseContext = context
    }

    override fun getUid(): Int = Process.myUid()

    override fun getLastError(): String = lastErrorMessage

    @SuppressLint("MissingPermission")
    override fun startCapture(audioSource: Int, sampleRate: Int): ParcelFileDescriptor? {
        synchronized(lock) {
            stopCaptureLocked()
            lastErrorMessage = ""

            if (audioSource !in PcmAudioProcessing.ALLOWED_CAPTURE_SOURCES) {
                lastErrorMessage = "Rejected unsupported audio source: $audioSource"
                return null
            }
            if (sampleRate !in 8_000..48_000) {
                lastErrorMessage = "Rejected unsupported sample rate: $sampleRate"
                return null
            }

            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) {
                lastErrorMessage = "AudioRecord.getMinBufferSize failed ($minBuf) for $sampleRate Hz"
                return null
            }
            val bufferBytes = maxOf(minBuf * 2, sampleRate / 5 * 2) // >= 200ms PCM16 mono

            val recorder = createRecorder(audioSource, sampleRate, bufferBytes) ?: return null
            try {
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    lastErrorMessage = "AudioRecord failed to enter RECORDSTATE_RECORDING for source $audioSource"
                    runCatching { recorder.release() }
                    return null
                }
            } catch (t: Throwable) {
                lastErrorMessage = "startRecording failed for source $audioSource: ${t.javaClass.simpleName}: ${t.message}"
                runCatching { recorder.release() }
                return null
            }

            val pipe = try {
                ParcelFileDescriptor.createPipe()
            } catch (t: Throwable) {
                lastErrorMessage = "createPipe failed: ${t.message}"
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                return null
            }

            activeRecorder = recorder
            readPipe = pipe[0]
            writePipe = pipe[1]
            running.set(true)

            val outputStream = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            val thread = Thread({
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
                val chunk = ByteArray(maxOf(2_048, minBuf))
                try {
                    while (running.get()) {
                        val read = recorder.read(chunk, 0, chunk.size)
                        if (read > 0) {
                            outputStream.write(chunk, 0, read)
                        } else if (read < 0) {
                            lastErrorMessage = "AudioRecord.read returned error $read"
                            break
                        }
                    }
                } catch (_: IOException) {
                    // Expected when the client closes its read end of the pipe.
                } catch (t: Throwable) {
                    lastErrorMessage = "Capture loop failed: ${t.javaClass.simpleName}: ${t.message}"
                } finally {
                    running.set(false)
                    runCatching { outputStream.close() }
                    synchronized(lock) {
                        if (activeRecorder === recorder) {
                            runCatching { recorder.stop() }
                            runCatching { recorder.release() }
                            activeRecorder = null
                        }
                    }
                }
            }, "TelosShizukuAudio").apply {
                isDaemon = true
                start()
            }
            readerThread = thread
            // Binder duplicates the FD for the caller; we retain ownership until stopCapture().
            return pipe[0]
        }
    }

    override fun stopCapture() {
        synchronized(lock) {
            stopCaptureLocked()
        }
    }

    override fun destroy() {
        synchronized(lock) {
            stopCaptureLocked()
        }
        exitProcess(0)
    }

    private fun stopCaptureLocked() {
        running.set(false)
        val rec = activeRecorder
        activeRecorder = null
        runCatching { rec?.stop() }
        runCatching { writePipe?.close() }
        writePipe = null
        val t = readerThread
        readerThread = null
        if (t != null && t !== Thread.currentThread()) {
            runCatching { t.join(500L) }
        }
        runCatching { rec?.release() }
        runCatching { readPipe?.close() }
        readPipe = null
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(audioSource: Int, sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val shellContext = resolveShellAttributionContext()
        val attempts = mutableListOf<() -> AudioRecord>()

        // On Android 12+ (API 31+), attributing to com.android.shell ensures AudioPolicyService
        // evaluates CAPTURE_AUDIO_OUTPUT against UID 2000 instead of the caller package.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && shellContext != null) {
            attempts += {
                AudioRecord.Builder()
                    .setContext(shellContext)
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
            try {
                val rec = attempt()
                if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
                lastErrorMessage = "AudioRecord not initialized (state=${rec.state}) for source $audioSource"
                runCatching { rec.release() }
            } catch (t: Throwable) {
                lastErrorMessage = "AudioRecord build failed for source $audioSource: ${t.javaClass.simpleName}: ${t.message}"
            }
        }
        return null
    }

    private fun resolveShellAttributionContext(): Context? {
        if (Process.myUid() != Process.SHELL_UID) return baseContext
        val ctx = baseContext ?: resolveSystemContextViaActivityThread() ?: return null
        return runCatching {
            ctx.createPackageContext("com.android.shell", Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull() ?: ctx
    }

    @SuppressLint("PrivateApi")
    private fun resolveSystemContextViaActivityThread(): Context? = runCatching {
        val activityThreadClass = Class.forName("android.app.ActivityThread")
        val currentThread = activityThreadClass.getMethod("currentActivityThread").invoke(null)
            ?: activityThreadClass.getMethod("systemMain").invoke(null)
        activityThreadClass.getMethod("getSystemContext").invoke(currentThread) as? Context
    }.getOrNull()
}
