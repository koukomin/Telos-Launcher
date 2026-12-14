package de.mm20.launcher2.preferences.protection

import de.mm20.launcher2.preferences.ProtectionGroup
import de.mm20.launcher2.preferences.SettingsLockMethod

/** A successful system prompt authorizes only the lock method that was shown. */
internal fun disableLauncherLock(current: ProtectionGroup, authenticatedMethod: SettingsLockMethod): ProtectionGroup? {
    if (!current.protectionLockLauncher || current.protectionLockMethod != authenticatedMethod) return null
    return current.copy(protectionLockLauncher = false)
}
