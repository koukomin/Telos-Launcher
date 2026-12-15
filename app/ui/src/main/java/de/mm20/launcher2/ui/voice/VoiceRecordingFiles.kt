package de.mm20.launcher2.ui.voice

import java.io.File

/** Atomically reserves a fresh path, even if a recording already has the same timestamp. */
internal fun reserveVoiceRecording(directory: File, stamp: String, extension: String): File {
    var suffix = 1
    while (true) {
        val stem = if (suffix == 1) "Recording_$stamp" else "Recording_${stamp}_$suffix"
        val candidate = File(directory, "$stem.$extension")
        if (candidate.createNewFile()) return candidate
        suffix++
    }
}

/** A failed stop can leave a nonempty file with no playable container. */
internal fun finishVoiceRecording(file: File?, keep: Boolean, stopped: Boolean): File? {
    if (file == null) return null
    if (keep && stopped && file.length() > 128L) return file
    file.delete()
    return null
}
