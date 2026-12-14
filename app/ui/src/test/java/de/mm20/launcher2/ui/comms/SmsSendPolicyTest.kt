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
