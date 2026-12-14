package de.mm20.launcher2.ui.settings.search

import de.mm20.launcher2.preferences.SettingsLockMethod
import de.mm20.launcher2.preferences.protection.CustomPinState
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFilterAccessTest {
    private val device = CustomPinState(true, SettingsLockMethod.DeviceCredential, false, null)

    @Test
    fun `unknown settings and missing activity never open a protected filter`() {
        assertEquals(SearchFilterAccess.Pending, searchFilterAccess(null, true))
        assertEquals(SearchFilterAccess.Unavailable, searchFilterAccess(device, false))
        assertEquals(SearchFilterAccess.System, searchFilterAccess(device, true))
    }

    @Test
    fun `custom pin is requested even without a fragment activity`() {
        val custom = device.copy(usesCustomPin = true, pinHash = "test-hash")
        assertEquals(SearchFilterAccess.Pin, searchFilterAccess(custom, false))
    }

    @Test
    fun `missing custom pin uses system recovery and unlocked settings open directly`() {
        assertEquals(SearchFilterAccess.System, searchFilterAccess(device.copy(usesCustomPin = true), true))
        assertEquals(SearchFilterAccess.Unavailable, searchFilterAccess(device.copy(usesCustomPin = true), false))
        assertEquals(SearchFilterAccess.Open, searchFilterAccess(device.copy(settingsLocked = false), false))
    }
}
