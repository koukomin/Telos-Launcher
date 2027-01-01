package de.mm20.launcher2.ktx

import java.net.URLDecoder

fun String.decodeUrl(charset: String): String? {
    // URLDecoder throws on malformed %-escapes / unknown charsets; the
    // nullable return type already promises null for undecodable input.
    return try {
        URLDecoder.decode(this, charset)
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.io.UnsupportedEncodingException) {
        null
    }
}

fun String.stripStartOrNull(s: String): String?
    = if (startsWith(s)) removePrefix(s) else null

fun String.stripEndOrNull(s: String): String?
    = if (endsWith(s)) removeSuffix(s) else null