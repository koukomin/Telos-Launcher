package de.mm20.launcher2.ui.comms

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.FileProvider
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import java.io.File

/**
 * Opens Telos Messages for a text link (sms:, smsto:, mms:, mmsto:) or when something is shared to
 * Telos Messages: a text, pictures, videos. It is the entry the system and other apps know the
 * messages app by (also required of a default SMS app); the screen itself lives in the Comms dashboard.
 */
class ComposeSmsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // sms:+3069...,+3069...?body=... — decode and normalize group recipients to the
        // comma-space form the conversation list uses, instead of one invalid "number".
        val number = intent.data?.schemeSpecificPart?.substringBefore('?')
            ?.let { runCatching { Uri.decode(it) }.getOrDefault(it) }
            ?.split(',', ';')?.map { it.trim() }?.filter { it.isNotBlank() }
            ?.joinToString(", ").orEmpty()
        val query = intent.data?.let { runCatching { Uri.parse("x://x?" + it.schemeSpecificPart.substringAfter('?', "")) }.getOrNull() }
        val body = intent.getStringExtra("sms_body")
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: query?.getQueryParameter("body")
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: ""
        // Copying shared files (up to 25 MB each) must not block the main thread.
        Thread {
            val shared = copyShared()
            runOnUiThread { if (!isFinishing && !isDestroyed) forward(number, body, shared) }
        }.start()
    }

    private fun forward(number: String, body: String, shared: List<Uri>) {
        val forward = Intent().setClassName(packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
            .putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_COMMS)
            .putExtra(SettingsDeepLinkContract.EXTRA_COMMS_TAB, "messages")
            .putExtra(SettingsDeepLinkContract.EXTRA_DIAL_NUMBER, number)
            .putExtra(SettingsDeepLinkContract.EXTRA_SMS_BODY, body)
            .putStringArrayListExtra(SettingsDeepLinkContract.EXTRA_SMS_ATTACHMENTS, ArrayList(shared.map { it.toString() }))
        // a shared picture has to stay readable for the messages screen
        shared.firstOrNull()?.let { first ->
            forward.clipData = ClipData.newRawUri("shared", first).also { clip -> shared.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
            forward.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(forward)
        finish()
    }

    /** The shared files are copied into Telos' own cache: what was shared may be gone or unreadable later */
    private fun copyShared(): List<Uri> {
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(streamExtra())
            Intent.ACTION_SEND_MULTIPLE -> streamsExtra()
            else -> emptyList()
        }
        val dir = File(cacheDir, "shared_attachments").apply { mkdirs() }
        // earlier copies are not needed any more
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 60 * 60_000 }?.forEach { it.delete() }
        return uris.take(10).mapIndexedNotNull { i, uri ->
            var file: File? = null
            runCatching {
                val target = File(dir, "${System.currentTimeMillis()}_$i").also { file = it }
                val input = contentResolver.openInputStream(uri) ?: return@runCatching null
                input.use { stream ->
                    target.outputStream().use { output ->
                        // Enforce the cap while copying, not after a huge file is already written.
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > 25L * 1024 * 1024) return@runCatching null
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (target.length() == 0L) return@runCatching null
                // keep the type: it is derived from the original (sanitized extension only)
                val extension = contentResolver.getType(uri)?.substringAfter('/')
                    ?.filter { it.isLetterOrDigit() }?.take(8)?.takeIf { it.isNotEmpty() }
                val named = if (extension == null) target else File(dir, target.name + "." + extension)
                if (named != target && !target.renameTo(named)) return@runCatching null
                file = named
                FileProvider.getUriForFile(this, "$packageName.fileprovider", named)
            }.getOrElse {
                file?.delete()
                null
            } ?: run { file?.delete(); null }
        }
    }

    @Suppress("DEPRECATION")
    private fun streamExtra(): Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamsExtra(): List<Uri> = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
}
