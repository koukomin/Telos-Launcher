package de.mm20.launcher2.ui.comms

import org.junit.Assert.*
import org.junit.Test

class MessageDraftsViewModelTest {
    @Test fun draftsAreIsolatedByRecipient() {
        val drafts = MessageDraftsViewModel(MessageDraftSession())
        drafts.setBody("2100000000", "first")
        drafts.setBody("6900000000", "second")
        assertEquals("first", drafts.get("+30 2100000000").body)
        assertEquals("second", drafts.get("6900000000").body)
        drafts.setBody("2100000000", "")
        assertEquals("second", drafts.get("6900000000").body)
    }

    @Test fun groupRecipientsUseAnOrderIndependentKey() {
        val drafts = MessageDraftsViewModel(MessageDraftSession())
        drafts.setBody("2100000000, 6900000000", "group")
        assertEquals("group", drafts.get("+30 6900000000, +30 2100000000").body)
        assertEquals("", drafts.get("2100000000").body)
    }

    @Test fun sharedTextIsAddedOnlyToTheChosenConversation() {
        val drafts = MessageDraftsViewModel(MessageDraftSession())
        drafts.appendShared("2100000000", "shared", emptyList())
        assertEquals("shared", drafts.get("2100000000").body)
        assertEquals("", drafts.get("6900000000").body)
    }
    @Test fun twoHostsShareChangesWithoutOverwritingOtherDrafts() {
        val session = MessageDraftSession()
        val phone = MessageDraftsViewModel(session)
        val messages = MessageDraftsViewModel(session)
        phone.setBody("2100000000", "one")
        messages.setBody("6900000000", "two")
        assertEquals("one", messages.get("2100000000").body)
        assertEquals("two", phone.get("6900000000").body)
    }

}
