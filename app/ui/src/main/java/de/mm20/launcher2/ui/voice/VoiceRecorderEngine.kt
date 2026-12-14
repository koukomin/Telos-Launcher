package de.mm20.launcher2.ui.voice

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import de.mm20.launcher2.comms.recording.RecordingQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The file formats of Telos Voice Recorder. Opus needs Android 10. */
enum class VoiceFormat(val key: String, val extension: String, val mime: String) {
    Aac("aac", "m4a", "audio/mp4"),
    Opus("opus", "ogg", "audio/ogg");

    val available: Boolean get() = this == Aac || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key && it.available } ?: Aac
    }
}

/** What the microphone is tuned for */
enum class VoiceMode(val key: String, val source: Int) {
    Standard("standard", MediaRecorder.AudioSource.MIC),
    /** Tuned for speech: meetings, interviews, notes */
    Voice("voice", MediaRecorder.AudioSource.VOICE_RECOGNITION);

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: Standard
    }
}

/** The settings of Telos Voice Recorder, kept in the app's preferences */
class VoiceRecorderSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("telos_voice_recorder", Context.MODE_PRIVATE)

    var format: VoiceFormat
        get() = VoiceFormat.fromKey(prefs.getString("format", null))
        set(value) = prefs.edit().putString("format", value.key).apply()

    var mode: VoiceMode
        get() = VoiceMode.fromKey(prefs.getString("mode", null))
        set(value) = prefs.edit().putString("mode", value.key).apply()

    var quality: RecordingQuality
        get() = RecordingQuality.fromKey(prefs.getString("quality", null))
        set(value) = prefs.edit().putString("quality", value.key).apply()

    /** Play recordings through the loudspeaker (true) or the earpiece (false) */
    var speaker: Boolean
        get() = prefs.getBoolean("speaker", true)
        set(value) = prefs.edit().putBoolean("speaker", value).apply()

    /** Automatically start recording as soon as the app opens. Default OFF. */
    var autoStart: Boolean
        get() = prefs.getBoolean("auto_start", false)
        set(value) = prefs.edit().putBoolean("auto_start", value).apply()

    /** Write `.nomedia` in the recordings folder so galleries and Telos Media skip it. Off by default. */
    var hideFromMedia: Boolean
        get() = prefs.getBoolean("hide_from_media", false)
        set(value) {
            prefs.edit().putBoolean("hide_from_media", value).apply()
        }

    fun applyNomedia(context: Context) {
        val dir = File(context.filesDir, "VoiceRecordings").apply { mkdirs() }
        val marker = File(dir, ".nomedia")
        if (hideFromMedia) {
            if (!marker.exists()) runCatching { marker.createNewFile() }
        } else if (marker.exists()) {
            runCatching { marker.delete() }
        }
    }
}

data class VoiceRecording(
    val file: File,
    val name: String,
    val modified: Long,
    val durationMs: Long,
    val format: VoiceFormat,
)

enum class VoiceStatus { Idle, Recording, Paused }
enum class VoiceRecordingError { Start, Save, PauseResume }

data class VoiceRecorderState(
    val status: VoiceStatus = VoiceStatus.Idle,
    val elapsedMs: Long = 0,
    /** The last amplitudes, 0..32767, newest last, for the waveform */
    val amplitudes: List<Int> = emptyList(),
    val error: VoiceRecordingError? = null,
)

/**
 * Records the microphone to a file in the app's own storage, like Telos Phone does for calls. It
 * runs in the launcher process and is kept alive by [VoiceRecorderService] while it records.
 */
object VoiceRecorderEngine {

    private val _state = MutableStateFlow(VoiceRecorderState())
    val state: StateFlow<VoiceRecorderState> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null
    @Volatile private var file: File? = null
    private var segmentStart = 0L
    private var accumulated = 0L
    private var timer: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun directory(context: Context): File = File(context.filesDir, "VoiceRecordings").apply {
        mkdirs()
        VoiceRecorderSettings(context).applyNomedia(context)
    }

    @Synchronized
    fun start(context: Context): Boolean {
        if (_state.value.status != VoiceStatus.Idle) return true
        val settings = VoiceRecorderSettings(context)
        val format = settings.format
        val quality = settings.quality
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = try {
            reserveVoiceRecording(directory(context), stamp, format.extension)
        } catch (_: java.io.IOException) {
            reportStartFailure()
            return false
        } catch (_: SecurityException) {
            reportStartFailure()
            return false
        }
        file = out
        // MIC is tried after the chosen source, so that a device that refuses one still records
        val sources = listOf(settings.mode.source, MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.DEFAULT).distinct()
        var created: MediaRecorder? = null
        for (source in sources) {
            var rec: MediaRecorder? = null
            try {
                rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                rec.setAudioSource(source)
                when (format) {
                    VoiceFormat.Aac -> {
                        rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    }
                    VoiceFormat.Opus -> {
                        rec.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                        rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                    }
                }
                rec.setAudioSamplingRate(if (format == VoiceFormat.Opus) 48_000 else quality.sampleRate)
                rec.setAudioEncodingBitRate(quality.bitRate)
                rec.setOutputFile(out.absolutePath)
                rec.prepare()
                rec.start()
                created = rec
                break
            } catch (_: Exception) {
                runCatching { rec?.release() }
                created = null
            }
        }
        if (created == null) {
            out.delete()
            file = null
            reportStartFailure()
            return false
        }
        recorder = created
        accumulated = 0
        segmentStart = SystemClock.elapsedRealtime()
        _state.value = VoiceRecorderState(VoiceStatus.Recording)
        timer = scope.launch {
            while (isActive) {
                delay(80)
                tick()
            }
        }
        return true
    }

    @Synchronized
    private fun tick() {
        val current = _state.value
        if (current.status != VoiceStatus.Recording) return
        val amplitude = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        _state.value = current.copy(
            elapsedMs = accumulated + (SystemClock.elapsedRealtime() - segmentStart),
            amplitudes = (current.amplitudes + amplitude).takeLast(MAX_AMPLITUDES),
        )
    }

    @Synchronized
    fun pause() {
        val current = _state.value
        if (current.status != VoiceStatus.Recording) return
        val active = recorder ?: return
        try {
            active.pause()
        } catch (_: RuntimeException) {
            _state.value = current.copy(error = VoiceRecordingError.PauseResume)
            return
        }
        accumulated += SystemClock.elapsedRealtime() - segmentStart
        _state.value = current.copy(status = VoiceStatus.Paused, elapsedMs = accumulated, error = null)
    }

    @Synchronized
    fun resume() {
        val current = _state.value
        if (current.status != VoiceStatus.Paused) return
        val active = recorder ?: return
        try {
            active.resume()
        } catch (_: RuntimeException) {
            _state.value = current.copy(error = VoiceRecordingError.PauseResume)
            return
        }
        segmentStart = SystemClock.elapsedRealtime()
        _state.value = current.copy(status = VoiceStatus.Recording, error = null)
    }

    /** Stops and keeps the recording. Returns null if nothing usable was recorded. */
    @Synchronized
    fun stop(): File? = finish(keep = true)

    /** Stops and throws the recording away */
    @Synchronized
    fun cancel() {
        finish(keep = false)
    }

    private fun finish(keep: Boolean): File? {
        if (_state.value.status == VoiceStatus.Idle) return null
        timer?.cancel()
        timer = null
        val active = recorder
        val stopped = active != null && runCatching { active.stop() }.isSuccess
        runCatching { active?.release() }
        val saved = finishVoiceRecording(file, keep, stopped)
        recorder = null
        file = null
        _state.value = VoiceRecorderState(error = VoiceRecordingError.Save.takeIf { keep && saved == null })
        return saved
    }

    @Synchronized
    fun reportStartFailure() {
        if (_state.value.status == VoiceStatus.Idle) {
            _state.value = VoiceRecorderState(error = VoiceRecordingError.Start)
        }
    }

    @Synchronized
    fun clearError(error: VoiceRecordingError) {
        val current = _state.value
        if (current.error == error) _state.value = current.copy(error = null)
    }

    fun list(context: Context): List<VoiceRecording> {
        val retriever = MediaMetadataRetriever()
        return try {
            directory(context).listFiles()
                ?.filter { f -> VoiceFormat.entries.any { it.extension.equals(f.extension, true) } && f.length() > 128L && f != file }
                ?.sortedByDescending { it.lastModified() }
                ?.map { f ->
                    val duration = runCatching {
                        retriever.setDataSource(f.absolutePath)
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    }.getOrDefault(0L)
                    VoiceRecording(f, f.nameWithoutExtension, f.lastModified(), duration, VoiceFormat.entries.first { it.extension.equals(f.extension, true) })
                }
                .orEmpty()
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** A new name for a recording. Returns the renamed file, or null if the name is empty or taken. */
    fun rename(recording: VoiceRecording, newName: String): File? {
        val clean = newName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_").take(80)
        if (clean.isEmpty()) return null
        val target = File(recording.file.parentFile, clean + "." + recording.format.extension)
        if (target.exists()) return null
        return if (recording.file.renameTo(target)) target else null
    }

    const val MAX_AMPLITUDES = 60
}
