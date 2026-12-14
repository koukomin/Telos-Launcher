package de.mm20.launcher2.preferences.protection

import de.mm20.launcher2.preferences.ProtectionGroup
import de.mm20.launcher2.preferences.SettingsLockMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherLockChangeTest {
    private val locked = ProtectionGroup(protectionLockLauncher = true)

    @Test
    fun `system authentication disables only the launcher lock`() {
        val current = locked.copy(protectionUseCustomLock = true, protectionCustomLockHashed = "test-hash")
        val updated = disableLauncherLock(current, SettingsLockMethod.DeviceCredential)!!
        assertEquals(current.copy(protectionLockLauncher = false), updated)
    }

    @Test
    fun `stale method or already disabled lock cannot be changed`() {
        assertNull(disableLauncherLock(locked, SettingsLockMethod.BiometricsOnly))
        assertNull(disableLauncherLock(locked.copy(protectionLockLauncher = false), SettingsLockMethod.DeviceCredential))
    }
}
