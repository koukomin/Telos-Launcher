package de.mm20.launcher2.keepasstl

import android.text.InputType
import java.net.URI

enum class CredentialField { Username, Password }

internal fun matchedAndroidPackage(explicitPackage: String?, url: String?, ownPackage: String): String? {
    val parsed = url?.let { runCatching { URI(it) }.getOrNull() }
    val packageName = explicitPackage?.trim()?.takeIf { it.isNotEmpty() } ?:
        parsed?.takeIf { it.scheme == "androidapp" && it.rawUserInfo == null && it.port == -1 }?.host
    return packageName?.takeIf { it != ownPackage && it.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")) }
}

fun credentialField(inputType: Int, usernameHint: CharSequence? = null): CredentialField? {
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_NUMBER -> if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) CredentialField.Password else null
        InputType.TYPE_CLASS_TEXT -> when (variation) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> CredentialField.Password
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT -> CredentialField.Username
            InputType.TYPE_TEXT_VARIATION_NORMAL -> usernameHint?.let {
                if (it.contains("username", ignoreCase = true) || it.contains("user name", ignoreCase = true))
                    CredentialField.Username else null
            }
            else -> null
        }
        else -> null
    }
}

internal data class KeyboardVaultSession(private val expiry: Long = 0L) {
    fun isUnlocked(now: Long): Boolean = now < expiry

    companion object {
        const val TTL_MS = 120_000L
        fun open(now: Long) = KeyboardVaultSession(now + TTL_MS)
    }
}
