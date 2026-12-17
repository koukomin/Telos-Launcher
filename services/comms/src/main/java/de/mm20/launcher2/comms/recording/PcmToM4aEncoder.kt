package de.mm20.launcher2.comms.recording

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Streams 16-bit signed little-endian mono PCM frames into an AAC-LC MPEG-4 (`.m4a`) file.
 * Thread-safe so callers can feed frames from an audio capture thread and finalize from a
 * shutdown/stop thread without racing `MediaCodec` or `MediaMuxer`.
 */
internal class PcmToM4aEncoder(
    private val outputFile: File,
    private val sampleRate: Int,
    private val bitRate: Int,
) {
    private val lock = Any()
    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private var trackIndex = -1
    private var muxerStarted = false
    private var closed = false
    private var totalSamplesWritten = 0L
    private var encodedBytesWritten = 0L

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, max(16_384, sampleRate / 2))
        }
        val createdCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            createdCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            createdCodec.start()
        } catch (t: Throwable) {
            runCatching { createdCodec.release() }
            throw t
        }
        codec = createdCodec
        muxer = try {
            MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (t: Throwable) {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            throw t
        }
    }

    /** Feeds mono PCM16LE audio bytes into the AAC encoder. */
    fun write(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size - offset): Boolean {
        val evenLength = (length / 2) * 2
        if (evenLength <= 0) return true
        synchronized(lock) {
            if (closed) return false
            var pos = offset
            val end = offset + evenLength
            while (pos < end) {
                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inputIndex >= 0) {
                    val inputBuffer = codec.getInputBuffer(inputIndex) ?: return false
                    inputBuffer.clear()
                    val chunk = min(end - pos, (inputBuffer.remaining() / 2) * 2)
                    if (chunk <= 0) break
                    inputBuffer.put(pcm, pos, chunk)
                    val ptsUs = (totalSamplesWritten * 1_000_000L) / sampleRate
                    codec.queueInputBuffer(inputIndex, 0, chunk, ptsUs, 0)
                    totalSamplesWritten += chunk / 2
                    pos += chunk
                }
                drainOutput(endOfStream = false)
            }
            return true
        }
    }

    /** Signals EOS, flushes remaining AAC packets, and closes codec + muxer. */
    fun finish(): Boolean {
        synchronized(lock) {
            if (closed) return outputFile.exists() && outputFile.length() > 128L
            closed = true
            var ok: Boolean
            try {
                // Queue End-Of-Stream so AAC encoder flushes buffered frames.
                var eosQueued = false
                for (i in 0 until 20) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val ptsUs = (totalSamplesWritten * 1_000_000L) / sampleRate
                        codec.queueInputBuffer(inputIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosQueued = true
                        break
                    }
                    drainOutput(endOfStream = false)
                }
                if (eosQueued) {
                    drainOutput(endOfStream = true)
                }
                ok = muxerStarted && encodedBytesWritten > 0L
            } catch (_: Throwable) {
                ok = false
            } finally {
                if (muxerStarted) {
                    runCatching { muxer.stop() }
                }
                runCatching { muxer.release() }
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            if (!ok || !outputFile.exists() || outputFile.length() <= 128L) {
                runCatching { outputFile.delete() }
                return false
            }
            return true
        }
    }

    private fun drainOutput(endOfStream: Boolean) {
        var emptyIterations = 0
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) TIMEOUT_US else 0L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++emptyIterations > 40) return
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIndex >= 0 -> {
                    emptyIterations = 0
                    val outBuffer = codec.getOutputBuffer(outIndex)
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (!isConfig && bufferInfo.size > 0 && muxerStarted && outBuffer != null) {
                        outBuffer.position(bufferInfo.offset)
                        outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outBuffer, bufferInfo)
                        encodedBytesWritten += bufferInfo.size
                    }
                    val sawEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outIndex, false)
                    if (sawEos) return
                }
                else -> return
            }
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}
