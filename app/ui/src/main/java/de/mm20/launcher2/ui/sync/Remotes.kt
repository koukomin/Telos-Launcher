package de.mm20.launcher2.ui.sync

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONObject

internal val gallery = linkedMapOf(
    "Popular cloud" to linkedMapOf("drive" to "Google Drive", "mega" to "MEGA", "onedrive" to "OneDrive",
        "dropbox" to "Dropbox", "protondrive" to "Proton Drive", "pcloud" to "pCloud"),
    "Self-hosted & privacy" to linkedMapOf("internxt" to "Internxt", "webdav" to "Nextcloud / WebDAV",
        "sftp" to "SFTP / SSH", "smb" to "SMB / NAS", "s3" to "S3", "b2" to "Backblaze B2"),
    "Special" to linkedMapOf("crypt" to "Encrypted vault", "local" to "Local folder"),
)
internal val oauthProviders = setOf("drive", "dropbox", "onedrive", "pcloud")
internal fun providerMark(type: String) = when (type) {
    "internxt" -> "I⁕"
    "crypt" -> "◈"
    "local" -> "▤"
    "drive" -> "△"
    "onedrive" -> "☁"
    "dropbox" -> "❖"
    else -> type.take(2).uppercase()
}

internal class RemoteTools(private val context: Context) {
    private val binary = File(context.applicationInfo.nativeLibraryDir, "librclone.so").path
    fun obscure(value: String): String {
        require(value.isNotEmpty() && '\n' !in value && '\r' !in value)
        val p = ProcessBuilder(binary, "obscure", "-").start()
        try {
            p.outputStream.bufferedWriter().use { it.write(value) }
            val result = p.inputStream.bufferedReader().readText().trim()
            check(p.waitFor() == 0 && result.isNotBlank())
            return result
        } finally { p.destroy() }
    }
    fun backends(): Map<String, String> {
        val p = ProcessBuilder(binary, "help", "backends").start()
        return try {
            p.inputStream.bufferedReader().readLines().mapNotNull {
                val match = Regex("^\\s*([a-z0-9_-]+)\\s{2,}(.+)$").matchEntire(it) ?: return@mapNotNull null
                match.groupValues[1] to match.groupValues[2]
            }.toMap()
        } finally { p.destroy() }
    }
    // Only explicit interactive authorization may bind rclone's short-lived loopback callback.
    suspend fun authorize(type: String): String = withContext(Dispatchers.IO) {
        require(type in oauthProviders)
        val p = ProcessBuilder(binary, "authorize", type, "--auth-no-open-browser").redirectErrorStream(true).start()
        val deadline = launch { delay(180000); p.destroy() }
        val stop = launch { try { awaitCancellation() } finally { p.destroy() } }
        try {
            val reader = p.inputStream.bufferedReader()
            var token: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                val url = Regex("http://127[.]0[.]0[.]1:[0-9]+/auth\\?[^\\s]+").find(line)?.value
                if (url != null) withContext(Dispatchers.Main) {
                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
                }
                if (line.startsWith('{') && JSONObject(line).has("access_token")) {
                    token = line
                    break
                }
            }
            requireNotNull(token)
        } finally {
            deadline.cancel()
            stop.cancel()
            p.destroy()
            if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
        }
    }
}
