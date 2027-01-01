package de.mm20.launcher2.comms.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MutedConversationsTest {
    @Test fun internationalAndNationalFormsShareAKey() {
        assertEquals(MutedConversations.key("+30 691 234 5678"), MutedConversations.key("6912345678"))
    }

    @Test fun alphanumericSenderKeepsAKey() {
        assertEquals("vodafone", MutedConversations.key("Vodafone"))
        assertNotEquals("", MutedConversations.key("BANK-ALERT"))
    }

    @Test fun groupOrderDoesNotMatter() {
        assertEquals(
            MutedConversations.key("6911111111, 6922222222"),
            MutedConversations.key("6922222222,6911111111"),
        )
    }

    @Test fun blankAddressHasNoKey() {
        assertEquals("", MutedConversations.key("  "))
    }
}
