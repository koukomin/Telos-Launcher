package de.mm20.launcher2.ui.screenrec

/** Keep a video only after the recorder has finalized it and the destination has made it available. */
internal inline fun finalizeScreenRecordingOutput(
    finalized: Boolean,
    publish: () -> Boolean,
    discard: () -> Unit,
): Boolean {
    val published = finalized && runCatching(publish).getOrDefault(false)
    if (!published) runCatching(discard)
    return published
}
