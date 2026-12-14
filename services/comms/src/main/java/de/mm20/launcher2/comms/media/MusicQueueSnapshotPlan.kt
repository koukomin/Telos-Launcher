package de.mm20.launcher2.comms.media

/** Preserve the current item even when a bounded legacy snapshot cannot hold the full queue. */
internal object MusicQueueSnapshotPlan {
    data class Selection<T>(val items: List<T>, val currentIndex: Int)

    // INVARIANT: Never restore the position against a different track when entries are omitted.
    fun <T : Any> select(count: Int, current: Int, limit: Int, read: (Int) -> T?): Selection<T>? {
        if (count <= 0 || current !in 0 until count || limit <= 0) return null
        val selected = mutableListOf<T>()
        var savedCurrent = -1
        fun append(index: Int) {
            val item = read(index) ?: return
            if (index == current) savedCurrent = selected.size
            selected.add(item)
        }
        for (index in 0 until minOf(count, limit)) append(index)
        if (current >= limit) append(current)
        return if (savedCurrent >= 0) Selection(selected, savedCurrent) else null
    }
}
