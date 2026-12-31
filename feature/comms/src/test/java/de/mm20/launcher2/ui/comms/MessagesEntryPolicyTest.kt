package de.mm20.launcher2.ui.comms

import org.junit.Assert.*
import org.junit.Test

class MessagesEntryPolicyTest {
    @Test fun messagesEntryDoesNotDependOnPhonePreferenceOrSmsRole() {
        for (enabled in listOf(false, true)) for (userSet in listOf(false, true))
            for (visible in listOf(false, true)) for (defaultSms in listOf(false, true))
                assertTrue(isMessagesTabAvailable(true, enabled, userSet, visible, defaultSms))
    }
    @Test fun phoneHonorsSmsRoleAndExplicitPreference() {
        assertFalse(isMessagesTabAvailable(false, true, false, true, false))
        assertTrue(isMessagesTabAvailable(false, true, false, false, true))
        assertFalse(isMessagesTabAvailable(false, true, true, false, true))
        assertTrue(isMessagesTabAvailable(false, true, true, true, false))
        assertFalse(isMessagesTabAvailable(false, false, true, true, true))
    }
}
