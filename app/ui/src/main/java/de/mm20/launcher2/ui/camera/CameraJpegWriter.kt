package de.mm20.launcher2.ui.camera

import java.io.OutputStream
import java.nio.ByteBuffer

// INVARIANT: never allocate a second full JPEG while the sensor buffer is held.
internal fun writeCameraJpeg(buffer: ByteBuffer, output: OutputStream) {
    require(buffer.hasRemaining()) { "Empty JPEG" }
    val chunk = ByteArray(minOf(buffer.remaining(), 64 * 1024))
    while (buffer.hasRemaining()) {
        val count = minOf(chunk.size, buffer.remaining())
        buffer.get(chunk, 0, count)
        output.write(chunk, 0, count)
    }
}
