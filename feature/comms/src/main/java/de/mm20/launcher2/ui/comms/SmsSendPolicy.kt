package de.mm20.launcher2.ui.comms

/** INVARIANT: A completed send can clear only fields that were not edited since that send began. */
class MessageDraftRevision {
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

/** INVARIANT: Only a failed outgoing text message can be resent as SMS; a failed MMS
 * (attachments present) or a group message must not silently lose its attachments/recipients. */
fun canRetryMessage(outgoing: Boolean, failed: Boolean, body: String, attachmentCount: Int, recipientCount: Int): Boolean =
    outgoing && failed && body.isNotBlank() && attachmentCount == 0 && recipientCount == 1

/** Attachments are deduplicated and capped, so picking the same file twice or a whole
 * folder cannot produce a duplicate or an MMS that is certain to fail. */
fun <T> mergeAttachments(existing: List<T>, picked: List<T>, max: Int = 10): List<T> =
    (existing + picked).distinct().take(max.coerceAtLeast(0))
