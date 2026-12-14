package de.mm20.launcher2.comms.media

import java.io.File

/** Concurrent lookups never write to the same temporary inode. */
internal object LyricsCacheWriter {
    fun writeAtomically(destination: File, write: (File) -> Unit): Boolean {
        val temporary = File.createTempFile("lyrics-", ".tmp", destination.parentFile)
        try {
            write(temporary)
            return temporary.renameTo(destination)
        } finally {
            temporary.delete()
        }
    }
}
