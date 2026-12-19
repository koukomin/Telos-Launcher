package de.mm20.launcher2.ui.webapp

import de.mm20.launcher2.search.WebAppShortcut
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Android identifies notifications by (tag, id). Keep a website's replacement tag within its
 * shortcut, and give notifications without a tag their own identity.
 */
internal fun webAppNotificationTag(shortcutKey: String?, shortcutUrl: String, tag: String?): String {
    if (tag.isNullOrEmpty()) return "telos.webapp.untagged:${UUID.randomUUID()}"
    val source = shortcutKey ?: shortcutUrl
    val kind = if (shortcutKey == null) "url" else "key"
    return "telos.webapp.tagged:$kind:${source.length}:$source:${tag.length}:$tag"
}

/** Judge the sender against the saved shortcut, not the settings from when the page opened. */
internal fun canPostWebAppNotification(shortcut: WebAppShortcut?, openedUrl: String): Boolean =
    shortcut != null && shortcut.notificationsEnabled && shortcut.rendererPackage == null &&
        shortcut.url == openedUrl

/** Scope early injection to the saved HTTP(S) origin, with no wildcard or URL credentials. */
internal fun webAppNotificationOrigin(address: String): String? {
    val url = address.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().removeSuffix("/")
}
