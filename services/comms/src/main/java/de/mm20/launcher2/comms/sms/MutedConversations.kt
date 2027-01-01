package de.mm20.launcher2.comms.sms

import android.content.Context

/**
 * Conversations the user muted: their messages are stored and counted as unread, but
 * [SmsNotifier] shows no notification and no popup for them. Kept in app-private
 * preferences, keyed by the normalized address, so it works for alphanumeric senders
 * and group conversations as well as plain numbers.
 */
object MutedConversations {
    private const val PREFS = "telos_muted_conversations"
    private const val KEY = "muted"

    /**
     * Stable key for an address or a comma-separated group: the last 9 digits of each
     * number (so +30 and national forms match), or the lowercased sender id when a part
     * has no digits. Parts are sorted, so group order does not matter.
     */
    fun key(address: String): String = address.split(',')
        .map { part ->
            val digits = part.filter { it.isDigit() }
            if (digits.isNotEmpty()) digits.takeLast(9)
            else part.trim().lowercase().filter { it.isLetterOrDigit() }
        }
        .filter { it.isNotEmpty() }
        .sorted()
        .joinToString(",")

    fun mutedKeys(context: Context): Set<String> = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet()).orEmpty().toSet()
    }.getOrDefault(emptySet())

    fun isMuted(context: Context, address: String): Boolean {
        val key = key(address)
        return key.isNotEmpty() && key in mutedKeys(context)
    }

    @Synchronized
    fun setMuted(context: Context, address: String, muted: Boolean) {
        val key = key(address)
        if (key.isEmpty()) return
        runCatching {
            val next = mutedKeys(context).toMutableSet()
            if (muted) next += key else next -= key
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY, next).apply()
        }
    }
}
