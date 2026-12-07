package de.mm20.launcher2.ui.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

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

    private val _results = MutableSharedFlow<SpeechRecognitionResult>(extraBufferCapacity = 64)
    val results: SharedFlow<SpeechRecognitionResult> = _results.asSharedFlow()

    private var audioRecord: AudioRecord? = null
    private var recognizer: Recognizer? = null
    private var model: Model? = null
    private var recordingJob: Job? = null
    private var isRecording = false

    @SuppressLint("MissingPermission")
    suspend fun startListening(
        langCode: String,
        isIncognito: Boolean = false,
        scope: CoroutineScope
    ) = withContext(Dispatchers.IO) {
        if (isRecording) stopListening()

        val modelDir = modelManager.getModelDir(langCode)
        if (!modelManager.isModelInstalled(langCode)) {
            _results.emit(SpeechRecognitionResult.Error("STT model for $langCode is not installed."))
            return@withContext
        }

        try {
            if (model == null) {
                model = Model(modelDir.absolutePath)
            }
            recognizer = Recognizer(model, SAMPLE_RATE.toFloat())

            val bufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                _results.emit(SpeechRecognitionResult.Error("AudioRecord initialization failed."))
                release()
                return@withContext
            }

            audioRecord?.startRecording()
            isRecording = true

            recordingJob = scope.launch(Dispatchers.IO) {
                val buffer = ByteArray(4096)
                try {
                    while (isRecording && audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        val read = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                        if (read > 0) {
                            val rec = recognizer ?: break
                            if (rec.acceptWaveForm(buffer, read)) {
                                val jsonStr = rec.result
                                val text = parseTextFromJson(jsonStr)
                                if (text.isNotBlank()) {
                                    _results.emit(SpeechRecognitionResult.Final(text))
                                }
                            } else {
                                val jsonStr = rec.partialResult
                                val partial = parsePartialFromJson(jsonStr)
                                if (partial.isNotBlank()) {
                                    _results.emit(SpeechRecognitionResult.Partial(partial))
                                }
                            }
                        }
                    }

                    // Flush final result
                    recognizer?.finalResult?.let { jsonStr ->
                        val text = parseTextFromJson(jsonStr)
                        if (text.isNotBlank()) {
                            _results.emit(SpeechRecognitionResult.Final(text))
                        }
                    }
                } catch (e: Exception) {
                    if (!isIncognito) {
                        Log.e(TAG, "Error during audio recording/inference", e)
                    }
                    _results.emit(SpeechRecognitionResult.Error(e.localizedMessage ?: "Inference error"))
                } finally {
                    releaseAudio()
                }
            }
        } catch (e: Exception) {
            if (!isIncognito) {
                Log.e(TAG, "Failed to start OfflineSpeechEngine", e)
            }
            _results.emit(SpeechRecognitionResult.Error(e.localizedMessage ?: "Failed to start engine"))
            release()
        }
    }

    fun stopListening() {
        isRecording = false
        recordingJob?.cancel()
        recordingJob = null
        releaseAudio()
    }

    fun release() {
        stopListening()
        recognizer?.close()
        recognizer = null
        model?.close()
        model = null
    }

    private fun releaseAudio() {
        try {
            if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                audioRecord?.stop()
            }
            audioRecord?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing AudioRecord", e)
        } finally {
            audioRecord = null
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
