package de.mm20.launcher2.preferences.protection

import de.mm20.launcher2.preferences.ProtectionGroup
import de.mm20.launcher2.preferences.SettingsLockMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthenticatedProtectionChangeTest {
    private val locked = ProtectionGroup(protectionLockSensitiveSettings = true)

    @Test
    fun `authorized changes affect only the requested setting`() {
        assertEquals(locked.copy(protectionLockSensitiveSettings = false),
            changeAuthenticatedProtection(locked, locked.customPinState(), AuthenticatedProtectionChange.DisableSettingsLock))
        assertEquals(locked.copy(protectionLockMethod = SettingsLockMethod.BiometricsOnly),
            changeAuthenticatedProtection(locked, locked.customPinState(), AuthenticatedProtectionChange.SetMethod(SettingsLockMethod.BiometricsOnly)))
        val custom = locked.copy(protectionUseCustomLock = true, protectionCustomLockHashed = "hash")
        assertEquals(custom.copy(protectionUseCustomLock = false),
            changeAuthenticatedProtection(custom, custom.customPinState(), AuthenticatedProtectionChange.DisableCustomPin))
    }

    @Test
    fun `stale credentials and modes cannot authorize a change`() {
        val expected = locked.customPinState()
        val changes = listOf(AuthenticatedProtectionChange.DisableSettingsLock,
            AuthenticatedProtectionChange.DisableCustomPin,
            AuthenticatedProtectionChange.SetMethod(SettingsLockMethod.BiometricsOnly))
        val changedStates = listOf(locked.copy(protectionLockSensitiveSettings = false),
            locked.copy(protectionLockMethod = SettingsLockMethod.BiometricsOnly),
            locked.copy(protectionUseCustomLock = true), locked.copy(protectionCustomLockHashed = "new"))
        for (change in changes) for (current in changedStates) {
            assertNull(changeAuthenticatedProtection(current, expected, change))
        }
        assertNull(changeAuthenticatedProtection(locked, expected, AuthenticatedProtectionChange.DisableCustomPin))
        assertNull(changeAuthenticatedProtection(locked, expected, AuthenticatedProtectionChange.SetMethod(expected.method)))
    }
}
