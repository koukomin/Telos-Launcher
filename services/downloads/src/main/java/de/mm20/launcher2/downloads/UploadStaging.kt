package de.mm20.launcher2.downloads

import java.io.File
import java.io.InputStream

/** Stage one upload with bounded memory and remove its private temporary copy on every exit. */
internal object UploadStaging {
    // INVARIANT: Each concurrent upload owns a distinct file and never removes another upload's data.
    fun <T> withFile(cacheDir: File, openInput: () -> InputStream?, upload: (File) -> T): T {
        val staged = File.createTempFile("telos-upload-", ".part", cacheDir)
        try {
            val input = openInput() ?: error("Could not read file data")
            input.use { source -> staged.outputStream().use { destination -> source.copyTo(destination, 64 * 1024) } }
            return upload(staged)
        } finally {
            staged.delete()
        }
    }
}
