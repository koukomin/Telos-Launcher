package de.mm20.launcher2.comms.media

private const val MAX_SAVED_ITEMS = 1000

/** Append a bounded window in playback order. Return the saved index or -1 if the song was skipped. */
internal fun saveMusicQueue(count: Int, current: Int, append: (Int) -> Boolean): Int {
    // INVARIANT: the saved position belongs to the active song, even after skipping invalid URIs.
    val size = minOf(count, MAX_SAVED_ITEMS)
    val start = if (current in size until count) minOf(current, count - size) else 0
    var written = 0
    var savedIndex = -1
    for (index in start until start + size) {
        if (!append(index)) continue
        if (index == current) savedIndex = written
        written++
    }
    return savedIndex
}
