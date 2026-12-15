package de.mm20.launcher2.comms.sms

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Reject an oversized part after reading at most one byte beyond the limit. */
internal fun readMmsAttachment(input: InputStream, limit: Int): ByteArray? {
    require(limit >= 0)
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val remaining = limit - output.size()
        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining.toLong() + 1).toInt())
        if (count < 0) return output.toByteArray()
        if (count == 0) {
            val byte = input.read()
            if (byte < 0) return output.toByteArray()
            if (remaining == 0) return null
            output.write(byte)
        } else {
            if (count > remaining) return null
            output.write(buffer, 0, count)
        }
    }
}
