package de.mm20.launcher2.applock

import java.io.IOException
import java.io.OutputStream

/** A failed or incomplete capture is never reported as saved. */
internal fun <T> writeIntruderPhoto(
    create: () -> T?,
    open: (T) -> OutputStream?,
    discard: (T) -> Unit,
    bytes: ByteArray,
    onFailure: (Exception) -> Unit,
): T? {
    val target = try { create() } catch (error: Exception) {
        onFailure(error)
        return null
    } ?: return null
    return try {
        (open(target) ?: throw IOException("Unable to open intruder photo output")).use { it.write(bytes) }
        target
    } catch (error: Exception) {
        onFailure(error)
        try { discard(target) } catch (cleanupError: Exception) { onFailure(cleanupError) }
        null
    }
}
