package de.mm20.launcher2.comms.sms

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicReference

/**
 * Ephemeral OTP (One-Time Password) Detector for SMS and IMAP events.
 * Extracts 4-8 digit verification codes and holds them in memory for a maximum of 60 seconds.
 *
 * INVARIANT: Never write OTP codes to disk, logs, user dictionary, or persistent state.
 * Codes must auto-expire and be cleared immediately upon consumption.
 */
class OtpDetector {

    data class ActiveOtp(
        val code: String,
        val timestampMs: Long
    ) {
        val isExpired: Boolean
            get() = System.currentTimeMillis() - timestampMs > 60_000L
    }

    private val currentOtp = AtomicReference<ActiveOtp?>(null)
    private val updates = MutableStateFlow(0)
    val revision = updates.asStateFlow()

    fun remainingMillis(): Long =
        currentOtp.get()?.let { (60_000L - (System.currentTimeMillis() - it.timestampMs)).coerceIn(0L, 60_000L) } ?: 0L

    private fun hold(code: String) {
        currentOtp.set(ActiveOtp(code, System.currentTimeMillis()))
        updates.update { it + 1 }
    }

    companion object {
        // Matches: code, pin, otp, κωδικός, επιβεβαίωσης followed by 4-8 digits
        // Ignores phone numbers, years, amounts using negative lookarounds where possible.
        private val OTP_REGEX = java.util.regex.Pattern.compile(
            "(?i)(?:code|pin|otp|κωδικ[οό]ς|επιβεβα[ιί]ωσης|passcode|verification)[\\s\\-:#]*([0-9]{4,8})\\b"
        )
        // Fallback generic regex if strong keywords are missing, but code stands alone
        private val FALLBACK_OTP_REGEX = java.util.regex.Pattern.compile("(?<!\\d)\\b([0-9]{4,8})\\b(?!\\d)")
    }

    fun extractAndHold(messageBody: String) {
        val match = OTP_REGEX.matcher(messageBody)
        if (match.find() && match.groupCount() >= 1) {
            val code = match.group(1)
            if (code != null) {
                hold(code)
                return
            }
        }

        // If message contains common verification keywords but didn't match the strict regex
        if (java.util.regex.Pattern.compile("(?i)verification|κωδικ|επιβεβ|otp|code").matcher(messageBody).find()) {
            val fallbackMatch = FALLBACK_OTP_REGEX.matcher(messageBody)
            if (fallbackMatch.find() && fallbackMatch.groupCount() >= 1) {
                val code = fallbackMatch.group(1)
                if (code != null) hold(code)
            }
        }
    }

    fun consume(): String? {
        val otp = currentOtp.getAndSet(null)
        if (otp != null) updates.update { it + 1 }
        if (otp != null && !otp.isExpired) {
            return otp.code
        }
        return null
    }

    fun peek(): String? {
        val otp = currentOtp.get()
        if (otp != null && !otp.isExpired) {
            return otp.code
        }
        if (otp?.isExpired == true) {
            currentOtp.compareAndSet(otp, null)
        }
        return null
    }
}
