package de.mm20.launcher2.comms.sms

/** INVARIANT: An MMS is never sent with silently omitted user-selected attachments. */
internal fun <T> prepareMmsParts(text: String, attachments: List<T>, read: (T, Int) -> MmsPart?): List<MmsPart>? {
    val parts = mutableListOf<MmsPart>()
    if (text.isNotBlank()) parts += MmsPart("text/plain", "text.txt", text.trim().toByteArray(Charsets.UTF_8))
    attachments.forEachIndexed { index, attachment ->
        parts += read(attachment, index) ?: return null
    }
    return parts.takeIf { it.isNotEmpty() }
}
