package de.mm20.launcher2.appmanagement.shizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosShizukuWirelessDisablePolicyTest {

    @Test
    fun keepsWirelessEnabledWhenShellServerHasNoUsbAdb() {
        assertFalse(
            TelosShizukuHost.shouldDisableWirelessAfterStart(
                disableSetting = true,
                shizukuUid = 2000,
                usbAdbEnabled = false,
            ),
        )
    }

    @Test
    fun disablesWirelessWhenUsbAdbKeepsAdbdAlive() {
        assertTrue(
            TelosShizukuHost.shouldDisableWirelessAfterStart(
                disableSetting = true,
                shizukuUid = 2000,
                usbAdbEnabled = true,
            ),
        )
    }

    @Test
    fun disablesWirelessWhenServerRunsAsRoot() {
        assertTrue(
            TelosShizukuHost.shouldDisableWirelessAfterStart(
                disableSetting = true,
                shizukuUid = 0,
                usbAdbEnabled = false,
            ),
        )
    }

    @Test
    fun respectsDisabledUserSetting() {
        assertFalse(
            TelosShizukuHost.shouldDisableWirelessAfterStart(
                disableSetting = false,
                shizukuUid = 2000,
                usbAdbEnabled = true,
            ),
        )
    }
}
