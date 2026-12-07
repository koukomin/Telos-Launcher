package de.mm20.launcher2.appmanagement.shizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosShizukuBinderLeaseTest {
    @Test
    fun processRestartIsNotAReboot() {
        assertFalse(TelosShizukuBinderLease.rebooted(savedElapsed = 3_600_000L, nowElapsed = 3_700_000L))
    }

    @Test
    fun elapsedRealtimeResetMeansReboot() {
        assertTrue(TelosShizukuBinderLease.rebooted(savedElapsed = 3_600_000L, nowElapsed = 8_000L))
    }

    @Test
    fun newerApkServerRequiresRestart() {
        assertTrue(TelosShizukuBinderLease.shouldReplaceServer(apkVersion = 14, savedVersion = 13))
        assertFalse(TelosShizukuBinderLease.shouldReplaceServer(apkVersion = 13, savedVersion = 13))
        assertFalse(TelosShizukuBinderLease.shouldReplaceServer(apkVersion = 13, savedVersion = 0))
    }
}
