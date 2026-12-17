package de.mm20.launcher2.comms.recording

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin PCM16LE audio helpers shared by Tier 1 (Shizuku UserService),
 * Tier 2 (Accessibility / microphone capture), and Tier 3 (native SIP software mix).
 * Kept Android-free so every algorithm is covered by fast JVM unit tests.
 */
internal object PcmAudioProcessing {
    // Standard Android MediaRecorder.AudioSource integer constants (mirrored here for JVM tests).
    const val SOURCE_DEFAULT = 0
    const val SOURCE_MIC = 1
    const val SOURCE_VOICE_UPLINK = 2
    const val SOURCE_VOICE_DOWNLINK = 3
    const val SOURCE_VOICE_CALL = 4
    const val SOURCE_CAMCORDER = 5
    const val SOURCE_VOICE_RECOGNITION = 6
    const val SOURCE_VOICE_COMMUNICATION = 7
    const val SOURCE_UNPROCESSED = 9

    val ALLOWED_CAPTURE_SOURCES = setOf(
        SOURCE_DEFAULT,
        SOURCE_MIC,
        SOURCE_VOICE_UPLINK,
        SOURCE_VOICE_DOWNLINK,
        SOURCE_VOICE_CALL,
        SOURCE_CAMCORDER,
        SOURCE_VOICE_RECOGNITION,
        SOURCE_VOICE_COMMUNICATION,
        SOURCE_UNPROCESSED,
    )

    /**
     * Ordered candidate list of audio sources for a given capture privilege level and route.
     *
     * - [privileged] = true (Shizuku UID 2000 `com.android.shell` or root UID 0):
     *   Prefers telephony HAL mix ([SOURCE_VOICE_CALL]), which captures both local and remote
     *   audio even over Bluetooth HFP/SCO/LE Audio, then downlink/communication fallbacks.
     * - [privileged] = false (app or AccessibilityService process):
     *   Avoids `VOICE_CALL` on standard Android 10+ (where it fails or returns zeroed PCM) and
     *   starts with `VOICE_RECOGNITION` (earpiece/speaker acoustic capture) or
     *   `VOICE_COMMUNICATION` (Bluetooth).
     */
    fun candidateSources(
        privileged: Boolean,
        bluetooth: Boolean,
        sampleRate: Int,
        hasAccessibilityContext: Boolean = false,
    ): List<Pair<Int, Int>> = buildList {
        if (privileged) {
            // Telephony HAL voice mix captures both sides regardless of Bluetooth routing.
            add(SOURCE_VOICE_CALL to sampleRate)
            if (sampleRate != 16_000) add(SOURCE_VOICE_CALL to 16_000)
            add(SOURCE_VOICE_DOWNLINK to sampleRate)
            add(SOURCE_VOICE_COMMUNICATION to sampleRate)
            add(SOURCE_VOICE_RECOGNITION to sampleRate)
            add(SOURCE_MIC to sampleRate)
        } else if (bluetooth) {
            // Unprivileged process over Bluetooth: remote voice is inside the headset,
            // so VOICE_COMMUNICATION / MIC is the best available local capture path.
            if (hasAccessibilityContext) {
                add(SOURCE_VOICE_RECOGNITION to sampleRate)
            }
            add(SOURCE_VOICE_COMMUNICATION to sampleRate)
            add(SOURCE_MIC to sampleRate)
            add(SOURCE_DEFAULT to 16_000)
        } else {
            // Unprivileged earpiece/speaker capture: VOICE_RECOGNITION bypasses AEC on many OEMs
            // and is the AOSP-sanctioned source for AccessibilityService concurrent capture.
            add(SOURCE_VOICE_RECOGNITION to sampleRate)
            add(SOURCE_UNPROCESSED to sampleRate)
            add(SOURCE_VOICE_COMMUNICATION to sampleRate)
            add(SOURCE_MIC to sampleRate)
            add(SOURCE_CAMCORDER to sampleRate)
            add(SOURCE_DEFAULT to 16_000)
        }
    }.distinct()

    /** Computes RMS level (0..32767) of a 16-bit little-endian PCM byte slice. */
    fun computeRms(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size - offset): Double {
        val sampleCount = (length / 2).coerceAtLeast(0)
        if (sampleCount == 0) return 0.0
        var sumSq = 0.0
        var i = offset
        val end = offset + sampleCount * 2
        while (i < end) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample.toDouble() * sample.toDouble()
            i += 2
        }
        return sqrt(sumSq / sampleCount)
    }

    /** Returns peak absolute sample value (0..32768) in a PCM16LE byte slice. */
    fun computePeak(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size - offset): Int {
        val sampleCount = (length / 2).coerceAtLeast(0)
        if (sampleCount == 0) return 0
        var peak = 0
        var i = offset
        val end = offset + sampleCount * 2
        while (i < end) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val magnitude = abs(sample)
            if (magnitude > peak) peak = magnitude
            i += 2
        }
        return peak
    }

    /**
     * Mixes [tx] and [rx] PCM16LE mono frames into [out] with saturation clamping.
     * Any trailing bytes when lengths differ are copied cleanly from the longer stream.
     */
    fun mixPcm16(
        tx: ByteArray,
        txLen: Int,
        rx: ByteArray,
        rxLen: Int,
        out: ByteArray = ByteArray(maxOf(txLen, rxLen)),
    ): Int {
        val commonBytes = (min(txLen, rxLen) / 2) * 2
        var i = 0
        while (i < commonBytes) {
            val s1 = ((tx[i + 1].toInt() shl 8) or (tx[i].toInt() and 0xFF))
            val s2 = ((rx[i + 1].toInt() shl 8) or (rx[i].toInt() and 0xFF))
            val mixed = (s1 + s2).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = (mixed and 0xFF).toByte()
            out[i + 1] = ((mixed shr 8) and 0xFF).toByte()
            i += 2
        }
        val maxBytes = (maxOf(txLen, rxLen) / 2) * 2
        if (txLen > rxLen) {
            System.arraycopy(tx, commonBytes, out, commonBytes, maxBytes - commonBytes)
        } else if (rxLen > txLen) {
            System.arraycopy(rx, commonBytes, out, commonBytes, maxBytes - commonBytes)
        }
        return maxBytes
    }

    /** Linearly resamples mono PCM16LE from [fromRate] to [toRate] when asymmetric SIP codecs occur. */
    fun resamplePcm16(pcm: ByteArray, length: Int, fromRate: Int, toRate: Int): ByteArray {
        val inSamples = (length / 2).coerceAtLeast(0)
        if (inSamples == 0 || fromRate <= 0 || toRate <= 0 || fromRate == toRate) {
            return pcm.copyOf(inSamples * 2)
        }
        val outSamples = ((inSamples.toLong() * toRate) / fromRate).toInt().coerceAtLeast(1)
        val out = ByteArray(outSamples * 2)
        val ratio = fromRate.toDouble() / toRate.toDouble()
        for (o in 0 until outSamples) {
            val pos = o * ratio
            val i0 = pos.toInt().coerceIn(0, inSamples - 1)
            val i1 = (i0 + 1).coerceIn(0, inSamples - 1)
            val frac = pos - i0
            val s0 = ((pcm[i0 * 2 + 1].toInt() shl 8) or (pcm[i0 * 2].toInt() and 0xFF))
            val s1 = ((pcm[i1 * 2 + 1].toInt() shl 8) or (pcm[i1 * 2].toInt() and 0xFF))
            val interp = (s0 + (s1 - s0) * frac).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[o * 2] = (interp and 0xFF).toByte()
            out[o * 2 + 1] = ((interp shr 8) and 0xFF).toByte()
        }
        return out
    }
}

/**
 * Tracks consecutive low-energy audio samples at the start of a capture to quickly detect
 * muted/zeroed Android HAL streams (e.g. OEM-blocked `VOICE_CALL` returning all zeros)
 * without giving up on normal pauses later in a call.
 */
internal class InitialSilenceDetector(
    private val sampleRate: Int,
    private val probeWindowMs: Long = 2_400L,
    private val activePeakThreshold: Int = 8,
    private val activeRmsThreshold: Double = 6.0,
) {
    private var totalSamplesObserved: Long = 0L
    private var detectedRealAudio: Boolean = false

    val hasAudio: Boolean get() = detectedRealAudio

    /**
     * Feeds PCM16LE bytes and returns `true` when the probe window elapsed with only digital
     * silence (characteristic of Android's AudioFlinger zeroing a blocked audio source).
     */
    fun feed(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size - offset): Boolean {
        val samples = (length / 2).coerceAtLeast(0)
        if (samples == 0) return false
        totalSamplesObserved += samples
        if (!detectedRealAudio) {
            val peak = PcmAudioProcessing.computePeak(pcm, offset, length)
            if (peak >= activePeakThreshold || PcmAudioProcessing.computeRms(pcm, offset, length) >= activeRmsThreshold) {
                detectedRealAudio = true
            }
        }
        if (detectedRealAudio) return false
        val observedMs = (totalSamplesObserved * 1_000L) / sampleRate.coerceAtLeast(1)
        return observedMs >= probeWindowMs
    }
}

/**
 * Gentle soft-limiting Automatic Gain Control for unprivileged earpiece acoustic capture.
 * Boosts quiet speech (above [noiseFloorRms]) toward [targetRms] while avoiding boosting pure
 * background hiss or hard-clipping loud local voice.
 */
internal class GentleSpeechAgc(
    private val targetRms: Float = 4_200f,
    private val noiseFloorRms: Float = 85f,
    private val maxGain: Float = 4.5f,
    private val minGain: Float = 1.0f,
) {
    private var currentGain: Float = 1.0f

    fun processInPlace(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size - offset) {
        val sampleCount = (length / 2).coerceAtLeast(0)
        if (sampleCount == 0) return
        val rms = PcmAudioProcessing.computeRms(pcm, offset, length).toFloat()
        val desiredGain = if (rms < noiseFloorRms) {
            // Do not amplify quiet room noise / digital silence.
            1.0f
        } else {
            (targetRms / rms).coerceIn(minGain, maxGain)
        }
        // Fast attack (avoid clipping sudden loud voice), slow release (natural speech level).
        val alpha = if (desiredGain < currentGain) 0.45f else 0.08f
        currentGain += (desiredGain - currentGain) * alpha
        if (currentGain <= 1.01f) return

        var i = offset
        val end = offset + sampleCount * 2
        while (i < end) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val scaled = sample * currentGain
            val limited = softLimit(scaled)
            pcm[i] = (limited and 0xFF).toByte()
            pcm[i + 1] = ((limited shr 8) and 0xFF).toByte()
            i += 2
        }
    }

    private fun softLimit(value: Float): Int {
        val absVal = abs(value)
        val knee = 28_000f
        if (absVal <= knee) return value.toInt()
        val excess = absVal - knee
        val ceiling = 32_767f - knee
        val compressed = knee + ceiling * (excess / (excess + ceiling))
        val signed = if (value >= 0f) compressed else -compressed
        return signed.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
    }
}
