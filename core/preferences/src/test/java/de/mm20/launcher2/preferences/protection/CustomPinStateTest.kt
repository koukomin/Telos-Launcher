package de.mm20.launcher2.preferences.protection

import de.mm20.launcher2.preferences.ProtectionGroup
import de.mm20.launcher2.preferences.SettingsLockMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CustomPinStateTest {
    private val deviceLock = ProtectionGroup(protectionLockSensitiveSettings = true)

    @Test
    fun `new pin and custom mode change together`() {
        val updated = replaceCustomPin(deviceLock, deviceLock.customPinState(), "new-hash")!!
        assertEquals("new-hash", updated.protectionCustomLockHashed)
        assertEquals(true, updated.protectionUseCustomLock)
        assertEquals(deviceLock.protectionLockMethod, updated.protectionLockMethod)
    }

    @Test
    fun `stale authentication cannot replace a changed lock`() {
        val expected = deviceLock.customPinState()
        assertNull(replaceCustomPin(deviceLock.copy(protectionLockSensitiveSettings = false), expected, "new"))
        assertNull(replaceCustomPin(deviceLock.copy(protectionLockMethod = SettingsLockMethod.BiometricsOnly), expected, "new"))
        assertNull(replaceCustomPin(deviceLock.copy(protectionCustomLockHashed = "other"), expected, "new"))
        assertNull(replaceCustomPin(deviceLock.copy(protectionUseCustomLock = true), expected, "new"))
    }

    @Test
    fun `a missing custom pin falls back to system authentication`() {
        val missing = deviceLock.copy(protectionUseCustomLock = true)
        assertEquals(CustomPinChangeAuth.System, missing.customPinState().changeAuthentication())
        assertEquals("new", replaceCustomPin(missing, missing.customPinState(), "new")!!.protectionCustomLockHashed)
    }

    @Test
    fun `unlocked settings cannot authorize a pin change`() {
        val unlocked = deviceLock.copy(protectionLockSensitiveSettings = false)
        assertEquals(CustomPinChangeAuth.Unavailable, unlocked.customPinState().changeAuthentication())
        assertNull(replaceCustomPin(unlocked, unlocked.customPinState(), "new"))
    }

    @Test
    fun `changing the pin requires the currently configured method`() {
        assertEquals(CustomPinChangeAuth.System, deviceLock.customPinState().changeAuthentication())
        val custom = deviceLock.copy(protectionUseCustomLock = true, protectionCustomLockHashed = "old-hash")
        assertEquals(CustomPinChangeAuth.ExistingPin, custom.customPinState().changeAuthentication())
        assertEquals("replacement", replaceCustomPin(custom, custom.customPinState(), "replacement")!!.protectionCustomLockHashed)
    }

    @Test
    fun `snapshot string hides the pin hash`() {
        assertFalse(deviceLock.copy(protectionCustomLockHashed = "private-hash").customPinState().toString().contains("private-hash"))
    }
}
