package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class SmsReplyPolicyTest {
    @Test fun lockedSessionNeverReachesTheSmsTransport() {
        var calls = 0
        val result = sendReplyWithPolicy(true, { null }) { calls++; true }
        assertEquals(ReplySendResult.PREPARATION_FAILED, result)
        assertEquals(0, calls)
    }

    @Test fun protectedReplyPassesCiphertextToTransport() {
        var payload: String? = null
        val result = sendReplyWithPolicy(true, { "ciphertext" }) { payload = it; true }
        assertEquals(ReplySendResult.SENT, result)
        assertEquals("ciphertext", payload)
    }

    @Test fun regularReplyUsesTheExistingPlainSmsPath() {
        val result = sendReplyWithPolicy(false, { error("encryption should not be called") }) { it == null }
        assertEquals(ReplySendResult.SENT, result)
    }

    @Test fun transportFailureIsDistinguishedFromMissingEncryption() {
        val result = sendReplyWithPolicy(true, { "ciphertext" }) { false }
        assertEquals(ReplySendResult.SEND_FAILED, result)
    }
}
