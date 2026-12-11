package de.mm20.launcher2.ui.contacts

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import java.io.ByteArrayOutputStream

internal fun saveContactPhoto(context: Context, contactId: Long, lookup: Uri, photo: Uri): Boolean {
    if (photo.scheme != "content" || contactId <= 0) return false
    val resolver = context.contentResolver
    val maxBytes = 12 * 1024 * 1024
    val bytes = resolver.openInputStream(photo)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (out.size() + count > maxBytes) return false
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    } ?: return false
    val raw = writableRawContact(context, contactId, lookup) ?: return false
    return writeContactPhoto(context, raw, bytes)
}

internal fun safePhotoBounds(bytes: ByteArray, maxPixels: Long = 40_000_000L): Boolean {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    return bounds.outWidth > 0 && bounds.outHeight > 0 &&
        bounds.outWidth.toLong() * bounds.outHeight <= maxPixels
}

private fun writableRawContact(context: Context, contactId: Long, lookup: Uri): Long? {
    val resolver = context.contentResolver
    val current = ContactsContract.Contacts.lookupContact(resolver, lookup) ?: return null
    if (ContentUris.parseId(current) != contactId) return null
    // Linked contacts have several raw/account rows. The system editor lets the user pick
    // the right account rather than guessing which row should receive the photo.
    return resolver.query(
        ContactsContract.RawContacts.CONTENT_URI,
        arrayOf(ContactsContract.RawContacts._ID),
        "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
        arrayOf(contactId.toString()),
        null,
    )?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val id = cursor.getLong(0)
        id.takeUnless { cursor.moveToNext() }
    }
}

private fun writeContactPhoto(context: Context, raw: Long, bytes: ByteArray): Boolean {
    if (!safePhotoBounds(bytes)) return false
    val resolver = context.contentResolver
    val target = Uri.withAppendedPath(
        ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, raw),
        ContactsContract.RawContacts.DisplayPhoto.CONTENT_DIRECTORY,
    )
    val file = resolver.openAssetFileDescriptor(target, "rw") ?: return false
    file.use { descriptor -> descriptor.createOutputStream().use { it.write(bytes) } }
    return true
}

internal fun saveMatchedProfile(
    context: Context,
    contactId: Long,
    lookup: Uri,
    profile: GravatarContactProfile,
    photo: ByteArray?,
): Boolean {
    val rawId = writableRawContact(context, contactId, lookup) ?: return false
    val resolver = context.contentResolver
    val scope = "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?"

    fun args(mime: String) = arrayOf(rawId.toString(), mime)
    val matchedEmailId = resolver.query(ContactsContract.Data.CONTENT_URI,
        arrayOf(ContactsContract.Data._ID, ContactsContract.CommonDataKinds.Email.ADDRESS),
        scope, args(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE), null
    )?.use { cursor ->
        var id: Long? = null
        while (cursor.moveToNext()) {
            if (cursor.getString(1)?.let(GravatarContactProfiles::emailHash) == profile.hash) {
                id = cursor.getLong(0)
                break
            }
        }
        id
    } ?: return false

    if (photo != null) {
        val current = ContactsContract.Contacts.lookupContact(resolver, lookup) ?: return false
        val photoMissing = resolver.query(current, arrayOf(ContactsContract.Contacts.PHOTO_URI),
            null, null, null)?.use { it.moveToFirst() && it.isNull(0) } == true
        return photoMissing && writeContactPhoto(context, rawId, photo)
    }

    fun hasData(mime: String): Boolean =
        resolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID),
            scope, args(mime), null)?.use { it.moveToFirst() } ?: true

    val operations = arrayListOf<ContentProviderOperation>()
    fun addMissing(mime: String, populate: ContentProviderOperation.Builder.() -> Unit) {
        if (hasData(mime)) return
        operations += ContentProviderOperation.newAssertQuery(ContactsContract.Data.CONTENT_URI)
            .withSelection(scope, args(mime)).withExpectedCount(0).build()
        operations += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
            .withValue(ContactsContract.Data.MIMETYPE, mime)
            .apply(populate).build()
    }
    if (profile.company != null || profile.role != null) {
        addMissing(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE) {
            profile.company?.let { withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, it) }
            profile.role?.let { withValue(ContactsContract.CommonDataKinds.Organization.TITLE, it) }
            withValue(ContactsContract.CommonDataKinds.Organization.TYPE, ContactsContract.CommonDataKinds.Organization.TYPE_WORK)
        }
    }
    profile.profileUrl?.let { url ->
        addMissing(ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE) {
            withValue(ContactsContract.CommonDataKinds.Website.URL, url)
            withValue(ContactsContract.CommonDataKinds.Website.TYPE, ContactsContract.CommonDataKinds.Website.TYPE_PROFILE)
        }
    }
    if (operations.isEmpty()) return false
    val rawSelection = "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0"
    val rawAssertion = ContentProviderOperation.newAssertQuery(ContactsContract.RawContacts.CONTENT_URI)
        .withSelection(rawSelection, arrayOf(contactId.toString()))
        .withValue(ContactsContract.RawContacts._ID, rawId)
        .withExpectedCount(1)
        .build()
    val emailUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, matchedEmailId)
    val originalEmail = resolver.query(emailUri, arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
        scope, args(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE), null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: return false
    if (GravatarContactProfiles.emailHash(originalEmail) != profile.hash) return false
    val emailAssertion = ContentProviderOperation.newAssertQuery(emailUri)
        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, originalEmail)
        .withExpectedCount(1)
        .build()
    operations.add(0, emailAssertion)
    operations.add(0, rawAssertion)
    resolver.applyBatch(ContactsContract.AUTHORITY, operations)
    return true
}
