package de.mm20.launcher2.ui.comms

internal fun historyPageLimit(pageSize: Int, pages: Int): Int =
    (pageSize.toLong() * pages.coerceAtLeast(1)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

internal fun hasOlderMessages(smsCount: Int, mmsCount: Int, completedPages: Int): Boolean =
    completedPages > 0 && (smsCount >= historyPageLimit(500, completedPages) ||
        mmsCount >= historyPageLimit(200, completedPages))

internal fun nextHistoryPage(pages: Int): Int = (pages.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
