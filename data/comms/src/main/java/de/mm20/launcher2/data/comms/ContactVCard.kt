package de.mm20.launcher2.data.comms

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Locale

/** A bounded subset of vCard 2.1/3.0/4.0 shared by Phone and Contacts imports. */
internal object ContactVCard {
    const val MAX_INPUT = 16 * 1024 * 1024
    private const val MAX_CARDS = 10_000
    private const val MAX_PROPERTIES = 128
    private const val MAX_LOGICAL_LINE = 360_000
    private const val MAX_NOTE = 8_192
    private val supported = setOf(
        "FN", "N", "TEL", "EMAIL", "ADR", "ORG", "TITLE", "NOTE",
        "URL", "BDAY", "ANNIVERSARY", "NICKNAME", "PHOTO",
    )

    data class Field(
        val kind: String,
        val value: String,
        val types: Set<String>,
        val inlinePhoto: Boolean = false,
    ) {
        fun text(): String = splitEscaped(value, null).single()
        fun parts(): List<String> = splitEscaped(value, ';')
    }

    fun parse(input: String): List<List<Field>> {
        require(input.length <= MAX_INPUT)
        val records = mutableListOf<List<Field>>()
        var card: MutableList<Field>? = null
        var pending: StringBuilder? = null

        fun property(line: String) {
            val value = line.removePrefix("\uFEFF").trimEnd('\r')
            when {
                value.equals("BEGIN:VCARD", true) -> card = mutableListOf()
                value.equals("END:VCARD", true) -> {
                    card?.takeIf { it.isNotEmpty() }?.let {
                        require(records.size < MAX_CARDS)
                        records += it
                    }
                    card = null
                }
                else -> {
                    val active = card ?: return
                    val separator = delimiter(value)
                    if (separator < 1) return
                    val header = value.substring(0, separator).split(';')
                    val kind = header.first().substringAfterLast('.').uppercase(Locale.ROOT)
                    if (kind !in supported) return
                    require(active.size < MAX_PROPERTIES)
                    val params = header.drop(1)
                    val types = params.flatMap {
                        when {
                            it.startsWith("TYPE=", true) -> it.substringAfter('=').trim('"').split(',')
                            '=' !in it -> listOf(it)
                            else -> emptyList()
                        }
                    }.map { it.uppercase(Locale.ROOT) }.toSet()
                    val raw = value.substring(separator + 1)
                    if (raw.isBlank()) return
                    val quoted = params.any { it.equals("ENCODING=QUOTED-PRINTABLE", true) }
                    val decoded = if (quoted) {
                        val charset = params.firstOrNull { it.startsWith("CHARSET=", true) }
                            ?.substringAfter('=')?.trim('"')?.let { runCatching { Charset.forName(it) }.getOrNull() }
                        decodeQuotedPrintable(raw, charset ?: Charsets.UTF_8)
                    } else raw
                    if (kind != "PHOTO" && decoded.length > if (kind == "NOTE") MAX_NOTE else 4_096) return
                    val inlinePhoto = kind == "PHOTO" &&
                        (params.any { it.equals("ENCODING=BASE64", true) || it.equals("ENCODING=B", true) } ||
                            decoded.startsWith("data:image/", true))
                    active += Field(kind, decoded, types, inlinePhoto)
                }
            }
        }

        for (line in input.lineSequence()) {
            require(line.length <= MAX_LOGICAL_LINE)
            val previous = pending
            if (previous != null) {
                val header = previous.takeWhile { it != ':' }
                val quotedContinuation = previous.endsWith('=') &&
                    header.contains("ENCODING=QUOTED-PRINTABLE", ignoreCase = true)
                val folded = line.startsWith(' ') || line.startsWith('\t')
                val photoContinuation = header.contains("PHOTO", ignoreCase = true) &&
                    (header.contains("ENCODING=BASE64", ignoreCase = true) || header.contains("ENCODING=B", ignoreCase = true)) &&
                    line.isNotBlank() && line.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "+/=" }
                if (quotedContinuation || folded || photoContinuation) {
                    if (quotedContinuation) previous.setLength(previous.length - 1)
                    require(previous.length + line.length <= MAX_LOGICAL_LINE)
                    previous.append(if (folded) line.drop(1) else line)
                    continue
                }
                property(previous.toString())
            }
            pending = StringBuilder(line)
        }
        pending?.let { property(it.toString()) }
        return records
    }

    private fun delimiter(line: String): Int {
        var quoted = false
        for ((index, char) in line.withIndex()) {
            if (char == '"') quoted = !quoted
            if (char == ':' && !quoted) return index
        }
        return -1
    }

    private fun splitEscaped(value: String, separator: Char?): List<String> {
        val out = mutableListOf<String>()
        val part = StringBuilder()
        var escaped = false
        for (char in value) {
            if (escaped) {
                part.append(if (char in "nN") '\n' else char)
                escaped = false
            } else when (char) {
                '\\' -> escaped = true
                separator -> { out += part.toString(); part.clear() }
                else -> part.append(char)
            }
        }
        if (escaped) part.append('\\')
        out += part.toString()
        return out
    }

    private fun decodeQuotedPrintable(value: String, charset: Charset): String {
        val out = ByteArrayOutputStream()
        val bytes = value.toByteArray(Charsets.UTF_8)
        var index = 0
        while (index < bytes.size) {
            if (bytes[index] == '='.code.toByte() && index + 2 < bytes.size) {
                val a = bytes[index + 1].toInt().toChar().digitToIntOrNull(16)
                val b = bytes[index + 2].toInt().toChar().digitToIntOrNull(16)
                if (a != null && b != null) {
                    out.write(a * 16 + b)
                    index += 3
                    continue
                }
            }
            out.write(bytes[index++].toInt())
        }
        return String(out.toByteArray(), charset)
    }
}
