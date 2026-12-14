package de.mm20.launcher2.applock

/** Preserve the previous folder grant if persisting the new selection fails. */
internal suspend fun <T> commitIntruderPhotoFolder(
    previous: T?,
    selected: T?,
    persist: suspend (T?) -> Unit,
    release: (T) -> Unit,
) {
    persist(selected)
    if (previous != null && previous != selected) release(previous)
}
