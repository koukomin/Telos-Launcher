package de.mm20.launcher2.comms.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PcmAudioProcessingTest {

    private fun pcmOf(vararg samples: Short): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun decodeSamples(pcm: ByteArray, length: Int = pcm.size): ShortArray {
        val n = length / 2
        return ShortArray(n) { i ->
            (((pcm[i * 2 + 1].toInt()) shl 8) or (pcm[i * 2].toInt() and 0xFF)).toShort()
        }
    }

    @Test
    fun privilegedSourcesPrioritizeVoiceCallForBluetoothAndEarpiece() {
        val btSources = PcmAudioProcessing.candidateSources(privileged = true, bluetooth = true, sampleRate = 44_100)
        assertEquals(PcmAudioProcessing.SOURCE_VOICE_CALL to 44_100, btSources[0])
        assertEquals(PcmAudioProcessing.SOURCE_VOICE_CALL to 16_000, btSources[1])
        assertTrue(btSources.any { it.first == PcmAudioProcessing.SOURCE_VOICE_DOWNLINK })
    }

    @Test
    fun unprivilegedSourcesSkipVoiceCallAndUseVoiceRecognitionForEarpiece() {
        val earpiece = PcmAudioProcessing.candidateSources(
            privileged = false,
            bluetooth = false,
            sampleRate = 16_000,
            hasAccessibilityContext = true,
        )
        assertEquals(PcmAudioProcessing.SOURCE_VOICE_RECOGNITION, earpiece[0].first)
        assertFalse(earpiece.any { it.first == PcmAudioProcessing.SOURCE_VOICE_CALL })

        val bt = PcmAudioProcessing.candidateSources(
            privileged = false,
            bluetooth = true,
            sampleRate = 16_000,
            hasAccessibilityContext = false,
        )
        assertEquals(PcmAudioProcessing.SOURCE_VOICE_COMMUNICATION, bt[0].first)
        assertFalse(bt.any { it.first == PcmAudioProcessing.SOURCE_VOICE_CALL })
    }

    @Test
    fun initialSilenceDetectorTriggersOnDigitalZerosAndNeverOnQuietNoise() {
        val detector = InitialSilenceDetector(sampleRate = 16_000, probeWindowMs = 2_000L)
        val oneSecondZeros = ByteArray(16_000 * 2)
        assertFalse(detector.feed(oneSecondZeros))
        assertTrue(detector.feed(oneSecondZeros))
        assertFalse(detector.hasAudio)

        val liveDetector = InitialSilenceDetector(sampleRate = 16_000, probeWindowMs = 2_000L)
        val quietLineNoise = pcmOf(*ShortArray(16_000) { if (it % 2 == 0) 24 else -24 })
        assertFalse(liveDetector.feed(quietLineNoise))
        assertFalse(liveDetector.feed(oneSecondZeros))
        assertFalse(liveDetector.feed(oneSecondZeros))
        assertTrue(liveDetector.hasAudio)
    }

    @Test
    fun gentleSpeechAgcBoostsQuietSpeechWithoutBoostingNoiseFloorOrClipping() {
        val agc = GentleSpeechAgc()

        // Pure noise floor stays untouched.
        val noise = pcmOf(*ShortArray(1_000) { 20 })
        val noiseCopy = noise.copyOf()
        agc.processInPlace(noiseCopy)
        assertTrue(noiseCopy.contentEquals(noise))

        // Quiet speech is lifted smoothly over several frames.
        val quiet = pcmOf(*ShortArray(1_000) { if (it % 2 == 0) 600 else -600 })
        val originalRms = PcmAudioProcessing.computeRms(quiet)
        repeat(15) {
            val frame = quiet.copyOf()
            agc.processInPlace(frame)
            if (it == 14) {
                val boostedRms = PcmAudioProcessing.computeRms(frame)
                assertTrue("Expected boosted RMS ($boostedRms) > original ($originalRms)", boostedRms > originalRms * 1.8)
            }
        }

        // Loud sudden peak never wraps around 16-bit signed range.
        val loud = pcmOf(30_000, -30_000, 32_700, -32_700)
        agc.processInPlace(loud)
        val decoded = decodeSamples(loud)
        assertTrue(decoded[0] > 0)
        assertTrue(decoded[1] < 0)
        assertTrue(decoded[2] > 0)
        assertTrue(decoded[3] < 0)
    }

    @Test
    fun mixPcm16SumsAndSaturatesCleanlyWithUnevenLengths() {
        val tx = pcmOf(20_000, -25_000, 1_000)
        val rx = pcmOf(20_000, -25_000)
        val out = ByteArray(tx.size)
        val len = PcmAudioProcessing.mixPcm16(tx, tx.size, rx, rx.size, out)
        assertEquals(6, len)
        val mixed = decodeSamples(out, len)
        assertEquals(Short.MAX_VALUE, mixed[0])
        assertEquals(Short.MIN_VALUE, mixed[1])
        assertEquals(1_000.toShort(), mixed[2])
    }

    @Test
    fun resamplePcm16DoublesLengthFrom8kTo16k() {
        val input = pcmOf(0, 1000, 2000, 3000)
        val resampled = PcmAudioProcessing.resamplePcm16(input, input.size, 8_000, 16_000)
        assertEquals(input.size * 2, resampled.size)
        val samples = decodeSamples(resampled)
        assertEquals(0.toShort(), samples[0])
        assertTrue(abs(samples[1].toInt() - 500) <= 2)
    }
}
