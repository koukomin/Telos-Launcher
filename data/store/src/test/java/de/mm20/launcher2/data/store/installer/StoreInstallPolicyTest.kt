package de.mm20.launcher2.data.store.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreInstallPolicyTest {
    @Test
    fun sessionSettingNeverBypassesSystemConfirmation() {
        assertEquals(emptyList<String>(), StoreInstallPolicy.backends("session", shizukuReady = true, rootReady = true))
        assertFalse(StoreInstallPolicy.canInstallSilently("session", shizukuReady = true, rootReady = true, deviceOwner = false))
        assertEquals(emptyList<String>(), StoreInstallPolicy.backends("external:com.example", true, true))
    }

    @Test
    fun explicitAutoUsesPrivilege() {
        assertEquals(listOf("shizuku", "root"), StoreInstallPolicy.backends("auto", true, true))
        assertTrue(StoreInstallPolicy.canInstallSilently("auto", shizukuReady = true, rootReady = false, deviceOwner = false))
    }

    @Test
    fun sessionWithoutPrivilegeIsNotSilent() {
        assertEquals(emptyList<String>(), StoreInstallPolicy.backends("session", false, false))
        assertFalse(StoreInstallPolicy.canInstallSilently("session", false, false, deviceOwner = false))
        assertFalse(StoreInstallPolicy.canInstallSilently("session", false, false, deviceOwner = true))
    }

    @Test
    fun explicitShizukuDoesNotFallBackToRoot() {
        assertEquals(emptyList<String>(), StoreInstallPolicy.backends("shizuku", shizukuReady = false, rootReady = true))
    }
    @Test
    fun explicitBackendMustActuallyBeAuthorizedAndExternalIsNeverSilent() {
        assertFalse(StoreInstallPolicy.canInstallSilently("shizuku", false, true, true))
        assertFalse(StoreInstallPolicy.canInstallSilently("root", true, false, true))
        assertTrue(StoreInstallPolicy.canInstallSilently("shizuku", true, false, false))
        assertTrue(StoreInstallPolicy.canInstallSilently("root", false, true, false))
        assertFalse(StoreInstallPolicy.canInstallSilently("external:example/Installer", true, true, true))
    }
    @Test
    fun backgroundRequiresExplicitAuthorizedShizukuAndNeverDeviceOwnerSession() {
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("root", true, true))
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("external:example/Installer", true, true))
        assertTrue(StoreInstallPolicy.canInstallSilentlyInBackground("shizuku", true, false))
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("shizuku", false, true))
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("session", false, true))
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("session", false, false))
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("session", true, true))
        assertTrue(StoreInstallPolicy.canInstallSilentlyInBackground("auto", true, false))
        assertFalse(StoreInstallPolicy.canInstallSilentlyInBackground("auto", false, true))
        assertFalse(StoreInstallPolicy.canInstallSilently("unknown", true, true, true))
        assertFalse(StoreInstallPolicy.canInstallSilently("session", true, true, true))
    }
}
