package de.mm20.launcher2.comms.youtube

import android.content.Context
import de.mm20.launcher2.comms.remote.SecretBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Call credential access on IO: Android Keystore protects stored cookies. */
object YouTubeAccountManager {
    private const val PREFS = "youtube_account"
    private const val KEY = "cookie_encrypted"

    // A session revision is process-local, contains no cookie/hash or account
    // identifier, and changes even when a user signs back in with the same cookie.
    private val revisions = MutableStateFlow(0L)
    val sessionRevision: StateFlow<Long> = revisions

    data class IdentitySnapshot(
        val revision: Long,
        val loggedIn: Boolean,
        val expired: Boolean,
        val info: YouTubeAccountInfo?,
    )

    @Synchronized
    fun setCookie(context: Context, cookie: String) {
        require(cookie.length <= 64_000 && YouTubeSessionPolicy.sapisid(cookie) != null)
        val encrypted = SecretBox.encrypt(cookie)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, encrypted).remove("cookie").putBoolean("expired", false)
            .remove("account_name").remove("account_handle").remove("account_email").remove("account_avatar").apply()
        revisions.value++
        clearPlaylistCache(context)
    }

    @Synchronized
    fun getCookie(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("expired", false)) return null
        val saved = prefs.getString(KEY, null)
        if (saved != null) return SecretBox.decrypt(saved).takeIf { YouTubeSessionPolicy.sapisid(it) != null }
        val legacy = prefs.getString("cookie", null) ?: return null
        return runCatching { setCookie(context, legacy); legacy }.getOrNull()
    }

    @Synchronized
    fun markExpired(context: Context, expired: Boolean = true, expectedRevision: Long? = null) {
        if (expectedRevision != null && revisions.value != expectedRevision) return
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("expired", expired)
        if (expired) {
            edit.remove(KEY).remove("cookie")
                .remove("account_name").remove("account_handle").remove("account_email").remove("account_avatar")
        }
        edit.apply()
        revisions.value++
        if (expired) clearPlaylistCache(context)
    }

    fun isExpired(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("expired", false)
    fun isValid(context: Context): Boolean = getCookie(context) != null

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        revisions.value++
        clearPlaylistCache(context)
    }

    /** Snapshot of one session, so a changed login cannot reuse the previous identity. */
    @Synchronized
    fun identitySnapshot(context: Context): IdentitySnapshot {
        val valid = isValid(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = prefs.getString("account_name", null)?.takeIf { it.isNotBlank() }
        // Older versions cached email too. It is not a public profile field;
        // keep it only in the live network result, never in the disk cache.
        if (prefs.contains("account_email")) prefs.edit().remove("account_email").apply()
        val info = if (valid && name != null) YouTubeAccountInfo(
            name = name,
            handle = prefs.getString("account_handle", null),
            email = null,
            avatarUrl = prefs.getString("account_avatar", null)?.let(YouTubeAccountInfoParser::upgradeAvatarUrl),
        ) else null
        if (!valid && listOf("account_name", "account_handle", "account_avatar").any(prefs::contains)) prefs.edit()
            .remove("account_name").remove("account_handle").remove("account_avatar").apply()
        return IdentitySnapshot(revisions.value, valid, prefs.getBoolean("expired", false), info)
    }

    /** Save only if the network response still belongs to this exact session. */
    @Synchronized
    fun saveAccountInfo(context: Context, expectedRevision: Long, info: YouTubeAccountInfo): Boolean {
        if (revisions.value != expectedRevision || !isValid(context) ||
            revisions.value != expectedRevision) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("account_name", info.name)
            .putString("account_handle", info.handle)
            .remove("account_email")
            .putString("account_avatar", info.avatarUrl?.let(YouTubeAccountInfoParser::upgradeAvatarUrl))
            .apply()
        return true
    }

    @Synchronized
    fun cachedAccountInfo(context: Context, expectedRevision: Long? = null): YouTubeAccountInfo? =
        identitySnapshot(context).let { snapshot ->
            snapshot.info.takeIf { expectedRevision == null || snapshot.revision == expectedRevision }
        }

    /** Serialize a private cache write with logout/account switching. */
    @Synchronized
    internal fun runForSession(expectedRevision: Long, write: () -> Unit): Boolean {
        if (revisions.value != expectedRevision) return false
        write()
        return true
    }

    private fun clearPlaylistCache(context: Context) {
        context.cacheDir.listFiles()?.filter { it.name.startsWith("user_playlists_cache") }?.forEach { it.delete() }
    }
}
