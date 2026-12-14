package de.mm20.launcher2.ui.component.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class VirtualLockTogglePolicyTest {
    @Test
    fun disablingAnExistingLockAlwaysRequiresAuthentication() {
        assertEquals(VirtualLockToggleAction.Authenticate, virtualLockToggleAction(true, false, true))
        assertEquals(VirtualLockToggleAction.Authenticate, virtualLockToggleAction(true, false, false))
    }

    @Test
    fun loadingAndUnchangedValuesCannotChangeProtection() {
        assertEquals(VirtualLockToggleAction.Ignore, virtualLockToggleAction(null, false, true))
        assertEquals(VirtualLockToggleAction.Ignore, virtualLockToggleAction(true, false, null))
        assertEquals(VirtualLockToggleAction.Ignore, virtualLockToggleAction(true, true, true))
    }

    @Test
    fun enablingRequiresConfiguredAppLock() {
        assertEquals(VirtualLockToggleAction.Configure, virtualLockToggleAction(false, true, false))
        assertEquals(VirtualLockToggleAction.Enable, virtualLockToggleAction(false, true, true))
    }
}
