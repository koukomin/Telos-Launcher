package de.mm20.launcher2.ui.media.photos

/** A shuffled pass visits every eligible page before starting another pass. */
internal class SlideshowOrder {
    private val remaining = ArrayDeque<Int>()

    fun next(pages: List<Int>, current: Int): Int {
        remaining.remove(current)
        if (remaining.isEmpty()) remaining.addAll(pages.filter { it != current }.shuffled())
        return remaining.removeFirstOrNull() ?: current
    }
}
