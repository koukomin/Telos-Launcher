package de.mm20.launcher2.comms.ermis

import org.junit.Assert.*
import org.junit.Test

class ErmisDraftPolicyTest {
    private val draft = ErmisSavedDraft("draft-1", "account-1", "unfinished@", "", "Body", updatedAt = 1L)
    @Test fun incompleteAddressIsPreservedAndUpdatesKeepASingleDraft() {
        val first = ErmisDraftPolicy.upsert(emptyList(), draft)
        val updated = ErmisDraftPolicy.upsert(first, draft.copy(body = "Updated", updatedAt = 2L))
        assertEquals(1, updated.size)
        assertEquals("unfinished@", updated.single().to)
        assertEquals("Updated", updated.single().body)
    }
    @Test fun refusesToEvictDraftsWhenCountLimitIsReached() {
        val full = (1..25).map { draft.copy(id = "draft-$it") }
        assertThrows(IllegalArgumentException::class.java) { ErmisDraftPolicy.upsert(full, draft.copy(id = "draft-26")) }
        assertEquals(25, ErmisDraftPolicy.upsert(full, draft.copy(body = "Still editable")).size)
    }
    @Test fun unicodeBodyBudgetCountsBytesAndNeverTruncates() {
        assertThrows(IllegalArgumentException::class.java) { ErmisDraftPolicy.validate(draft.copy(body = "α".repeat(100_001))) }
        ErmisDraftPolicy.validate(draft.copy(body = "α".repeat(100_000)))
        assertThrows(IllegalArgumentException::class.java) {
            ErmisDraftPolicy.upsert((1..20).map { draft.copy(id = "draft-$it", body = "a".repeat(200_000)) }, draft.copy(id = "more"))
        }
    }
    @Test fun rejectsUnpersistableAttachmentFormsAndHeaderInjection() {
        assertThrows(IllegalArgumentException::class.java) { ErmisDraftPolicy.validate(draft.copy(attachmentUris = listOf("file:///sdcard/private"))) }
        assertThrows(IllegalArgumentException::class.java) { ErmisDraftPolicy.validate(draft.copy(subject = "ok\r\nBcc: other")) }
        val uri = "content://documents/document/1"
        ErmisDraftPolicy.validate(draft.copy(attachmentUris = listOf(uri)))
        assertThrows(IllegalArgumentException::class.java) { ErmisDraftPolicy.validate(draft.copy(attachmentUris = listOf(uri, uri))) }
    }

    @Test fun removingSourceAccountKeepsOtherAccountsForwardDraftIntact() {
        val otherAccountDraft = draft.copy(id = "other", accountId = "account-2",
            body = "Unfinished message", forwardSource = ErmisForwardSource("account-1", "INBOX", 4, 7))
        val independentDraft = draft.copy(id = "independent", accountId = "account-2")
        assertEquals(listOf(otherAccountDraft, independentDraft),
            ErmisDraftPolicy.afterAccountRemoval(listOf(draft, otherAccountDraft, independentDraft), "account-1"))
        assertEquals(listOf(draft),
            ErmisDraftPolicy.afterAccountRemoval(listOf(draft, otherAccountDraft, independentDraft), "account-2"))
        val source = otherAccountDraft.forwardSource!!
        ErmisDraftPolicy.requireForwardSourceForSave(source, otherAccountDraft.id, listOf(otherAccountDraft), setOf("account-2"))
        ErmisDraftPolicy.requireForwardSourceForSave(source, "new-draft", emptyList(), setOf("account-1", "account-2"))
        assertThrows(IllegalArgumentException::class.java) {
            ErmisDraftPolicy.requireForwardSourceForSave(source, "new-draft", listOf(otherAccountDraft), setOf("account-2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ErmisDraftPolicy.requireForwardSourceForSave(source.copy(uid = 5), otherAccountDraft.id, listOf(otherAccountDraft), setOf("account-2"))
        }
    }
}
