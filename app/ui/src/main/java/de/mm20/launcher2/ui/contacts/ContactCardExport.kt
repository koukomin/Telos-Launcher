package de.mm20.launcher2.ui.contacts

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.Contacts
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.ensureActive

internal const val MAX_CONTACT_TRANSFER = 16 * 1024 * 1024

internal data class ExportContact(val id: Long, val lookup: String)

internal fun lookupContact(resolver: ContentResolver, id: Long): ExportContact? =
    resolver.query(
        ContentUris.withAppendedId(Contacts.CONTENT_URI, id),
        arrayOf(Contacts.LOOKUP_KEY), null, null, null,
    )?.use { if (it.moveToFirst()) it.getString(0)?.takeIf(String::isNotBlank)?.let { key -> ExportContact(id, key) } else null }

internal fun openContactCard(resolver: ContentResolver, ref: ExportContact): InputStream =
    // Contacts Provider stores LOOKUP_KEY already encoded for use as a URI path segment.
    requireNotNull(resolver.openInputStream(Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, ref.lookup)))

/** Stage privately, so a missing or oversized contact cannot leave a partially generated export. */
internal suspend fun exportContactCards(context: Context, destination: Uri, visible: List<Long>) {
    val resolver = context.contentResolver
    val staging = File.createTempFile("contacts-", ".vcf", context.cacheDir)
    try {
        var total = 0
        staging.outputStream().buffered().use { target ->
            for (id in visible.distinct()) {
                kotlin.coroutines.coroutineContext.ensureActive()
                val contact = requireNotNull(lookupContact(resolver, id))
                val copied = openContactCard(resolver, contact).use { input ->
                    input.copyBoundedTo(target, MAX_CONTACT_TRANSFER - total - 2)
                }
                require(copied > 0)
                target.write(byteArrayOf(13, 10))
                total += copied + 2
            }
        }
        require(total > 0)
        kotlin.coroutines.coroutineContext.ensureActive()
        requireNotNull(resolver.openOutputStream(destination, "wt")).use { target ->
            staging.inputStream().use { it.copyTo(target) }
        }
    } finally {
        staging.delete()
    }
}

internal fun InputStream.copyBoundedTo(output: OutputStream, limit: Int): Int {
    require(limit >= 0)
    val buffer = ByteArray(8 * 1024)
    var written = 0
    while (true) {
        val size = read(buffer)
        if (size < 0) return written
        require(size <= limit - written)
        output.write(buffer, 0, size)
        written += size
    }
}
