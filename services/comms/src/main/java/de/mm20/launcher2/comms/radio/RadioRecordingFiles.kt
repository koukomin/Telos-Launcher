package de.mm20.launcher2.comms.radio

import java.io.File
import java.io.IOException

/** Keep the capture source until the destination has been copied and published successfully. */
internal inline fun writeRadioRecording(
    copy: () -> Unit,
    publish: () -> Boolean = { true },
    discard: () -> Unit,
) {
    var saved = false
    try {
        copy()
        if (!publish()) throw IOException("Could not publish the radio recording")
        saved = true
    } finally {
        if (!saved) runCatching(discard)
    }
}

internal fun saveLegacyRadioRecording(source: File, directory: File, displayName: String): String {
    val stem = displayName.substringBeforeLast('.')
    val ext = displayName.substringAfterLast('.', "")
    var index = 0
    while (true) {
        val name = if (index == 0) displayName else "$stem ($index).$ext"
        val target = File(directory, name)
        if (target.createNewFile()) {
            writeRadioRecording(
                copy = {
                    source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
                },
                discard = { target.delete() },
            )
            return name
        }
        index++
    }
}
