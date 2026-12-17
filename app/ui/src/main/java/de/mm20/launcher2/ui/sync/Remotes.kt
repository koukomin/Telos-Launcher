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
        "dropbox" to "Dropbox", "box" to "Box", "gcs" to "Google Cloud Storage", "azureblob" to "Azure Blob",
        "protondrive" to "Proton Drive", "pcloud" to "pCloud"),
    "Self-hosted & privacy" to linkedMapOf("internxt" to "Internxt", "webdav" to "Nextcloud / WebDAV",
        "sftp" to "SFTP / SSH", "smb" to "SMB / NAS (Synology, QNAP)", "ftp" to "FTPS", "s3" to "S3", "b2" to "Backblaze B2"),
    "Special" to linkedMapOf("crypt" to "Encrypted vault", "local" to "Local folder"),
)
internal val oauthProviders = setOf("drive", "dropbox", "onedrive", "pcloud", "box", "gcs")
internal val s3Presets = linkedMapOf("Cloudflare R2" to "Cloudflare", "Wasabi" to "Wasabi", "MinIO" to "Minio", "Storj" to "Storj")
internal data class ProviderField(val key: String, val label: Int, val secret: Boolean = false, val required: Boolean = false)
internal fun providerFields(type: String): List<ProviderField> {
    val user = ProviderField("user", de.mm20.launcher2.i18n.R.string.hc_user, required = true)
    val password = ProviderField("pass", de.mm20.launcher2.i18n.R.string.hc_password, secret = true, required = true)
    val host = ProviderField("host", de.mm20.launcher2.i18n.R.string.desktop_sandbox_tier_host, required = true)
    return when (type) {
        "internxt" -> listOf(ProviderField("email", de.mm20.launcher2.i18n.R.string.ermis_email, required = true), password)
        "mega" -> listOf(user, password)
        "protondrive" -> listOf(ProviderField("username", de.mm20.launcher2.i18n.R.string.keepass_entry_username, required = true),
            ProviderField("password", de.mm20.launcher2.i18n.R.string.hc_password, secret = true, required = true))
        "webdav" -> listOf(ProviderField("url", de.mm20.launcher2.i18n.R.string.hc_server, required = true), user.copy(required = false), password.copy(required = false))
        "sftp", "smb", "ftp" -> listOf(host, user.copy(required = type == "ftp"), password.copy(required = type == "ftp"),
            ProviderField("port", de.mm20.launcher2.i18n.R.string.dl_proxy_port)) + when (type) {
                "sftp" -> listOf(ProviderField("host_keys", de.mm20.launcher2.i18n.R.string.hc_server))
                "smb" -> listOf(ProviderField("domain", de.mm20.launcher2.i18n.R.string.hc_server))
                else -> emptyList()
            }
        "azureblob" -> listOf(ProviderField("account", de.mm20.launcher2.i18n.R.string.hc_account, required = true),
            ProviderField("key", de.mm20.launcher2.i18n.R.string.hc_password, secret = true, required = true))
        "b2" -> listOf(ProviderField("account", de.mm20.launcher2.i18n.R.string.hc_account, required = true),
            ProviderField("key", de.mm20.launcher2.i18n.R.string.hc_password, secret = true, required = true))
        "s3" -> listOf(ProviderField("provider", de.mm20.launcher2.i18n.R.string.net_dns_detail_provider, required = true),
            ProviderField("access_key_id", de.mm20.launcher2.i18n.R.string.hc_account),
            ProviderField("secret_access_key", de.mm20.launcher2.i18n.R.string.hc_password, secret = true),
            ProviderField("endpoint", de.mm20.launcher2.i18n.R.string.hc_server),
            ProviderField("region", de.mm20.launcher2.i18n.R.string.hc_settings))
        "crypt" -> listOf(ProviderField("remote", de.mm20.launcher2.i18n.R.string.au_files_kind_folder, required = true),
            ProviderField("password", de.mm20.launcher2.i18n.R.string.hc_password, secret = true, required = true))
        else -> emptyList()
    }
}

internal fun providerOptions(fields: List<ProviderField>, values: Map<String, String>, extra: String, type: String = ""): String {
    val lines = fields.mapNotNull { field ->
        val value = values[field.key].orEmpty()
        require(!field.required || value.isNotBlank())
        require('\n' !in value && '\r' !in value)
        if (field.key == "port" && value.isNotBlank()) require(value.toIntOrNull()?.let { it in 1..65535 } == true)
        if (field.key in setOf("url", "endpoint") && value.isNotBlank()) require(value.startsWith("https://"))
        if (value.isBlank()) null else "${field.key}=$value"
    }
    if (fields.any { it.key == "provider" } && values["provider"] in setOf("Cloudflare", "Minio")) {
        require(!values["endpoint"].isNullOrBlank())
    }
    val reserved = fields.map { it.key }.toSet()
    require(extra.lineSequence().filter(String::isNotBlank).none { it.substringBefore('=').trim().lowercase() in reserved })
    if (type == "ftp") {
        val restricted = setOf("explicit_tls", "tls", "no_check_certificate", "allow_insecure_tls_ciphers", "disable_tls13")
        require(extra.lineSequence().filter(String::isNotBlank).none { it.substringBefore('=').trim().lowercase() in restricted })
    }
    return (lines + (if (type == "ftp") listOf("explicit_tls=true") else emptyList()) +
        extra.lineSequence().filter(String::isNotBlank)).joinToString("\n")
}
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
            token ?: throw SyncProblem(SyncFailure.GENERIC)
        } finally {
            deadline.cancel()
            stop.cancel()
            p.destroy()
            if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
        }
    }
}
