package de.mm20.launcher2.ui.sync

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONObject

val gallery = linkedMapOf(
    "Popular cloud" to linkedMapOf("drive" to "Google Drive", "mega" to "MEGA", "onedrive" to "OneDrive",
        "dropbox" to "Dropbox", "box" to "Box", "gcs" to "Google Cloud Storage", "azureblob" to "Azure Blob",
        "protondrive" to "Proton Drive", "pcloud" to "pCloud"),
    "Self-hosted & privacy" to linkedMapOf("internxt" to "Internxt", "webdav" to "Nextcloud / WebDAV",
        "sftp" to "SFTP / SSH", "smb" to "SMB / NAS (Synology, QNAP)", "ftp" to "FTPS", "s3" to "S3", "b2" to "Backblaze B2"),
    "Special" to linkedMapOf("crypt" to "Encrypted vault", "local" to "Local folder"),
)
val oauthProviders = setOf("drive", "dropbox", "onedrive", "pcloud", "box", "gcs")
val s3Presets = linkedMapOf("Cloudflare R2" to "Cloudflare", "Wasabi" to "Wasabi", "MinIO" to "Minio", "Storj" to "Storj")
data class ProviderField(val key: String, val label: Int, val secret: Boolean = false, val required: Boolean = false)
fun providerFields(type: String): List<ProviderField> {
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

fun providerOptions(fields: List<ProviderField>, values: Map<String, String>, extra: String, type: String = ""): String {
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
fun providerMark(type: String) = when (type) {
    "internxt" -> "I⁕"
    "crypt" -> "◈"
    "local" -> "▤"
    "drive" -> "△"
    "onedrive" -> "☁"
    "dropbox" -> "❖"
    else -> type.take(2).uppercase()
}

class RemoteTools(private val context: Context) {
    private val binary: String
        get() = AndroidCli.resolveBinaryPath(context)
    fun obscure(value: String): String {
        require(value.isNotEmpty() && '\n' !in value && '\r' !in value)
        val result = runBounded(listOf(binary, "obscure", "-"), stdin = value).trim()
        check(result.isNotBlank())
        return result
    }
    fun backends(): Map<String, String> {
        return runBounded(listOf(binary, "help", "backends")).lineSequence().mapNotNull {
            val match = Regex("^\\s*([a-z0-9_-]+)\\s{2,}(.+)$").matchEntire(it) ?: return@mapNotNull null
            match.groupValues[1] to match.groupValues[2]
        }.toMap()
    }

    /**
     * Runs a short rclone command with a hard timeout, a capped stdout and a
     * drained stderr. Previously stderr was never read (a chatty/failing
     * rclone filled the pipe and deadlocked the saving thread forever) and
     * there was no timeout at all. Same deadline pattern as [authorize].
     */
    private fun runBounded(command: List<String>, stdin: String? = null): String =
        runShortCommand(command, stdin)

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

/** Reads at most [maxBytes] of UTF-8 text; throws instead of buffering unbounded output. */
internal fun readBoundedText(input: java.io.InputStream, maxBytes: Int): String {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        if (out.size() + n > maxBytes) throw IllegalStateException("rclone output too large")
        out.write(buf, 0, n)
    }
    return out.toString(Charsets.UTF_8)
}

/** The deadline covers both pipes and stdin, not just waitFor. A command that
 * exits while a descendant retains a pipe must not return partial output. */
internal fun runShortCommand(
    command: List<String>,
    stdin: String? = null,
    timeoutMillis: Long = 15_000,
    maxOutputBytes: Int = 1024 * 1024,
): String {
    require(timeoutMillis > 0 && maxOutputBytes >= 0)
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
    fun remainingNanos(): Long = (deadline - System.nanoTime()).coerceAtLeast(0L)
    val process = ProcessBuilder(command).start()
    fun <T> worker(block: () -> T): java.util.concurrent.FutureTask<T> =
        java.util.concurrent.FutureTask<T> { block() }.also { task ->
            Thread(task).apply { isDaemon = true; start() }
        }
    val stdout = worker { process.inputStream.use { readBoundedText(it, maxOutputBytes) } }
    val stderr = worker {
        process.errorStream.use { stream ->
            val buffer = ByteArray(8192)
            while (stream.read(buffer) >= 0) { /* discard without logging credentials */ }
        }
    }
    val input = worker {
        process.outputStream.bufferedWriter().use { writer -> stdin?.let(writer::write) }
    }
    try {
        if (!process.waitFor(remainingNanos(), TimeUnit.NANOSECONDS)) {
            throw java.util.concurrent.TimeoutException()
        }
        input.get(remainingNanos(), TimeUnit.NANOSECONDS)
        val result = stdout.get(remainingNanos(), TimeUnit.NANOSECONDS)
        stderr.get(remainingNanos(), TimeUnit.NANOSECONDS)
        check(process.exitValue() == 0) { "rclone command failed" }
        return result
    } catch (e: java.util.concurrent.TimeoutException) {
        throw IllegalStateException("rclone command timed out")
    } catch (e: java.util.concurrent.ExecutionException) {
        // Do not surface potentially sensitive subprocess output/errors.
        throw IllegalStateException("rclone command I/O failed")
    } finally {
        if (process.isAlive) process.destroyForcibly()
        input.cancel(true)
        stdout.cancel(true)
        stderr.cancel(true)
    }
}
