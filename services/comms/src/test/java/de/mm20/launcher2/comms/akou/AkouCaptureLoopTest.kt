package de.mm20.launcher2.comms.akou

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AkouCaptureLoopTest {
    @Test fun anEmptyReadDoesNotDiscardPreviousSamples() = runBlocking {
        val samples = ShortArray(3)
        var reads = 0
        fillAkouSample(samples, 100L, { 0L }) { offset, _ ->
            if (reads++ == 1) 0 else {
                samples[offset] = (offset + 1).toShort()
                1
            }
        }
        assertArrayEquals(shortArrayOf(1, 2, 3), samples)
    }

    @Test fun progressReportsActualFilledSamplesOnly() = runBlocking {
        var reads = 0
        val progress = mutableListOf<Int>()
        fillAkouSample(ShortArray(4), 100L, { 0L }, onProgress = { progress += it }) { _, count ->
            if (reads++ == 1) 0 else minOf(2, count)
        }
        assertEquals(listOf(2, 4), progress)
    }

    @Test fun silentSourceStillTimesOut() {
        var time = 0L
        assertThrows(IllegalStateException::class.java) {
            runBlocking { fillAkouSample(ShortArray(1), 30, { time }) { _, _ -> time += 10; 0 } }
        }
        assertEquals(30L, time)
    }

    @Test fun cancellationStopsWaitingForAudio() = runBlocking {
        var reads = 0
        val job = launch {
            fillAkouSample(ShortArray(1), 100, { 0L }) { _, _ ->
                reads++
                0
            }
        }
        kotlinx.coroutines.yield()
        job.cancel()
        job.join()
        assertEquals(1, reads)
    }
}
