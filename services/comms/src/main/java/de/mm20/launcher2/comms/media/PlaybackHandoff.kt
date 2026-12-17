package de.mm20.launcher2.comms.media

/** Resume eligibility belongs to one video and to audio it actually interrupted. Main thread only. */
internal class PlaybackHandoff {
    private var newestOwner = 0L
    private var owner: Long? = null
    private var candidates = emptySet<String>()
    private var focusLost = emptySet<String>()
    private var started = false
    private var pausedKind: String? = null
    private var pausedAt = 0L

    fun request(id: Long, activeAudio: Set<String>) {
        if (id <= newestOwner) return
        newestOwner = id
        clear()
        owner = id
        candidates = activeAudio
    }

    fun focusLost(kind: String) {
        if (!started && kind in candidates) focusLost = focusLost + kind
    }

    fun cancelAudio(kind: String) {
        candidates = candidates - kind
        focusLost = focusLost - kind
        if (pausedKind == kind) pausedKind = null
    }

    fun audioTookOver() = clear()

    /** Returns the candidates still playing so the caller can pause them after actual video startup. */
    fun confirm(id: Long, activeAudio: Set<String>, now: Long): Set<String> {
        if (id != owner || started) return emptySet()
        started = true
        val pause = candidates.intersect(activeAudio)
        pausedKind = (pause + focusLost).singleOrNull()
        pausedAt = now
        candidates = emptySet()
        focusLost = emptySet()
        return pause
    }

    fun waiting(now: Long): String? = pausedKind?.takeIf { now - pausedAt < RESUME_WINDOW_MS }

    fun finish(id: Long, now: Long): String? {
        if (id > newestOwner) newestOwner = id
        if (id != owner) return null
        return waiting(now).also { clear() }
    }

    fun abandon(id: Long) {
        if (id > newestOwner) newestOwner = id
        if (id == owner) clear()
    }

    private fun clear() {
        owner = null
        candidates = emptySet()
        focusLost = emptySet()
        pausedKind = null
        started = false
    }

    private companion object {
        const val RESUME_WINDOW_MS = 30 * 60 * 1000L
    }
}
