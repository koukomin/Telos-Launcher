package de.mm20.launcher2.ui.comms

/** Each search owns a distinct token, so cancelled searches cannot finish their replacements. */
internal fun messageSearchPending(query: String, hasInbox: Boolean, token: Any, completed: Any?): Boolean =
    query.isNotBlank() && hasInbox && completed !== token

internal fun messageSearchResultsCurrent(token: Any, active: Any?): Boolean = active === token
