package de.mm20.launcher2.ui.media.docs
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import java.io.InputStream
import android.os.Process
import android.net.Uri
import android.widget.Toast
import org.json.JSONObject

/**
 * Google Drive shortcut files (.gdoc, .gsheet, ...) are tiny JSON files that only point to an online document.
 * Telos reads the pointer and hands the address to the Google app or the browser. Nothing is fetched here.
 */
object GoogleShortcuts {
    private const val MAX_BYTES = 64 * 1024
    private val allowedHosts = setOf("docs.google.com", "drive.google.com", "sites.google.com", "forms.gle")
    private val idPattern = Regex("[A-Za-z0-9_-]{10,200}")

    val extensions = setOf("gdoc", "gsheet", "gslides", "gdraw", "gform", "gsite")

    fun isShortcut(name: String) = DocumentTypes.ext(name) in extensions

    /** The extension for a mime type such as application/vnd.google-apps.document, or null */
    fun extFor(mime: String?): String? = when (mime?.lowercase()) {
        "application/vnd.google-apps.document" -> "gdoc"
        "application/vnd.google-apps.spreadsheet" -> "gsheet"
        "application/vnd.google-apps.presentation" -> "gslides"
        "application/vnd.google-apps.drawing" -> "gdraw"
        "application/vnd.google-apps.form" -> "gform"
        "application/vnd.google-apps.site" -> "gsite"
        else -> null
    }

    private fun pathFor(ext: String): String? = when (ext) {
        "gdoc" -> "document/d/%s/edit"
        "gsheet" -> "spreadsheets/d/%s/edit"
        "gslides" -> "presentation/d/%s/edit"
        "gdraw" -> "drawings/d/%s/edit"
        "gform" -> "forms/d/%s/viewform"
        else -> null
    }

    private fun allowed(url: String): Boolean = runCatching {
        val u = Uri.parse(url)
        u.scheme == "https" && u.host?.lowercase() in allowedHosts
    }.getOrDefault(false)

    /** The address the shortcut points to, or null when the content is not a usable shortcut */
    fun resolve(json: String, ext: String): Uri? = runCatching {
        val o = JSONObject(json)
        val url = o.optString("url").trim()
        if (url.isNotEmpty() && allowed(url)) return@runCatching Uri.parse(url)
        val raw = o.optString("doc_id").ifBlank { o.optString("resource_id") }.trim()
        // resource ids look like "document:1AbC..."
        val id = raw.substringAfterLast(':')
        val template = pathFor(ext) ?: return@runCatching null
        if (!idPattern.matches(id)) return@runCatching null
        Uri.parse("https://docs.google.com/" + template.format(id))
    }.getOrNull()

    /** Reads a caller-granted shortcut, using only the verified provider's own handle. */
    fun open(context: Context, uri: Uri, ext: String): Boolean {
        val authority = externalShortcutAuthority(context, uri) ?: return showFailure(context)
        val bytes = runCatching {
            // Pin the operation to the verified authority rather than resolving an
            // arbitrary Intent URI through the app's general-purpose resolver.
            // The caller must have explicitly delegated read access to this URI.
            context.contentResolver.acquireUnstableContentProviderClient(authority)?.use { provider ->
                provider.openAssetFile(uri, "r")?.use { descriptor ->
                    descriptor.createInputStream().use(::readShortcut)
                }
            }
        }.getOrNull()
        return openShortcutBytes(context, bytes, ext)
    }

    internal fun isExternalShortcutUri(context: Context, uri: Uri): Boolean =
        externalShortcutAuthority(context, uri) != null

    private fun externalShortcutAuthority(context: Context, uri: Uri): String? {
        // Never allow file URIs, user-qualified or encoded authorities, or access
        // to our own privileged providers from an exported activity.
        val authority = uri.authority ?: return null
        if (uri.scheme != "content" || !uri.isHierarchical ||
            uri.encodedAuthority != authority || !authority.matches(Regex("[A-Za-z0-9._-]+")) ||
            authority == "${context.packageName}.fileprovider"
        ) return null
        val provider = context.packageManager.resolveContentProvider(authority, 0) ?: return null
        val granted = context.checkUriPermission(
            uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED
        return authority.takeIf {
            isExternalShortcutProvider(provider, context.packageName, Process.myUid(), granted)
        }
    }

    internal fun isExternalShortcutProvider(
        provider: ProviderInfo,
        ownPackage: String,
        ownUid: Int,
        grantedRead: Boolean,
    ): Boolean = grantedRead &&
        provider.applicationInfo?.uid?.let { it != ownUid } == true &&
        provider.packageName != ownPackage

    /**
     * Only for a file selected by the user inside Telos (Files or Viewer), not
     * an Intent extra accepted by an exported Activity.
     */
    fun openSelectedShortcut(context: Context, uri: Uri, ext: String): Boolean {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use(::readShortcut)
        }.getOrNull()
        return openShortcutBytes(context, bytes, ext)
    }

    private fun readShortcut(input: InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() <= MAX_BYTES) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return if (out.size() > MAX_BYTES) null else out.toByteArray()
    }

    private fun openShortcutBytes(context: Context, bytes: ByteArray?, ext: String): Boolean {
        val target = runCatching { bytes?.let { resolve(decodeDocumentText(it), ext) } }.getOrNull()
        val started = target != null && runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        return if (started) true else showFailure(context)
    }

    private fun showFailure(context: Context): Boolean {
        Toast.makeText(context, context.getString(I18nR.string.au22_files_gshortcut_failed), Toast.LENGTH_LONG).show()
        return false
    }
}
