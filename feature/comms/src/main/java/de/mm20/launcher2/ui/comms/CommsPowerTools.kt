package de.mm20.launcher2.ui.comms

import java.util.Locale

enum class SmsCategory {
    Personal,
    Otp,
    Promotion,
}

/**
 * 2026 Power Tools for Telos Dialer, Contacts, and Messages:
 * - Bilingual (Greek + Latin) T9 keypad matching
 * - Private/hidden caller detection
 * - Smart OTP verification code extraction (EN + EL)
 * - SMS category classification (Personal / OTP / Promotion) & spam keyword filter
 * - Standards-compliant vCard 3.0 payload builder for QR Contact Cards
 */
object CommsPowerTools {

    private val OTP_KEYWORD_REGEX = Regex(
        """(?iu)(?<!\p{L})(otp|code|verification|verify|passcode|pin|2fa|security|login|κωδικός|κωδικοσ|κωδικό|επιβεβαίωσης|ασφαλείας)(?!\p{L})""",
    )
    private val OTP_DIGIT_REGEX = Regex("""(?<!\d)(?:G-)?(\d{4,8})(?!\d)""")
    private val PROMO_REGEX = Regex(
        """(?iu)(?<!\p{L})(unsubscribe|offer|discount|sale|promo|voucher|coupon|win|bonus|casino|έκπτωση|προσφορά|δώρο|κέρδισε)(?!\p{L})""",
    )

    fun extractOtpCode(body: String): String? {
        if (body.isBlank()) return null
        if (!OTP_KEYWORD_REGEX.containsMatchIn(body) && !body.contains("G-")) return null
        return OTP_DIGIT_REGEX.find(body)?.groupValues?.getOrNull(1)
    }

    fun classifySms(sender: String, body: String): SmsCategory {
        if (extractOtpCode(body) != null) return SmsCategory.Otp
        if (PROMO_REGEX.containsMatchIn(body)) return SmsCategory.Promotion
        val isAlphanumericSender = sender.any { it.isLetter() }
        if (isAlphanumericSender && body.contains("http", ignoreCase = true)) return SmsCategory.Promotion
        return SmsCategory.Personal
    }

    fun matchesSpamKeyword(body: String, blockedKeywords: Set<String>): Boolean {
        if (body.isBlank() || blockedKeywords.isEmpty()) return false
        val lower = body.lowercase(Locale.getDefault())
        return blockedKeywords.any { kw -> kw.isNotBlank() && lower.contains(kw.trim().lowercase(Locale.getDefault())) }
    }

    /** Maps both Latin (A-Z) and Greek (Α-Ω, accented or not) characters to T9 keypad digits (2-9). */
    fun toT9Digits(text: String): String = buildString(text.length) {
        for (raw in text.uppercase(Locale.ROOT)) {
            when (raw) {
                in '0'..'9' -> append(raw)
                'A', 'B', 'C', 'Α', 'Ά', 'Β', 'Γ' -> append('2')
                'D', 'E', 'F', 'Δ', 'Ε', 'Έ', 'Ζ' -> append('3')
                'G', 'H', 'I', 'Η', 'Ή', 'Θ', 'Ι', 'Ί', 'Ϊ' -> append('4')
                'J', 'K', 'L', 'Κ', 'Λ', 'Μ' -> append('5')
                'M', 'N', 'O', 'Ν', 'Ξ', 'Ο', 'Ό' -> append('6')
                'P', 'Q', 'R', 'S', 'Π', 'Ρ', 'Σ', 'ς' -> append('7')
                'T', 'U', 'V', 'Τ', 'Υ', 'Ύ', 'Ϋ', 'Φ' -> append('8')
                'W', 'X', 'Y', 'Z', 'Χ', 'Ψ', 'Ω', 'Ώ' -> append('9')
            }
        }
    }

    fun isPrivateOrHiddenNumber(number: String?): Boolean {
        val clean = number?.trim().orEmpty()
        if (clean.isEmpty()) return true
        return clean.equals("private", ignoreCase = true) ||
            clean.equals("unknown", ignoreCase = true) ||
            clean.equals("anonymous", ignoreCase = true) ||
            clean == "-1" || clean == "-2"
    }

    fun buildVCard(
        name: String,
        phone: String? = null,
        email: String? = null,
        org: String? = null,
    ): String = buildString {
        appendLine("BEGIN:VCARD")
        appendLine("VERSION:3.0")
        appendLine("FN:${name.trim()}")
        phone?.trim()?.takeIf { it.isNotEmpty() }?.let { appendLine("TEL;TYPE=CELL:$it") }
        email?.trim()?.takeIf { it.isNotEmpty() }?.let { appendLine("EMAIL:$it") }
        org?.trim()?.takeIf { it.isNotEmpty() }?.let { appendLine("ORG:$it") }
        append("END:VCARD")
    }
}
