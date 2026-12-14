package de.mm20.launcher2.applock

/** Closes late camera callbacks after completion or cancellation. */
internal class CaptureResources<D : Any, S : Any>(
    private val closeDevice: (D) -> Unit,
    private val closeSession: (S) -> Unit,
) {
    private val lock = Any()
    private var finished = false
    private var device: D? = null
    private var session: S? = null

    fun attachDevice(value: D): Boolean {
        val accepted = synchronized(lock) {
            if (finished || (device != null && device !== value)) false else { device = value; true }
        }
        if (!accepted) closeSafely { closeDevice(value) }
        return accepted
    }

    fun attachSession(value: S): Boolean {
        val accepted = synchronized(lock) {
            if (finished || (session != null && session !== value)) false else { session = value; true }
        }
        if (!accepted) closeSafely { closeSession(value) }
        return accepted
    }

    fun finish(): Boolean {
        val resources = synchronized(lock) {
            if (finished) null else {
                finished = true
                Pair(device, session).also { device = null; session = null }
            }
        } ?: return false
        resources.second?.let { closeSafely { closeSession(it) } }
        resources.first?.let { closeSafely { closeDevice(it) } }
        return true
    }

    private inline fun closeSafely(close: () -> Unit) {
        try { close() } catch (_: Exception) { }
    }
}
