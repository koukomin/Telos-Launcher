package de.mm20.launcher2.comms.media

import java.security.MessageDigest

/** Retain old cache entries only when the legacy separator could not be ambiguous. */
internal object LyricsCacheKey {
    fun forRecording(artist: String, title: String, album: String, durationMs: Long): String {
        val fields = listOf(artist, title, album)
        val ambiguous = fields.any { '|' in it }
        val input = if (ambiguous) fields.joinToString("") { "${it.length}:$it" } + ":${durationMs / 1000}"
            else fields.joinToString("|") + "|${durationMs / 1000}"
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return if (ambiguous) "v2-$digest" else digest
    }
}
