package de.mm20.launcher2.comms.media

// INVARIANT: the saved position belongs to the current track, even when earlier items lack URIs.
internal inline fun saveMusicWindow(count: Int, current: Int, append: (Int) -> Boolean): Int? {
    var saved = 0
    var currentIndex: Int? = null
    for (index in PlaylistWindow.around(count, current, max = 1000)) {
        if (!append(index)) continue
        if (index == current) currentIndex = saved
        saved++
    }
    return currentIndex
}
