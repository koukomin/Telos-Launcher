package de.mm20.launcher2.comms.scrobble

import android.content.Context
import de.mm20.launcher2.comms.remote.SecretBox
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

data class ScrobbleTrack(
    val artist: String,
    val title: String,
    val album: String,
    val durationSeconds: Int,
    val timestampSeconds: Long = System.currentTimeMillis() / 1000,
    /** Name of the player that is reported to the service */
    val player: String = "Telos Music",
)

/** Saved logins of the scrobbling services. Passwords are never stored, only session keys and tokens (encrypted). */
data class ScrobbleConfig(
    val lastfmEnabled: Boolean = false,
    val lastfmKey: String = "",
    val lastfmSecret: String = "",
    val lastfmUser: String = "",
    val lastfmSession: String = "",
    val librefmEnabled: Boolean = false,
    val librefmUser: String = "",
    /** md5 of the password, which is what the Libre.fm protocol needs */
    val librefmPasswordHash: String = "",
    val listenbrainzEnabled: Boolean = false,
    val listenbrainzToken: String = "",
    val listenbrainzServer: String = "https://api.listenbrainz.org",
    /** Scrobble what Telos Music plays */
    val musicEnabled: Boolean = false,
    /** Scrobble Telos YouTube Music audio playback */
    val youtubeEnabled: Boolean = false,
    /** Scrobble the current track of Telos Radio */
    val radioEnabled: Boolean = false,
) {
    val any: Boolean get() = (lastfmEnabled && lastfmSession.isNotBlank()) ||
        (librefmEnabled && librefmPasswordHash.isNotBlank()) ||
        (listenbrainzEnabled && listenbrainzToken.isNotBlank())
}

object Scrobblers {
    private const val PREFS = "scrobble"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun queueStorage(context: Context) = ScrobbleQueueStorage(prefs(context), SecretBox::encrypt, SecretBox::decrypt)

    /** Read source switches without repeatedly decrypting credentials during a queue retry. */
    internal fun sourceEnabled(context: Context, source: ScrobbleSource, fallback: ScrobbleConfig): Boolean {
        val p = prefs(context)
        return when (source) {
            ScrobbleSource.Music -> if (p.contains("music_on")) p.getBoolean("music_on", false) else fallback.musicEnabled
            ScrobbleSource.YouTube -> if (p.contains("youtube_on")) p.getBoolean("youtube_on", false)
                else if (p.contains("music_on")) p.getBoolean("music_on", false) else fallback.youtubeEnabled
            ScrobbleSource.Radio -> p.getBoolean("radio_on", false)
        }
    }

    internal fun serviceEnabled(context: Context, service: String): Boolean {
        val p = prefs(context)
        return when (service) {
            "lastfm" -> p.getBoolean("lastfm_on", false) && !p.getString("lastfm_session", "").isNullOrBlank()
            "librefm" -> p.getBoolean("librefm_on", false) && !p.getString("librefm_hash", "").isNullOrBlank()
            "listenbrainz" -> p.getBoolean("lb_on", false) && !p.getString("lb_token", "").isNullOrBlank()
            else -> false
        }
    }

    fun load(context: Context): ScrobbleConfig {
        val p = prefs(context)
        fun secret(k: String) = SecretBox.decrypt(p.getString(k, "").orEmpty())
        val c = ScrobbleConfig(
            lastfmEnabled = p.getBoolean("lastfm_on", false),
            lastfmKey = p.getString("lastfm_key", "").orEmpty(),
            lastfmSecret = secret("lastfm_secret"),
            lastfmUser = p.getString("lastfm_user", "").orEmpty(),
            lastfmSession = secret("lastfm_session"),
            librefmEnabled = p.getBoolean("librefm_on", false),
            librefmUser = p.getString("librefm_user", "").orEmpty(),
            librefmPasswordHash = secret("librefm_hash"),
            listenbrainzEnabled = p.getBoolean("lb_on", false),
            listenbrainzToken = secret("lb_token"),
            listenbrainzServer = p.getString("lb_server", "https://api.listenbrainz.org").orEmpty(),
            radioEnabled = p.getBoolean("radio_on", false),
        )
        // versions before the music switch scrobbled whenever a service was switched on
        val musicOn = if (p.contains("music_on")) p.getBoolean("music_on", false) else c.any
        val youtubeOn = if (p.contains("youtube_on")) p.getBoolean("youtube_on", false) else musicOn
        return c.copy(musicEnabled = musicOn, youtubeEnabled = youtubeOn)
    }

    fun save(context: Context, c: ScrobbleConfig) {
        prefs(context).edit()
            .putBoolean("lastfm_on", c.lastfmEnabled)
            .putString("lastfm_key", c.lastfmKey.trim())
            .putString("lastfm_secret", SecretBox.encrypt(c.lastfmSecret.trim()))
            .putString("lastfm_user", c.lastfmUser.trim())
            .putString("lastfm_session", SecretBox.encrypt(c.lastfmSession))
            .putBoolean("librefm_on", c.librefmEnabled)
            .putString("librefm_user", c.librefmUser.trim())
            .putString("librefm_hash", SecretBox.encrypt(c.librefmPasswordHash))
            .putBoolean("music_on", c.musicEnabled)
            .putBoolean("youtube_on", c.youtubeEnabled)
            .putBoolean("radio_on", c.radioEnabled)
            .putBoolean("lb_on", c.listenbrainzEnabled)
            .putString("lb_token", SecretBox.encrypt(c.listenbrainzToken.trim()))
            .putString("lb_server", c.listenbrainzServer.trim().trimEnd('/').ifBlank { "https://api.listenbrainz.org" })
            .apply()
    }

    // ---- offline queue: scrobbles that could not be sent yet ----

    @Synchronized
    fun enqueue(context: Context, service: String, t: ScrobbleTrack) {
        val q = queue(context)
        q.put(JSONObject().put("id", UUID.randomUUID().toString()).put("s", service).put("a", t.artist).put("t", t.title).put("b", t.album).put("l", t.durationSeconds).put("ts", t.timestampSeconds).put("p", t.player))
        while (q.length() > 500) q.remove(0)
        setQueue(context, q)
    }

    @Synchronized
    fun queue(context: Context): JSONArray = queueStorage(context).read()

    @Synchronized
    fun hasUnavailableQueue(context: Context): Boolean = queueStorage(context).hasUnavailableEntries()

    @Synchronized
    fun clearQueue(context: Context) {
        queueStorage(context).clear()
    }

    internal data class QueueSnapshot(val entries: JSONArray, val generation: Long)

    /** Older queue entries gain stable identities before network work starts. */
    @Synchronized
    internal fun snapshotForFlush(context: Context): QueueSnapshot {
        val entries = queue(context)
        var changed = false
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            if (entry.optString("id").isBlank()) {
                entry.put("id", UUID.randomUUID().toString())
                changed = true
            }
        }
        if (changed) setQueue(context, entries)
        return QueueSnapshot(entries, prefs(context).getLong("queue_generation", 0L))
    }

    @Synchronized
    internal fun isQueueGeneration(context: Context, generation: Long): Boolean =
        prefs(context).getLong("queue_generation", 0L) == generation

    /** Remove only delivered identities from the current queue, preserving concurrent changes. */
    @Synchronized
    internal fun acknowledge(context: Context, delivered: Set<String>) {
        if (delivered.isEmpty()) return
        val current = queue(context)
        val remaining = JSONArray()
        for (i in 0 until current.length()) {
            val item = current.opt(i)
            val id = (item as? JSONObject)?.optString("id")
            if (id !in delivered) remaining.put(item)
        }
        setQueue(context, remaining)
    }

    @Synchronized
    fun setQueue(context: Context, q: JSONArray) {
        queueStorage(context).write(q)
    }

    // ---- shared helpers ----

    fun md5Public(s: String): String = md5(s)

    internal fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /**
     * A server the user typed in must use https. Plain http is only accepted for a server in the own
     * network (localhost, *.local, private addresses), e.g. a self-hosted ListenBrainz.
     */
    fun isAllowedServer(url: String): Boolean {
        val u = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val host = u.host?.lowercase() ?: return false
        return when (u.scheme?.lowercase()) {
            "https" -> true
            "http" -> host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") ||
                Regex("""^(10\.|127\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)\d+\.\d+\.?\d*$""").matches(host) ||
                host == "::1" || host == "[::1]"
            else -> false
        }
    }

    internal fun post(url: String, form: String, headers: Map<String, String> = emptyMap(), json: Boolean = false): String {
        val c = URL(url).openConnection() as HttpURLConnection
        // a redirect could send the login to another host
        c.instanceFollowRedirects = false
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "Telos Music/1.0 (https://github.com/koukomin/Telos-Launcher)")
        c.setRequestProperty("Content-Type", if (json) "application/json" else "application/x-www-form-urlencoded")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            c.outputStream.use { it.write(form.toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("HTTP $code ${text.take(120)}")
            return text
        } finally {
            c.disconnect()
        }
    }

    internal fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "Telos Music/1.0 (https://github.com/koukomin/Telos-Launcher)")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}

/** Last.fm web service 2.0. Needs an API key and secret, which the user creates for free at last.fm/api. */
class LastFm(private val key: String, private val secret: String, private val session: String) {
    private val base = "https://ws.audioscrobbler.com/2.0/"

    private fun signed(params: Map<String, String>): String {
        val all = params + ("api_key" to key)
        val signature = Scrobblers.md5(all.toSortedMap().entries.joinToString("") { it.key + it.value } + secret)
        return (all + ("api_sig" to signature) + ("format" to "json"))
            .entries.joinToString("&") { it.key + "=" + Scrobblers.enc(it.value) }
    }

    fun nowPlaying(t: ScrobbleTrack) {
        val p = mutableMapOf("method" to "track.updateNowPlaying", "artist" to t.artist, "track" to t.title, "sk" to session)
        if (t.album.isNotBlank()) p["album"] = t.album
        if (t.durationSeconds > 0) p["duration"] = t.durationSeconds.toString()
        Scrobblers.post(base, signed(p))
    }

    fun scrobble(t: ScrobbleTrack) {
        val p = mutableMapOf(
            "method" to "track.scrobble", "artist" to t.artist, "track" to t.title,
            "timestamp" to t.timestampSeconds.toString(), "sk" to session,
        )
        if (t.album.isNotBlank()) p["album"] = t.album
        if (t.durationSeconds > 0) p["duration"] = t.durationSeconds.toString()
        Scrobblers.post(base, signed(p))
    }

    companion object {
        /** The callback address the user enters in their Last.fm API account. */
        const val CALLBACK_URI = "telos-lastfm://callback"
        private const val PENDING_MS = 10 * 60 * 1000L

        sealed class WebResult {
            object Connected : WebResult()
            object NotPending : WebResult()
            object Expired : WebResult()
            object Failed : WebResult()
        }

        /**
         * Marks a web login as pending (encrypted, valid for 10 minutes, single use) and returns the
         * address to open in the browser. Last.fm has no state parameter, so this marker is the only
         * protection: a callback is ignored unless the user started a sign in a moment ago. It cannot
         * tell the right callback from a forged one inside that window.
         */
        fun beginWebLogin(context: Context, key: String): String {
            val bytes = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
            val marker = bytes.joinToString("") { "%02x".format(it) }
            context.getSharedPreferences("scrobble", Context.MODE_PRIVATE).edit()
                .putString("lf_pending", SecretBox.encrypt(marker))
                .putLong("lf_pending_until", System.currentTimeMillis() + PENDING_MS)
                .apply()
            return "https://www.last.fm/api/auth/?api_key=" + Scrobblers.enc(key.trim()) +
                "&cb=" + Scrobblers.enc(CALLBACK_URI)
        }

        /** Handles the redirect from last.fm. Blocking: call it off the main thread. */
        fun finishWebLogin(context: Context, token: String?): WebResult {
            val p = context.getSharedPreferences("scrobble", Context.MODE_PRIVATE)
            val pending = SecretBox.decrypt(p.getString("lf_pending", "").orEmpty())
            val until = p.getLong("lf_pending_until", 0)
            if (pending.isBlank()) return WebResult.NotPending
            // single use, whatever the callback contains
            p.edit().remove("lf_pending").remove("lf_pending_until").apply()
            if (System.currentTimeMillis() > until) return WebResult.Expired
            if (token.isNullOrBlank() || token.length > 128) return WebResult.Failed
            val c = Scrobblers.load(context)
            if (c.lastfmKey.isBlank() || c.lastfmSecret.isBlank()) return WebResult.Failed
            return runCatching {
                val all = mapOf("method" to "auth.getSession", "token" to token, "api_key" to c.lastfmKey)
                val sig = Scrobblers.md5(all.toSortedMap().entries.joinToString("") { it.key + it.value } + c.lastfmSecret)
                val body = (all + ("api_sig" to sig) + ("format" to "json"))
                    .entries.joinToString("&") { it.key + "=" + Scrobblers.enc(it.value) }
                val session = JSONObject(Scrobblers.post("https://ws.audioscrobbler.com/2.0/", body)).optJSONObject("session")
                val sk = session?.optString("key").orEmpty()
                if (sk.isBlank()) return@runCatching WebResult.Failed
                Scrobblers.save(
                    context,
                    Scrobblers.load(context).copy(lastfmSession = sk, lastfmUser = session?.optString("name").orEmpty(), lastfmEnabled = true),
                )
                WebResult.Connected
            }.getOrDefault(WebResult.Failed)
        }

        /** Returns the session key for a user name and password */
        fun login(key: String, secret: String, user: String, password: String): String {
            val params = mapOf("method" to "auth.getMobileSession", "username" to user, "password" to password)
            val all = params + ("api_key" to key)
            val sig = Scrobblers.md5(all.toSortedMap().entries.joinToString("") { it.key + it.value } + secret)
            val body = (all + ("api_sig" to sig) + ("format" to "json"))
                .entries.joinToString("&") { it.key + "=" + Scrobblers.enc(it.value) }
            val answer = JSONObject(Scrobblers.post("https://ws.audioscrobbler.com/2.0/", body))
            answer.optJSONObject("session")?.optString("key")?.takeIf { it.isNotBlank() }?.let { return it }
            throw IllegalStateException(answer.optString("message").takeIf { it.isNotBlank() })
        }
    }
}

/** Libre.fm (and other GNU FM servers) with the Audioscrobbler 1.2 protocol. */
class LibreFm(private val user: String, private val passwordHash: String) {
    private var sessionId = ""
    private var nowPlayingUrl = ""
    private var submitUrl = ""

    /** Checks the login; throws with the reason when it is refused */
    fun login() {
        sessionId = ""
        handshake()
    }

    private fun handshake() {
        if (sessionId.isNotEmpty()) return
        val ts = System.currentTimeMillis() / 1000
        val token = Scrobblers.md5(passwordHash + ts)
        val answer = Scrobblers.get(
            "https://turtle.libre.fm/?hs=true&p=1.2&c=tst&v=1.0&u=${Scrobblers.enc(user)}&t=$ts&a=$token"
        ).lines()
        if (answer.firstOrNull()?.trim() != "OK" || answer.size < 4) throw IllegalStateException(answer.firstOrNull().orEmpty().takeIf { it.isNotBlank() })
        val np = answer[2].trim()
        val sub = answer[3].trim()
        // the addresses come from the server's answer: only libre.fm itself
        if (!isLibreFmUrl(np) || !isLibreFmUrl(sub)) throw IllegalStateException(null as String?)
        sessionId = answer[1].trim()
        nowPlayingUrl = np
        submitUrl = sub
    }

    private fun isLibreFmUrl(url: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val host = u.host?.lowercase() ?: return false
        return u.scheme?.lowercase() in setOf("http", "https") && (host == "libre.fm" || host.endsWith(".libre.fm"))
    }

    private fun check(answer: String) {
        if (!answer.trim().startsWith("OK")) {
            sessionId = "" // session expired: log in again next time
            throw IllegalStateException(answer.trim().takeIf { it.isNotBlank() })
        }
    }

    fun nowPlaying(t: ScrobbleTrack) {
        handshake()
        check(
            Scrobblers.post(
                nowPlayingUrl,
                "s=$sessionId&a=${Scrobblers.enc(t.artist)}&t=${Scrobblers.enc(t.title)}&b=${Scrobblers.enc(t.album)}&l=${if (t.durationSeconds > 0) t.durationSeconds else ""}&n=&m="
            )
        )
    }

    fun scrobble(t: ScrobbleTrack) {
        handshake()
        check(
            Scrobblers.post(
                submitUrl,
                "s=$sessionId&a[0]=${Scrobblers.enc(t.artist)}&t[0]=${Scrobblers.enc(t.title)}&i[0]=${t.timestampSeconds}" +
                    "&o[0]=${if (t.durationSeconds > 0) "P" else "R"}&r[0]=&l[0]=${if (t.durationSeconds > 0) t.durationSeconds else ""}&b[0]=${Scrobblers.enc(t.album)}&n[0]=&m[0]="
            )
        )
    }
}

/** ListenBrainz (or a compatible server) with a user token from listenbrainz.org/profile. */
class ListenBrainz(private val token: String, private val server: String) {
    private fun payload(type: String, t: ScrobbleTrack): String {
        val meta = JSONObject()
            .put("artist_name", t.artist).put("track_name", t.title)
            .apply { if (t.album.isNotBlank()) put("release_name", t.album) }
            .put("additional_info", JSONObject().put("media_player", t.player).apply { if (t.durationSeconds > 0) put("duration", t.durationSeconds) })
        val listen = JSONObject().put("track_metadata", meta)
        if (type == "single") listen.put("listened_at", t.timestampSeconds)
        return JSONObject().put("listen_type", type).put("payload", JSONArray().put(listen)).toString()
    }

    private fun send(type: String, t: ScrobbleTrack) {
        if (!Scrobblers.isAllowedServer(server)) error("https")
        Scrobblers.post("$server/1/submit-listens", payload(type, t), mapOf("Authorization" to "Token $token"), json = true)
    }

    /** Checks the token and returns the user name it belongs to */
    fun validate(): String {
        if (!Scrobblers.isAllowedServer(server)) error("https")
        val answer = JSONObject(Scrobblers.get("$server/1/validate-token", mapOf("Authorization" to "Token $token")))
        if (!answer.optBoolean("valid")) throw IllegalStateException(answer.optString("message").takeIf { it.isNotBlank() })
        return answer.optString("user_name")
    }

    fun nowPlaying(t: ScrobbleTrack) = send("playing_now", t)
    fun scrobble(t: ScrobbleTrack) = send("single", t)
}
