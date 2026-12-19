package de.mm20.launcher2.ui.media.photos

internal data class PhotoHistoryMove(val snapshot: String, val remaining: ArrayList<String>, val opposite: ArrayList<String>)

/** The most recent snapshot is last; retain at most 30 entries in either direction. */
internal fun photoHistoryMove(from: List<String>, to: List<String>, current: String): PhotoHistoryMove? {
    if (from.isEmpty()) return null
    return PhotoHistoryMove(from.last(), ArrayList(from.dropLast(1)), ArrayList((to + current).takeLast(30)))
}
