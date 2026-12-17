package de.mm20.launcher2.ui.applock

import java.util.UUID

internal const val WEB_APP_AUTH_GRANT = "de.mm20.launcher2.webapp.extra.AUTH_GRANT"
internal enum class WebAppAccess { Unlocked, Authenticated, NeedsAuthentication }

/** INVARIANT: A successful authentication permits one embedded launch of that shortcut only. */
internal object WebAppOpenGrants {
    private val grants = mutableMapOf<String, String>()

    @Synchronized fun issue(key: String): String = UUID.randomUUID().toString().also { grants[key] = it }

    @Synchronized fun consume(key: String, token: String?): Boolean {
        if (token == null || grants[key] != token) return false
        grants.remove(key)
        return true
    }

    fun access(key: String?, locked: Set<String>, restoredKey: String?, token: String?): WebAppAccess {
        if (key == null || key !in locked) return WebAppAccess.Unlocked
        return if (restoredKey == key || consume(key, token)) WebAppAccess.Authenticated
        else WebAppAccess.NeedsAuthentication
    }
}
