package de.mm20.launcher2.ui.comms

import kotlinx.coroutines.CancellationException

/** INVARIANT: Never hand plaintext to the SMS sender after an encrypted send was requested. */
internal inline fun sendWithRequiredEncryption(
    requireEncryption: Boolean,
    encrypt: () -> String?,
    send: (String?) -> Boolean,
): Boolean {
    val wire = if (requireEncryption) {
        try {
            encrypt()?.takeIf { it.isNotBlank() } ?: return false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
    } else null
    return send(wire)
}

/** INVARIANT: A completed send can clear only fields that were not edited since that send began. */
internal class MessageDraftRevision {
    private var body = 0L
    private var attachments = 0L

    data class Snapshot(val body: Long, val attachments: Long)

    fun bodyChanged() { body++ }
    fun attachmentsChanged() { attachments++ }
    fun snapshot() = Snapshot(body, attachments)

    fun clearUnchanged(sent: Snapshot, clearBody: () -> Unit, clearAttachments: () -> Unit) {
        if (body == sent.body) clearBody()
        if (attachments == sent.attachments) clearAttachments()
    }
}
