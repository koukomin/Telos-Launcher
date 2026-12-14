package de.mm20.launcher2.ui.settings.protection

import de.mm20.launcher2.preferences.SettingsLockMethod
import de.mm20.launcher2.preferences.protection.CustomPinState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentCustomPinTest {
    private val configured = CustomPinState(true, SettingsLockMethod.DeviceCredential, true, "saved")

    @Test
    fun `matching PIN is accepted while settings remain unchanged`() = runBlocking {
        assertTrue(verifyCurrentCustomPin({ configured }) { it == "saved" })
    }

    @Test
    fun `wrong PIN or disabled custom lock is rejected`() = runBlocking {
        assertFalse(verifyCurrentCustomPin({ configured }) { false })
        assertFalse(verifyCurrentCustomPin({ configured.copy(usesCustomPin = false) }) { true })
        assertFalse(verifyCurrentCustomPin({ configured.copy(pinHash = null) }) { true })
    }

    @Test
    fun `a changed PIN or method invalidates an in-flight match`() = runBlocking {
        for (changed in listOf(configured.copy(pinHash = "new"), configured.copy(usesCustomPin = false),
            configured.copy(method = SettingsLockMethod.BiometricsOnly))) {
            var reads = 0
            assertFalse(verifyCurrentCustomPin({ if (reads++ == 0) configured else changed }) { true })
        }
    }
}
