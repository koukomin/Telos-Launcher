package de.mm20.launcher2.ui.comms

import kotlinx.coroutines.CancellationException
import de.mm20.launcher2.comms.sms.sendWithRequiredEncryption
import org.junit.Assert.*
import org.junit.Test

class SmsSendPolicyTest {
    @Test fun failedEncryptionCannotInvokeTheSenderWithPlaintext() {
        var sends = 0
        assertFalse(sendWithRequiredEncryption(true, { null }) { sends++; true })
        assertFalse(sendWithRequiredEncryption(true, { "" }) { sends++; true })
        assertFalse(sendWithRequiredEncryption(true, { error("key unavailable") }) { sends++; true })
        assertEquals(0, sends)
    }

    @Test fun requestedEncryptionSendsOnlyTheEncryptedPayload() {
        var sent: String? = null
        assertTrue(sendWithRequiredEncryption(true, { "ciphertext" }) { sent = it; true })
        assertEquals("ciphertext", sent)
    }

    @Test fun normalSmsDoesNotRequireAnEncryptionSession() {
        assertTrue(sendWithRequiredEncryption(false, { error("not called") }) { it == null })
    }

    @Test fun cancellationIsNotTreatedAsAnOrdinarySendFailure() {
        assertThrows(CancellationException::class.java) {
            sendWithRequiredEncryption(true, { throw CancellationException() }) { true }
        }
    }

    @Test fun aSendDoesNotClearNewTextOrNewAttachments() {
        val draft = MessageDraftRevision()
        val sent = draft.snapshot()
        draft.bodyChanged()
        draft.attachmentsChanged()
        var cleared = 0
        draft.clearUnchanged(sent, { cleared++ }, { cleared++ })
        assertEquals(0, cleared)
    }

    @Test fun unchangedFieldsClearIndependentlyAfterSend() {
        val draft = MessageDraftRevision()
        val sent = draft.snapshot()
        draft.bodyChanged()
        var bodyCleared = false
        var attachmentsCleared = false
        draft.clearUnchanged(sent, { bodyCleared = true }, { attachmentsCleared = true })
        assertFalse(bodyCleared)
        assertTrue(attachmentsCleared)
    }

    @Test fun onlyFailedSingleTextMessagesCanBeResent() {
        assertTrue(canRetryMessage(outgoing = true, failed = true, body = "hi", attachmentCount = 0, recipientCount = 1))
        assertFalse(canRetryMessage(outgoing = true, failed = true, body = "hi", attachmentCount = 1, recipientCount = 1))
        assertFalse(canRetryMessage(outgoing = true, failed = true, body = "hi", attachmentCount = 0, recipientCount = 2))
        assertFalse(canRetryMessage(outgoing = false, failed = true, body = "hi", attachmentCount = 0, recipientCount = 1))
        assertFalse(canRetryMessage(outgoing = true, failed = false, body = "hi", attachmentCount = 0, recipientCount = 1))
        assertFalse(canRetryMessage(outgoing = true, failed = true, body = " ", attachmentCount = 0, recipientCount = 1))
    }

    @Test fun attachmentsAreDeduplicatedAndCapped() {
        assertEquals(listOf("a", "b", "c"), mergeAttachments(listOf("a", "b"), listOf("b", "c", "a")))
        assertEquals(10, mergeAttachments((1..8).toList(), (9..20).toList()).size)
    }

    @Test fun retypingTheSameTextStillCountsAsANewDraft() {
        val draft = MessageDraftRevision()
        val sent = draft.snapshot()
        draft.bodyChanged()
        draft.bodyChanged()
        var cleared = false
        draft.clearUnchanged(sent, { cleared = true }, {})
        assertFalse(cleared)
    }
}
