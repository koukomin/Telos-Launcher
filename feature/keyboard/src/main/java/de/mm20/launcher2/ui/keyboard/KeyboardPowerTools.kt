package de.mm20.launcher2.ui.keyboard

import java.util.Locale

data class SupportedKeyboardLocale(
    val code: String,
    val nativeName: String,
    val rtl: Boolean = false,
)

data class ClipboardSnippet(
    val id: String,
    val text: String,
    val pinned: Boolean = false,
    val sensitive: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/**
 * 2026 Power Tools for Telos Keyboard (Gboard-parity & beyond):
 * - All supported languages registry (22 locales including Greek, Latin, Cyrillic, Arabic, Hebrew)
 * - Long-press diacritic & accent popup trays for Greek and European languages
 * - Smart Greeklish-to-Greek converter
 * - Personal text shortcut expander
 * - Clipboard history with pinning and 15-minute auto-expiry for sensitive OTP/password items
 */
object KeyboardPowerTools {

    const val SENSITIVE_EXPIRY_MS = 15L * 60L * 1000L

    val ALL_SUPPORTED_LANGUAGES: List<SupportedKeyboardLocale> = listOf(
        SupportedKeyboardLocale("el", "Ελληνικά"),
        SupportedKeyboardLocale("en", "English"),
        SupportedKeyboardLocale("de", "Deutsch"),
        SupportedKeyboardLocale("fr", "Français"),
        SupportedKeyboardLocale("es", "Español"),
        SupportedKeyboardLocale("it", "Italiano"),
        SupportedKeyboardLocale("pt", "Português"),
        SupportedKeyboardLocale("nl", "Nederlands"),
        SupportedKeyboardLocale("pl", "Polski"),
        SupportedKeyboardLocale("cs", "Čeština"),
        SupportedKeyboardLocale("sk", "Slovenčina"),
        SupportedKeyboardLocale("ro", "Română"),
        SupportedKeyboardLocale("hu", "Magyar"),
        SupportedKeyboardLocale("sv", "Svenska"),
        SupportedKeyboardLocale("da", "Dansk"),
        SupportedKeyboardLocale("nb", "Norsk"),
        SupportedKeyboardLocale("fi", "Suomi"),
        SupportedKeyboardLocale("tr", "Türkçe"),
        SupportedKeyboardLocale("ru", "Русский"),
        SupportedKeyboardLocale("uk", "Українська"),
        SupportedKeyboardLocale("bg", "Български"),
        SupportedKeyboardLocale("ar", "العربية", rtl = true),
        SupportedKeyboardLocale("he", "עברית", rtl = true),
    )

    private val GREEK_ACCENTS = mapOf(
        'α' to listOf("ά"),
        'ε' to listOf("έ"),
        'η' to listOf("ή"),
        'ι' to listOf("ί", "ϊ", "ΐ"),
        'ο' to listOf("ό"),
        'υ' to listOf("ύ", "ϋ", "ΰ"),
        'ω' to listOf("ώ"),
        'σ' to listOf("ς"),
    )

    private val LATIN_ACCENTS = mapOf(
        'a' to listOf("á", "à", "â", "ä", "ã", "å", "ą"),
        'e' to listOf("é", "è", "ê", "ë", "ę", "ě"),
        'i' to listOf("í", "ì", "î", "ï", "ı"),
        'o' to listOf("ó", "ò", "ô", "ö", "õ", "ø"),
        'u' to listOf("ú", "ù", "û", "ü", "ů"),
        'c' to listOf("ç", "ć", "č"),
        'n' to listOf("ñ", "ń", "ň"),
        's' to listOf("ß", "ś", "š", "ş"),
        'z' to listOf("ź", "ż", "ž"),
        'g' to listOf("ğ"),
    )

    fun accentPopupsFor(ch: Char): List<String> {
        val lower = ch.lowercaseChar()
        val list = GREEK_ACCENTS[lower] ?: LATIN_ACCENTS[lower] ?: return emptyList()
        return if (ch.isUpperCase()) list.map { it.uppercase(Locale.ROOT) } else list
    }

    /** Converts a Greeklish token (e.g. "kalimera", "thessaloniki", "psari") to Greek script. */
    fun greeklishToGreek(token: String): String {
        val lower = token.lowercase(Locale.ROOT)
        if (lower.isBlank() || lower.any { it !in 'a'..'z' }) return token
        val out = StringBuilder(lower.length)
        var i = 0
        while (i < lower.length) {
            val next = if (i + 1 < lower.length) lower.substring(i, i + 2) else ""
            when (next) {
                "th" -> { out.append('θ'); i += 2; continue }
                "ch" -> { out.append('χ'); i += 2; continue }
                "ps" -> { out.append('ψ'); i += 2; continue }
                "ks" -> { out.append('ξ'); i += 2; continue }
                "ou" -> { out.append("ου"); i += 2; continue }
            }
            val c = lower[i]
            val isLast = i == lower.lastIndex
            out.append(
                when (c) {
                    'a' -> 'α'
                    'b' -> 'β'
                    'g' -> 'γ'
                    'd' -> 'δ'
                    'e' -> 'ε'
                    'z' -> 'ζ'
                    'h' -> 'η'
                    'i' -> 'ι'
                    'k' -> 'κ'
                    'l' -> 'λ'
                    'm' -> 'μ'
                    'n' -> 'ν'
                    'x' -> 'ξ'
                    'o' -> 'ο'
                    'p' -> 'π'
                    'r' -> 'ρ'
                    's' -> if (isLast) 'ς' else 'σ'
                    't' -> 'τ'
                    'y', 'u' -> 'υ'
                    'f' -> 'φ'
                    'v' -> 'β'
                    'w' -> 'ω'
                    else -> c
                },
            )
            i++
        }
        return out.toString()
    }

    fun expandShortcut(token: String, shortcuts: Map<String, String>): String? =
        shortcuts[token.trim()]

    fun pruneExpiredClipboard(items: List<ClipboardSnippet>, nowMs: Long = System.currentTimeMillis()): List<ClipboardSnippet> =
        items.filter { snippet ->
            snippet.pinned || !snippet.sensitive || (nowMs - snippet.createdAtMs) < SENSITIVE_EXPIRY_MS
        }
}
