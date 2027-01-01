package de.mm20.launcher2.comms.akou

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Reads only the prepared buffer, allowing cancellation and shutdown even if the source is silent. */
internal suspend fun fillAkouSample(
    samples: ShortArray,
    deadlineMs: Long,
    elapsedMs: () -> Long,
    onProgress: (Int) -> Unit = {},
    read: (offset: Int, count: Int) -> Int,
) {
    var offset = 0
    while (offset < samples.size) {
        currentCoroutineContext().ensureActive()
        check(elapsedMs() < deadlineMs) { "Microphone recording timed out" }
        val capacity = minOf(2048, samples.size - offset)
        val count = read(offset, capacity)
        check(count in 0..capacity) { "Microphone read failed: $count" }
        if (count == 0) delay(10)
        else {
            offset += count
            onProgress(offset)
        }
    }
}
