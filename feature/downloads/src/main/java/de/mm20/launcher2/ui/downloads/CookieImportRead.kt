package de.mm20.launcher2.ui.downloads

import de.mm20.launcher2.downloads.logic.CookieFiles
import java.io.InputStream

internal const val MAX_COOKIES_BYTES = CookieFiles.MAX_BYTES

/** Keep the document-picker read bounded before decoding; shared with saved-cookie reads. */
internal fun readBoundedBytes(input: InputStream, maxBytes: Int = MAX_COOKIES_BYTES): ByteArray =
    CookieFiles.readBoundedBytes(input, maxBytes)
