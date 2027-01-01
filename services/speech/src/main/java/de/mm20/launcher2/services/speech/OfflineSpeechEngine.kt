package de.mm20.launcher2.services.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

sealed class SpeechRecognitionResult {
    data class Partial(val text: String) : SpeechRecognitionResult()
    data class Final(val text: String) : SpeechRecognitionResult()
    data class Error(val message: String) : SpeechRecognitionResult()
}

class OfflineSpeechEngine(
    private val context: Context,
    private val modelManager: OfflineSttModelManager
) {
    companion object {
        private const val TAG = "OfflineSpeechEngine"
        private const val SAMPLE_RATE = 16000
    }

    private val sessions = SpeechSessionCoordinator<Model>(closeModel = { it.close() })
    // Partial results may coalesce when a slow collector falls behind. A final result is
    // the last emission of its generation, so it cannot be displaced by later partials.
    private val _results = MutableSharedFlow<SpeechRecognitionResult>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val results: SharedFlow<SpeechRecognitionResult> = _results.asSharedFlow()

    @SuppressLint("MissingPermission")
    suspend fun startListening(
        langCode: String,
        isIncognito: Boolean = false,
        scope: CoroutineScope,
    ) {
        currentCoroutineContext().ensureActive()
        val generation = sessions.begin()
        sessions.launch(generation, scope) { recordSession(generation, langCode, isIncognito) }
    }

    private fun publish(generation: Int, result: SpeechRecognitionResult) {
        sessions.publishIfCurrent(generation) { _results.tryEmit(result) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun recordSession(generation: Int, langCode: String, isIncognito: Boolean) {
        var privateModel: Model? = null
        var recognizer: Recognizer? = null
        var audioRecord: AudioRecord? = null
        val buffer = ByteArray(4096)
        try {
            currentCoroutineContext().ensureActive()
            if (!sessions.isCurrent(generation)) return
            if (!modelManager.isModelInstalled(langCode)) {
                publish(generation, SpeechRecognitionResult.Error("STT model for $langCode is not installed."))
                return
            }
            val modelDir = modelManager.getModelDir(langCode)
            val model = if (isIncognito) {
                sessions.discardCachedModel()
                Model(modelDir.absolutePath).also { privateModel = it }
            } else sessions.modelFor(langCode) { Model(modelDir.absolutePath) }

            currentCoroutineContext().ensureActive()
            if (!sessions.isCurrent(generation)) return
            val rec = Recognizer(model, SAMPLE_RATE.toFloat())
            recognizer = rec
            val bufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)
            val audio = AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, bufferSize,
            )
            audioRecord = audio
            if (audio.state != AudioRecord.STATE_INITIALIZED) {
                publish(generation, SpeechRecognitionResult.Error("AudioRecord initialization failed."))
                return
            }
            currentCoroutineContext().ensureActive()
            if (!sessions.isCurrent(generation)) return
            audio.startRecording()
            while (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                currentCoroutineContext().ensureActive()
                if (!sessions.isCurrent(generation)) return
                // Cancellation gets a bounded opportunity to stop microphone ownership,
                // without another thread calling stop/release on the native recorder.
                val read = audio.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                when {
                    read < 0 -> throw IllegalStateException("AudioRecord read failed: $read")
                    read == 0 -> delay(10)
                    rec.acceptWaveForm(buffer, read) -> {
                        val text = parseTextFromJson(rec.result)
                        if (text.isNotBlank()) {
                            publish(generation, SpeechRecognitionResult.Final(text))
                            return
                        }
                    }
                    else -> {
                        val partial = parsePartialFromJson(rec.partialResult)
                        if (partial.isNotBlank()) publish(generation, SpeechRecognitionResult.Partial(partial))
                    }
                }
            }
            // Only a naturally ended, still-current session may flush. stop/release cancel
            // the job; flushing then would deliver an old editor's text to a new collector.
            currentCoroutineContext().ensureActive()
            if (sessions.isCurrent(generation)) {
                val text = parseTextFromJson(rec.finalResult)
                if (text.isNotBlank()) publish(generation, SpeechRecognitionResult.Final(text))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!isIncognito) Log.e(TAG, "Offline speech recognition failed", error)
            publish(generation, SpeechRecognitionResult.Error(error.localizedMessage ?: "Inference error"))
        } finally {
            // All native objects were created and are closed by this worker. In particular,
            // its job completes only after closing the Recognizer, before another model can
            // be loaded or a pending release is allowed to close the cached model.
            buffer.fill(0)
            audioRecord?.let { audio ->
                runCatching { if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop() }
                runCatching { audio.release() }
            }
            runCatching { recognizer?.close() }
            runCatching { privateModel?.close() }
        }
    }

    fun stopListening() = sessions.stop()

    fun release() = sessions.stop(releaseModel = true)

    private fun parseTextFromJson(jsonStr: String): String =
        runCatching { JSONObject(jsonStr).optString("text", "") }.getOrDefault("")

    private fun parsePartialFromJson(jsonStr: String): String =
        runCatching { JSONObject(jsonStr).optString("partial", "") }.getOrDefault("")
}
