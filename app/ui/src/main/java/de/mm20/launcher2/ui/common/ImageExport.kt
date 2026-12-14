package de.mm20.launcher2.ui.common

import java.util.concurrent.CancellationException

/** The caller owns a newly allocated destination and must discard it unless encoding and publishing succeed. */
internal inline fun completeImageExport(
    encode: () -> Boolean,
    publish: () -> Boolean = { true },
    discard: () -> Unit,
): Boolean {
    var complete = false
    try {
        complete = encode() && publish()
        return complete
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return false
    } finally {
        if (!complete) runCatching(discard)
    }
}
