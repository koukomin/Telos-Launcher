package de.mm20.launcher2.ui.media.photos

import java.util.concurrent.CancellationException

/** The caller owns a newly allocated destination and must discard it unless encoding and publishing succeed. */
internal inline fun completePhotoExport(
    writeJpeg: () -> Boolean,
    publish: () -> Boolean = { true },
    discard: () -> Unit,
): Boolean {
    var complete = false
    try {
        complete = writeJpeg() && publish()
        return complete
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return false
    } finally {
        if (!complete) runCatching(discard)
    }
}
