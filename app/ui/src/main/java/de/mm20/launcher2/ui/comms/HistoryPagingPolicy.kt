package de.mm20.launcher2.ui.comms

internal fun historyPageLimit(pageSize: Int, pages: Int): Int =
    (pageSize.toLong() * pages.coerceAtLeast(1)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

internal fun hasOlderMessages(smsCount: Int, mmsCount: Int, completedPages: Int): Boolean =
    completedPages > 0 && (smsCount >= historyPageLimit(500, completedPages) ||
        mmsCount >= historyPageLimit(200, completedPages))

internal fun nextHistoryPage(pages: Int): Int = (pages.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

/** Move through matches with wraparound; callers only navigate a nonempty list. */
internal fun nextMatchIndex(current: Int, count: Int, direction: Int): Int {
    require(count > 0)
    if (current !in 0 until count) return if (direction < 0) count - 1 else 0
    return Math.floorMod(current + if (direction < 0) -1 else 1, count)
}
