package de.mm20.launcher2.ui.media.music

/** Walk the player's actual next-item order once, keeping the original indices for selection. */
internal object MusicQueueOrder {
    // INVARIANT: A cyclic repeat order must never repeat a row or loop forever.
    fun after(current: Int, count: Int, limit: Int = 100, next: (Int) -> Int): List<Int> {
        if (current !in 0 until count || limit <= 0) return emptyList()
        val visited = mutableSetOf(current)
        val result = mutableListOf<Int>()
        var index = current
        while (result.size < limit) {
            val candidate = next(index)
            if (candidate !in 0 until count || !visited.add(candidate)) break
            result.add(candidate)
            index = candidate
        }
        return result
    }
}
