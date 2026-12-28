package de.mm20.launcher2.ui.camera

import kotlin.math.abs

internal fun hdrLuminance(c: Int) = ((c ushr 16 and 255) * 54 + (c ushr 8 and 255) * 183 + (c and 255) * 19) ushr 8
// INVARIANT: a strong reversal along either axis keeps the original shutter frame.
internal fun hdrEdgeMoved(base: IntArray, frame: IntArray, a: Int, b: Int, width: Int): Boolean {
    fun reversed(step: Int): Boolean {
        val delta = hdrLuminance(base[a + step]) - hdrLuminance(base[a - step])
        if (abs(delta) <= 12) return false
        val other = hdrLuminance(frame[b + step]) - hdrLuminance(frame[b - step])
        return abs(other) > 12 && delta * other < 0
    }
    return reversed(1) || reversed(width)
}
