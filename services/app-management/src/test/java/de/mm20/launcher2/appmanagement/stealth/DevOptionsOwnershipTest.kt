package de.mm20.launcher2.appmanagement.stealth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevOptionsOwnershipTest {
    private val hidden = DebugFlagState(0, 0, 0)
    private val mixed = DebugFlagState(1, 1, 0)

    @Test
    fun blankSeededAndHeuristicPackagesCannotActivateWithoutExplicitSelection() {
        val choices = setOf("com.explicit.app", "")
        assertFalse(isExplicitCloakPackage("", choices))
        assertFalse(isExplicitCloakPackage(" ", choices))
        assertFalse(isExplicitCloakPackage("gr.nbg.mobilebanking", choices))
        assertFalse(isExplicitCloakPackage("com.new.wallet", choices))
        assertTrue(isExplicitCloakPackage("com.explicit.app", choices))
    }

    @Test
    fun validLiveOwnedTransactionMayRestoreMixedStateExactly() {
        assertTrue(canRestoreOwnedFlags(mixed, hidden, true, true, false))
        assertTrue(mixed.known)
        assertFalse(mixed.allOff)
    }

    @Test
    fun missingUnknownOrUnverifiedRecordNeverRestores() {
        assertFalse(canRestoreOwnedFlags(null, hidden, true, true, true))
        assertFalse(canRestoreOwnedFlags(DebugFlagState(-1, 1, 1), hidden, true, true, true))
        assertFalse(canRestoreOwnedFlags(mixed, hidden, false, true, true))
    }

    @Test
    fun externalChangesOrUnreadableSettingsPreventRestore() {
        assertFalse(canRestoreOwnedFlags(mixed, DebugFlagState(0, 1, 0), true, true, true))
        assertFalse(canRestoreOwnedFlags(mixed, DebugFlagState(0, 0, -1), true, true, true))
    }

    @Test
    fun afterProcessRestartOnlyExplicitRestoreCanUseVerifiedRecord() {
        assertFalse(canRestoreOwnedFlags(mixed, hidden, true, false, false))
        assertTrue(canRestoreOwnedFlags(mixed, hidden, true, false, true))
    }
}
