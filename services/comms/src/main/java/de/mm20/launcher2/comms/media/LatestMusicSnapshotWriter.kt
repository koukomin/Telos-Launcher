package de.mm20.launcher2.comms.media

import java.util.concurrent.Executor

/** Serializes writes and coalesces superseded snapshots before their expensive encoding. */
internal class LatestMusicSnapshotWriter<T : Any>(
    private val executor: Executor,
    private val write: (T) -> Unit,
    private val onError: (Exception) -> Unit,
) {
    private val lock = Any()
    private var scheduled = false
    private var pending: T? = null

    // INVARIANT: An older queued write cannot replace the latest snapshot.
    fun submit(snapshot: T) {
        synchronized(lock) {
            pending = snapshot
            if (!scheduled) {
                scheduled = true
                try {
                    executor.execute(::drain)
                } catch (e: RuntimeException) {
                    scheduled = false
                    pending = null
                    runCatching { onError(e) }
                }
            }
        }
    }

    private fun drain() {
        while (true) {
            val next = synchronized(lock) {
                val value = pending
                if (value == null) {
                    scheduled = false
                    return
                }
                pending = null
                value
            }
            try { write(next) } catch (e: Exception) { runCatching { onError(e) } }
        }
    }
}
