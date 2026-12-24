package de.mm20.launcher2.network.tor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface TorGeoIpState {
    data object NotInstalled : TorGeoIpState
    data class Downloading(val step: String) : TorGeoIpState
    data class Installed(val sha256Short: String, val sizeBytes: Long) : TorGeoIpState
    data class Error(val message: String) : TorGeoIpState
}

/**
 * On-demand HTTPS downloader with SHA-256 integrity tracking for Tor GeoIP databases.
 * Keeps 4.7 MB compressed (~26.7 MB uncompressed) out of the base APK while letting users
 * install GeoIP tables on demand when needed for country-aware Tor routing.
 */
object TorGeoIpManager {
    private const val PREFS = "telos_tor_geoip"
    private const val KEY_V4_SHA = "geoip_sha256"
    private const val KEY_V6_SHA = "geoip6_sha256"
    private const val URL_V4 = "https://gitlab.torproject.org/tpo/core/tor/-/raw/main/src/config/geoip"
    private const val URL_V6 = "https://gitlab.torproject.org/tpo/core/tor/-/raw/main/src/config/geoip6"

    private val _state = MutableStateFlow<TorGeoIpState>(TorGeoIpState.NotInstalled)
    val state: StateFlow<TorGeoIpState> = _state.asStateFlow()

    private fun dir(context: Context): File = File(context.applicationContext.filesDir, "tor_geoip")
    private fun v4File(context: Context): File = File(dir(context), "geoip")
    private fun v6File(context: Context): File = File(dir(context), "geoip6")

    fun refresh(context: Context) {
        val app = context.applicationContext
        val f4 = v4File(app)
        val f6 = v6File(app)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val s4 = prefs.getString(KEY_V4_SHA, null)
        val s6 = prefs.getString(KEY_V6_SHA, null)
        if (f4.isFile && f4.length() > 1024 && f6.isFile && f6.length() > 1024 && s4 != null && s6 != null) {
            _state.value = TorGeoIpState.Installed(
                sha256Short = s4.take(12),
                sizeBytes = f4.length() + f6.length(),
            )
        } else {
            _state.value = TorGeoIpState.NotInstalled
        }
    }

    /** Returns `GeoIPFile`/`GeoIPv6File` torrc directives only when both files pass SHA-256 check. */
    fun torrcLines(context: Context): String {
        val app = context.applicationContext
        val f4 = v4File(app)
        val f6 = v6File(app)
        if (!f4.isFile || !f6.isFile) return ""
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expected4 = prefs.getString(KEY_V4_SHA, null) ?: return ""
        val expected6 = prefs.getString(KEY_V6_SHA, null) ?: return ""
        return runCatching {
            if (sha256(f4) == expected4 && sha256(f6) == expected6) {
                "GeoIPFile ${f4.absolutePath}\nGeoIPv6File ${f6.absolutePath}\n"
            } else {
                ""
            }
        }.getOrDefault("")
    }

    suspend fun download(context: Context): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val targetDir = dir(app).apply { mkdirs() }
        val f4 = v4File(app)
        val f6 = v6File(app)
        try {
            _state.value = TorGeoIpState.Downloading("geoip (IPv4)…")
            val hash4 = fetchAndHash(URL_V4, File(targetDir, "geoip.part"), f4)
            _state.value = TorGeoIpState.Downloading("geoip6 (IPv6)…")
            val hash6 = fetchAndHash(URL_V6, File(targetDir, "geoip6.part"), f6)
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_V4_SHA, hash4)
                .putString(KEY_V6_SHA, hash6)
                .apply()
            _state.value = TorGeoIpState.Installed(
                sha256Short = hash4.take(12),
                sizeBytes = f4.length() + f6.length(),
            )
            true
        } catch (e: Exception) {
            File(targetDir, "geoip.part").delete()
            File(targetDir, "geoip6.part").delete()
            _state.value = TorGeoIpState.Error(e.message ?: e.javaClass.simpleName)
            false
        }
    }

    fun remove(context: Context) {
        val app = context.applicationContext
        v4File(app).delete()
        v6File(app).delete()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_V4_SHA)
            .remove(KEY_V6_SHA)
            .apply()
        _state.value = TorGeoIpState.NotInstalled
    }

    private fun fetchAndHash(url: String, part: File, dest: File): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code" }
            val md = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            check(part.length() > 1024) { "Downloaded GeoIP file is empty" }
            if (dest.exists()) dest.delete()
            check(part.renameTo(dest)) { "Failed to commit GeoIP file" }
            return md.digest().joinToString("") { "%02x".format(it) }
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
