package de.mm20.launcher2.services.files.pdf

import android.net.Uri
import java.io.File

/** A PDF that has been copied to the cache (and decrypted, if it was protected). */
data class PdfSource(
    val id: Long,
    val name: String,
    val file: File,
    val pageCount: Int,
    val sizeBytes: Long,
    /** The file was password protected when it was added. */
    val wasEncrypted: Boolean = false,
    /** The file could not be parsed. Only the repair tool accepts such files. */
    val broken: Boolean = false,
)

/** A result file living in the cache until the user saves it. */
data class ResultFile(val file: File, val name: String, val mime: String) {
    val size: Long get() = file.length()
}

class ImageItem(val id: Long, val uri: Uri, val name: String)
