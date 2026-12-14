package de.mm20.launcher2.preferences.protection

import de.mm20.launcher2.preferences.ProtectionGroup
import de.mm20.launcher2.preferences.SettingsLockMethod

/** Snapshot used to reject a PIN change after its authentication settings change. */
data class CustomPinState(
    val settingsLocked: Boolean,
    val method: SettingsLockMethod,
    val usesCustomPin: Boolean,
    val pinHash: String?,
) {
    override fun toString(): String = "CustomPinState(settingsLocked=$settingsLocked, method=$method, usesCustomPin=$usesCustomPin, pinHash=<redacted>)"
}

enum class CustomPinChangeAuth { System, ExistingPin, Unavailable }

fun CustomPinState.changeAuthentication(): CustomPinChangeAuth = when {
    !settingsLocked -> CustomPinChangeAuth.Unavailable
    usesCustomPin && !pinHash.isNullOrBlank() -> CustomPinChangeAuth.ExistingPin
    else -> CustomPinChangeAuth.System
}

internal fun ProtectionGroup.customPinState() = CustomPinState(
    settingsLocked = protectionLockSensitiveSettings,
    method = protectionLockMethod,
    usesCustomPin = protectionUseCustomLock,
    pinHash = protectionCustomLockHashed,
)

internal fun replaceCustomPin(
    current: ProtectionGroup,
    expected: CustomPinState,
    newHash: String,
): ProtectionGroup? {
    if (!expected.settingsLocked || current.customPinState() != expected || newHash.isBlank()) return null
    return current.copy(protectionCustomLockHashed = newHash, protectionUseCustomLock = true)
}

internal fun changeAuthenticatedProtection(
    current: ProtectionGroup,
    expected: CustomPinState,
    change: AuthenticatedProtectionChange,
): ProtectionGroup? {
    if (!expected.settingsLocked || current.customPinState() != expected) return null
    return when (change) {
        AuthenticatedProtectionChange.DisableSettingsLock -> current.copy(protectionLockSensitiveSettings = false)
        AuthenticatedProtectionChange.DisableCustomPin ->
            if (expected.usesCustomPin) current.copy(protectionUseCustomLock = false) else null
        is AuthenticatedProtectionChange.SetMethod ->
            if (!expected.usesCustomPin && expected.method != change.method) {
                current.copy(protectionLockMethod = change.method)
            } else null
    }
}

sealed interface AuthenticatedProtectionChange {
    data object DisableSettingsLock : AuthenticatedProtectionChange
    data object DisableCustomPin : AuthenticatedProtectionChange
    data class SetMethod(val method: SettingsLockMethod) : AuthenticatedProtectionChange
}
