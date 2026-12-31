package de.mm20.launcher2.ui.media.docs

/** Decodes a text file: UTF-8 or UTF-16 with byte order mark, UTF-8 without one, otherwise Windows-1253 (Greek) as the common legacy encoding. */
fun decodeDocumentText(bytes: ByteArray): String {
    fun has(vararg b: Int) = bytes.size >= b.size && b.indices.all { (bytes[it].toInt() and 0xFF) == b[it] }
    return when {
        has(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        has(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        has(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            runCatching { decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
                .getOrElse { String(bytes, runCatching { charset("windows-1253") }.getOrDefault(Charsets.ISO_8859_1)) }
        }
    }
}
