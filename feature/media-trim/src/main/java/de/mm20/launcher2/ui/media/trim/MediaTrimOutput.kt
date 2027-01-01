package de.mm20.launcher2.ui.media.trim

import java.io.File

/**
 * Owns one muxer output until it has successfully finalized. Keep this policy
 * Android-free so failure, cancellation and cleanup ordering are testable.
 */
internal class MediaTrimOutput(private val file: File) {
    private var claimed = false
    private var started = false
    private var completed = false

    /** Call just before opening the muxer, which can create a partial file even if it throws. */
    fun claim() {
        check(!claimed)
        claimed = true
    }

    fun markStarted() {
        check(claimed && !started && !completed)
        started = true
    }

    /**
     * A nonempty clip is successful only after stop returns normally. In
     * particular, a stop failure must escape to the caller's error handling.
     */
    fun finish(writtenSamples: Int, stop: () -> Unit): File? {
        if (writtenSamples <= 0) return null
        check(started && !completed)
        // Do not attempt stop a second time if it failed; cleanup still releases.
        started = false
        stop()
        completed = true
        return file
    }

    /** Best-effort cleanup, with incomplete output removed after muxer release. */
    fun cleanup(stop: () -> Unit, release: () -> Unit) {
        if (started) {
            started = false
            runCatching { stop() }
        }
        runCatching { release() }
        if (claimed && !completed) runCatching { file.delete() }
    }
}
