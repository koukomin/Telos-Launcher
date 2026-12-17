package de.mm20.launcher2.comms.sms

/** A displayed message ID carries its store prefix; unrelated stores must never be touched. */
internal fun deleteSelectedMessage(
    messageId: String,
    deleteSms: (String) -> Int,
    deleteMms: (String) -> Int,
    deletePrivate: (String) -> Int = { 0 },
): Boolean {
    if (messageId.length < 2 || messageId.substring(1).any { it !in '0'..'9' }) return false
    val id = messageId.substring(1)
    return runCatching {
        when (messageId[0]) {
            's' -> deleteSms(id)
            'm' -> deleteMms(id)
            't' -> deletePrivate(id)
            else -> 0
        } > 0
    }.getOrDefault(false)
}

/** Both stores are attempted; any failure is reported because deletion may be partial. */
internal fun deleteConversationStores(deleteSms: () -> Int, deleteMms: () -> Int, deletePrivate: () -> Int = { 0 }): Boolean {
    val sms = runCatching { deleteSms() }
    val mms = runCatching { deleteMms() }
    val privateMessages = runCatching { deletePrivate() }
    return sms.isSuccess && mms.isSuccess && privateMessages.isSuccess &&
        (sms.getOrThrow() > 0 || mms.getOrThrow() > 0 || privateMessages.getOrThrow() > 0)
}
