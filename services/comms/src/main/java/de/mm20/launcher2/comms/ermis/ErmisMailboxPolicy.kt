package de.mm20.launcher2.comms.ermis

import java.util.Locale

/** IMAP UIDs and UIDVALIDITY are scoped to one account and mailbox, never to an account alone. */
object ErmisMailboxPolicy {
    const val SERVER_SEARCH_WINDOW = 5000
    const val SERVER_SEARCH_RESULTS = 100
    fun folder(value: String): String {
        require(value.isNotEmpty() && value.length <= 1024 && value.none { it == '\r' || it == '\n' || it == '\u0000' })
        return if (value.equals("INBOX", true)) "INBOX" else value
    }
    fun customFolder(value: String): String {
        val canonical = folder(value.trim())
        require(canonical != "INBOX" && canonical.none { it.isISOControl() || it == '*' || it == '%' })
        return canonical
    }
    fun validityKey(accountId: String, mailbox: String): String {
        require(accountId.isNotEmpty() && !accountId.contains('|'))
        val canonical = folder(mailbox)
        // Keep existing INBOX UIDVALIDITY entries readable after the schema upgrade.
        return if (canonical == "INBOX") accountId else "$accountId|$canonical"
    }
    fun matches(message: ErmisMessage, accountId: String, mailbox: String, uid: Long? = null): Boolean =
        message.accountId == accountId && folder(message.folder) == folder(mailbox) && (uid == null || message.uid == uid)
    /** Refresh exactly one catalog; mailbox IDs are not globally unique across accounts. */
    fun mergeFolders(previous: List<ErmisFolder>, accountId: String, loaded: List<ErmisFolder>): List<ErmisFolder> {
        require(loaded.all { it.accountId == accountId }) { "Mismatched folder account" }
        return previous.filterNot { it.accountId == accountId } + loaded.distinctBy { folder(it.id) }
    }

    fun isMoveTarget(message: ErmisMessage, target: ErmisFolder): Boolean =
        target.accountId == message.accountId &&
            runCatching { folder(target.id) != folder(message.folder) }.getOrDefault(false)

    fun moveTargets(message: ErmisMessage, folders: List<ErmisFolder>): List<ErmisFolder> =
        folders.filter { isMoveTarget(message, it) }

    /** Prefer the account's explicit Archive over its All Mail fallback. */
    fun archiveTarget(message: ErmisMessage, folders: List<ErmisFolder>): ErmisFolder? {
        val owned = folders.filter { it.accountId == message.accountId }
        val preferred = owned.firstOrNull { it.role == ErmisFolderRole.ARCHIVE }
            ?: owned.firstOrNull { it.role == ErmisFolderRole.ALL }
        return preferred?.takeIf { isMoveTarget(message, it) }
    }

    fun roleTarget(message: ErmisMessage, folders: List<ErmisFolder>, role: ErmisFolderRole): ErmisFolder? =
        moveTargets(message, folders).firstOrNull { it.role == role }

    fun role(fullName: String, name: String, attributes: List<String>): ErmisFolderRole {
        if (fullName.equals("INBOX", true)) return ErmisFolderRole.INBOX
        val roles = mapOf("\\trash" to ErmisFolderRole.TRASH, "\\junk" to ErmisFolderRole.SPAM,
            "\\sent" to ErmisFolderRole.SENT, "\\drafts" to ErmisFolderRole.DRAFTS,
            "\\archive" to ErmisFolderRole.ARCHIVE, "\\all" to ErmisFolderRole.ALL)
        val flags = attributes.map { it.lowercase(Locale.ROOT) }.toSet()
        roles.entries.firstOrNull { it.key in flags }?.let { return it.value }
        return when (name.lowercase(Locale.ROOT)) {
            "sent", "sent mail", "sent items" -> ErmisFolderRole.SENT
            "drafts" -> ErmisFolderRole.DRAFTS
            "trash", "deleted items", "deleted messages" -> ErmisFolderRole.TRASH
            "spam", "junk", "junk email", "junk e-mail" -> ErmisFolderRole.SPAM
            "archive", "archives" -> ErmisFolderRole.ARCHIVE
            "all mail" -> ErmisFolderRole.ALL
            else -> ErmisFolderRole.OTHER
        }
    }
}

/** Sync timestamps are scoped to an account and mailbox, and bounded like the mailbox cache. */
object ErmisSyncTimePolicy {
    const val MAX_SYNC_TIMES = 256

    fun key(accountId: String, folder: String): String {
        require(accountId.isNotEmpty() && !accountId.contains('|'))
        val canonical = ErmisMailboxPolicy.folder(folder)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return "$accountId|" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    // INVARIANT: An all-accounts status must not imply that an unsynced account was synchronized.
    fun lastForAccounts(times: Map<String, Long>, accountIds: List<String>, folder: String): Long? {
        if (accountIds.isEmpty()) return null
        val values = accountIds.map { times[key(it, folder)]?.takeIf { time -> time > 0 } ?: return null }
        return values.minOrNull()
    }

    fun record(times: Map<String, Long>, accountId: String, folder: String, timestamp: Long): Map<String, Long> =
        (times + (key(accountId, folder) to timestamp)).entries
            .sortedByDescending { it.value }.take(MAX_SYNC_TIMES).associate { it.key to it.value }

    fun removeAccount(times: Map<String, Long>, accountId: String): Map<String, Long> =
        times.filterKeys { !it.startsWith("$accountId|") }
}

/** The destructive half of fallback MOVE cannot run before the server confirms COPY. */
internal object ErmisMovePolicy {
    fun execute(supportsMove: Boolean, supportsUidExpunge: Boolean,
        move: () -> Unit, copy: () -> Unit, markDeleted: () -> Unit, expungeSelected: () -> Unit) {
        if (supportsMove) { move(); return }
        copy() // A failed/uncertain COPY leaves source flags untouched.
        markDeleted()
        if (supportsUidExpunge) expungeSelected()
    }
}
