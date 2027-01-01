package de.mm20.launcher2.services.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

sealed class SpeechRecognitionResult {
    data class Partial(val text: String) : SpeechRecognitionResult()
    data class Final(val text: String) : SpeechRecognitionResult()
    data class Error(val message: String) : SpeechRecognitionResult()
}

/**
 * Session bookkeeping for [OfflineSpeechEngine], kept free of Android/Vosk types so it can be
 * unit-tested: every start gets a fresh generation, stop/release invalidate the running one,
 * and a cached model is only reused for the language it was loaded for.
 */
internal class SpeechSessionGate {
    @Volatile
    private var generation = 0

    /** Starts a new session and returns its generation; any older session is superseded. */
    @Synchronized
    fun begin(): Int = ++generation

    /** Invalidates the running session (stop/release) without starting a new one. */
    @Synchronized
    fun invalidate() {
        generation++
    }

    fun isCurrent(gen: Int): Boolean = gen == generation

    companion object {
        /** True when there is no cached model, or it was loaded for another language. */
        fun needsReload(cachedLang: String?, requestedLang: String): Boolean =
            cachedLang != requestedLang
    }
}

class OfflineSpeechEngine(
    private val context: Context,
    private val modelManager: OfflineSttModelManager
) {
    companion object {
        private const val TAG = "OfflineSpeechEngine"
        private const val SAMPLE_RATE = 16000
    }

    private val _results = MutableSharedFlow<SpeechRecognitionResult>(extraBufferCapacity = 64)
    val results: SharedFlow<SpeechRecognitionResult> = _results.asSharedFlow()

    // INVARIANT: the recording job owns its AudioRecord and Recognizer and is the only code
    // that closes them; stop/release only signal it (flag + AudioRecord.stop, which unblocks
    // the blocking read) and never close native objects the job may still be using. The
    // cached Model is closed only when no job can hold a Recognizer built on it: either no
    // job is active, or the job itself closes it on the way out after release().
    private val lock = Any()
    private val startMutex = Mutex()
    private val gate = SpeechSessionGate()

    @Volatile
    private var isRecording = false

    // All of these are guarded by [lock].
    private var model: Model? = null
    private var modelLang: String? = null
    private var activeJob: Job? = null
    private var activeRecord: AudioRecord? = null
    private var activeGeneration = 0
    private var startingSession = false
    private var releaseRequested = false

    /** Caller must hold [lock]. Closes the cached model once nothing can still use it. */
    private fun closeModelIfReleasedLocked() {
        if (releaseRequested && activeJob == null && !startingSession) {
            model?.close()
            model = null
            modelLang = null
            releaseRequested = false
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun startListening(
        langCode: String,
        isIncognito: Boolean = false,
        scope: CoroutineScope
    ) = withContext(Dispatchers.IO) {
        // Concurrent starts are serialized; stop/release stay non-suspending and only signal.
        startMutex.withLock { startListeningLocked(langCode, isIncognito, scope) }
    }

    private suspend fun startListeningLocked(
        langCode: String,
        isIncognito: Boolean,
        scope: CoroutineScope
    ) {
        // Serialize restarts: signal the previous session and wait for its job to close its
        // Recognizer/AudioRecord before touching the cached model or starting a new session.
        // No lock is held while joining, so the job can always finish.
        val previous = synchronized(lock) { activeJob }
        if (previous != null && !previous.isCompleted) {
            stopListening()
            previous.join()
        }

        val modelDir = modelManager.getModelDir(langCode)
        if (!modelManager.isModelInstalled(langCode)) {
            _results.emit(SpeechRecognitionResult.Error("STT model for $langCode is not installed."))
            return
        }

        // Claim the session before creating any native object, so a concurrent release()
        // defers closing the model until this start has finished or failed.
        val generation = synchronized(lock) {
            releaseRequested = false
            startingSession = true
            gate.begin().also { activeGeneration = it }
        }
        var recognizer: Recognizer? = null
        var record: AudioRecord? = null
        var jobLaunched = false
        try {
            // Reuse the cached model only for its own language. Loading happens outside
            // [lock] so stop/release from the main thread never wait on it; no job is
            // running here (joined above), so no Recognizer uses the old model.
            val cached = synchronized(lock) {
                if (model != null && !SpeechSessionGate.needsReload(modelLang, langCode)) {
                    model
                } else {
                    model?.close()
                    model = null
                    modelLang = null
                    null
                }
            }
            val sessionModel = cached ?: Model(modelDir.absolutePath).also { loaded ->
                synchronized(lock) {
                    model = loaded
                    modelLang = langCode
                }
            }
            recognizer = Recognizer(sessionModel, SAMPLE_RATE.toFloat())

            val bufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                _results.emit(SpeechRecognitionResult.Error("AudioRecord initialization failed."))
                recognizer.close()
                record.release()
                recognizer = null
                record = null
                synchronized(lock) {
                    startingSession = false
                    if (activeGeneration == generation) isRecording = false
                    closeModelIfReleasedLocked()
                }
                return
            }

            val rec = recognizer!!
            val audio = record!!
            synchronized(lock) {
                activeRecord = audio
                // A stop/release that raced in during setup already invalidated the
                // generation; the job below then exits immediately and cleans up.
                isRecording = gate.isCurrent(generation)
                startingSession = false
            }
            audio.startRecording()

            val job = scope.launch(Dispatchers.IO) {
                val buffer = ByteArray(4096)
                try {
                    while (isRecording && gate.isCurrent(generation) &&
                        audio.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    ) {
                        val read = audio.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            if (rec.acceptWaveForm(buffer, read)) {
                                val text = parseTextFromJson(rec.result)
                                if (text.isNotBlank()) {
                                    _results.emit(SpeechRecognitionResult.Final(text))
                                }
                            } else {
                                val partial = parsePartialFromJson(rec.partialResult)
                                if (partial.isNotBlank()) {
                                    _results.emit(SpeechRecognitionResult.Partial(partial))
                                }
                            }
                        }
                    }

                    // Flush final result. A restart joins this job before starting, so this
                    // can never leak into the next session.
                    val text = parseTextFromJson(rec.finalResult)
                    if (text.isNotBlank()) {
                        _results.emit(SpeechRecognitionResult.Final(text))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isIncognito) {
                        Log.e(TAG, "Error during audio recording/inference", e)
                    }
                    _results.emit(SpeechRecognitionResult.Error(e.localizedMessage ?: "Inference error"))
                } finally {
                    // The job owns these: nobody else closes them.
                    releaseAudio(audio)
                    runCatching { rec.close() }
                    synchronized(lock) {
                        if (activeGeneration == generation) {
                            activeJob = null
                            activeRecord = null
                            if (gate.isCurrent(generation)) isRecording = false
                        }
                        closeModelIfReleasedLocked()
                    }
                }
            }
            jobLaunched = true
            synchronized(lock) {
                if (activeGeneration == generation) activeJob = job
            }
        } catch (e: CancellationException) {
            // Once the job is launched it owns the Recognizer/AudioRecord; closing them
            // here as well would race its finally block.
            if (!jobLaunched) {
                runCatching { recognizer?.close() }
                record?.let { releaseAudio(it) }
            }
            synchronized(lock) {
                startingSession = false
                if (activeGeneration == generation) {
                    activeRecord = null
                    isRecording = false
                }
                closeModelIfReleasedLocked()
            }
            throw e
        } catch (e: Exception) {
            if (!isIncognito) {
                Log.e(TAG, "Failed to start OfflineSpeechEngine", e)
            }
            if (!jobLaunched) {
                runCatching { recognizer?.close() }
                record?.let { releaseAudio(it) }
            }
            synchronized(lock) {
                startingSession = false
                if (activeGeneration == generation) {
                    activeRecord = null
                    isRecording = false
                }
                closeModelIfReleasedLocked()
            }
            _results.emit(SpeechRecognitionResult.Error(e.localizedMessage ?: "Failed to start engine"))
        }
    }

    fun stopListening() {
        val record = synchronized(lock) {
            isRecording = false
            gate.invalidate()
            activeRecord
        }
        // Stopping the record unblocks the job's blocking read; the job then flushes the
        // final result and closes its Recognizer/AudioRecord itself. Cancelling the job
        // would not interrupt the native read, so it is deliberately not cancelled here.
        stopAudio(record)
    }

    fun release() {
        val record = synchronized(lock) {
            isRecording = false
            gate.invalidate()
            releaseRequested = true
            closeModelIfReleasedLocked()
            // Otherwise the running job (or the in-flight start) closes the model once its
            // Recognizer is closed; startListening() joins it before reusing the engine.
            activeRecord
        }
        stopAudio(record)
    }

    private fun stopAudio(record: AudioRecord?) {
        try {
            if (record?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping AudioRecord", e)
        }
    }

    private fun releaseAudio(record: AudioRecord) {
        stopAudio(record)
        try {
            record.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing AudioRecord", e)
        }
    }

    private fun parseTextFromJson(jsonStr: String): String {
        return try {
            JSONObject(jsonStr).optString("text", "")
        } catch (e: Exception) {
            ""
        }
    }

    private fun parsePartialFromJson(jsonStr: String): String {
        return try {
            JSONObject(jsonStr).optString("partial", "")
        } catch (e: Exception) {
            ""
        }
    }
}
