package de.mm20.launcher2.ui.downloads

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Upper bound for an imported cookies.txt; anything beyond it is not even read. */
internal const val MAX_COOKIES_BYTES = 4 * 1024 * 1024

/**
 * Reads at most [maxBytes] from [input] and stops there, without consuming the rest of the
 * stream. The cap applies before anything is loaded into memory, so picking a huge file by
 * mistake cannot exhaust memory the way reading it whole and truncating afterwards would.
 */
internal fun readBoundedBytes(input: InputStream, maxBytes: Int = MAX_COOKIES_BYTES): ByteArray {
    require(maxBytes >= 0) { "maxBytes must not be negative" }
    val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(16 * 1024)
    var remaining = maxBytes
    while (remaining > 0) {
        val read = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (read < 0) break
        if (read == 0) {
            // A stream may legally return 0 only for a zero-length request; fall back to
            // single-byte reads so a misbehaving provider cannot spin this loop forever.
            val single = input.read()
            if (single < 0) break
            out.write(single)
            remaining--
            continue
        }
        out.write(buffer, 0, read)
        remaining -= read
    }
    return out.toByteArray()
}
