package de.mm20.launcher2.ui.contacts

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal data class GravatarContactProfile(
    val hash: String,
    val name: String?,
    val company: String?,
    val role: String?,
    val profileUrl: String?,
    val hasAvatar: Boolean,
)

internal sealed interface ContactProfileResult {
    data class Matched(val profile: GravatarContactProfile) : ContactProfileResult
    data object Missing : ContactProfileResult
    data object Unavailable : ContactProfileResult
}

internal object GravatarContactProfiles {
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val profileHosts = setOf("gravatar.com", "www.gravatar.com")
    private val avatarHosts = setOf("gravatar.com", "www.gravatar.com", "0.gravatar.com", "1.gravatar.com",
        "2.gravatar.com", "secure.gravatar.com")

    fun emailHash(email: String): String? {
        val normalized = email.trim().lowercase(Locale.ROOT)
        val parts = normalized.split('@')
        if (normalized.length !in 3..254 || normalized.any { it.isWhitespace() || it.isISOControl() } ||
            parts.size != 2 || parts.any(String::isEmpty)) return null
        return MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    /** Call off Main. Provider errors are distinct from no matching profile. */
    fun lookup(email: String): ContactProfileResult {
        val hash = emailHash(email) ?: return ContactProfileResult.Missing
        return request("https://api.gravatar.com/v3/profiles/$hash", "application/json") { status, connection ->
            when (status) {
                404 -> ContactProfileResult.Missing
                200 -> connection.inputStream.use { it.readBounded(128 * 1024) }
                    ?.let { parse(hash, it.toString(Charsets.UTF_8)) }
                    ?.let(ContactProfileResult::Matched) ?: ContactProfileResult.Unavailable
                else -> ContactProfileResult.Unavailable
            }
        } ?: ContactProfileResult.Unavailable
    }

    fun avatar(profile: GravatarContactProfile): ByteArray? {
        if (!profile.hasAvatar || !digestPattern.matches(profile.hash)) return null
        // Build the URL from the verified hash; never fetch arbitrary response URLs.
        return request("https://secure.gravatar.com/avatar/${profile.hash}?s=512&d=404", "image/*") { status, connection ->
            if (status != 200 || !connection.contentType.orEmpty().startsWith("image/")) null
            else connection.inputStream.use { it.readBounded(2 * 1024 * 1024) }
        }
    }

    internal fun parse(hash: String, response: String): GravatarContactProfile? {
        if (!digestPattern.matches(hash)) return null
        val data = runCatching { JSONObject(response) }.getOrNull() ?: return null
        if (data.optString("hash") != hash) return null
        fun value(key: String, limit: Int = 200) = (data.opt(key) as? String)?.trim()
            ?.takeIf { it.isNotEmpty() && it.none(Char::isISOControl) }?.take(limit)
        return GravatarContactProfile(
            hash = hash,
            name = value("display_name"),
            company = value("company"),
            role = value("job_title"),
            profileUrl = value("profile_url", 1024)?.takeIf { isProviderUrl(it, profileHosts) },
            hasAvatar = value("avatar_url", 1024)?.let { isProviderUrl(it, avatarHosts) } == true,
        )
    }

    private fun isProviderUrl(value: String, hosts: Set<String>): Boolean =
        runCatching {
            URI(value).let { it.scheme == "https" && it.host?.lowercase(Locale.ROOT) in hosts &&
                it.userInfo == null && it.port == -1 }
        }.getOrDefault(false)

    private fun <T> request(url: String, mime: String, read: (Int, HttpsURLConnection) -> T): T? =
        try {
            val connection = URI(url).toURL().openConnection() as HttpsURLConnection
            try {
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("Accept", mime)
                read(connection.responseCode, connection)
            } finally {
                connection.disconnect()
            }
        } catch (_: java.io.IOException) {
            null
        }

    private fun InputStream.readBounded(limit: Int): ByteArray? {
        val result = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = read(buffer)
            if (n < 0) return result.toByteArray()
            if (result.size() + n > limit) return null
            result.write(buffer, 0, n)
        }
    }
}
