package de.mm20.launcher2.ui.comms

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
