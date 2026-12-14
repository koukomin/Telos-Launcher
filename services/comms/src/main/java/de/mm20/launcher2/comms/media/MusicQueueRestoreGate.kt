package de.mm20.launcher2.comms.media

/** Prevent a delayed disk read from replacing a queue chosen during startup. */
internal class MusicQueueRestoreGate {
    private var waiting = true

    fun onTimeline(itemCount: Int) {
        if (itemCount > 0) waiting = false
    }

    fun maySave(itemCount: Int): Boolean {
        if (waiting && itemCount == 0) return false
        waiting = false
        return true
    }

    fun mayRestore(itemCount: Int): Boolean {
        if (!waiting) return false
        waiting = false
        return itemCount == 0
    }
}
