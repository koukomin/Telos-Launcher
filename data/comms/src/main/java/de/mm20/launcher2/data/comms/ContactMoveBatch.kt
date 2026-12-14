package de.mm20.launcher2.data.comms

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.provider.ContactsContract

internal data class ContactMoveRaw(
    val id: Long,
    val version: Long,
    val accountName: String?,
    val accountType: String?,
    val dataSet: String?,
    val readOnly: Boolean,
    val userProfile: Boolean,
    val starred: Int,
    val pinned: Int,
    val ringtone: String?,
    val voicemail: Int,
)

internal data class ContactMoveRow(val id: Long, val version: Long, val values: ContentValues)

/** Check the source snapshot and perform inserts and deletion in one provider transaction. */
internal fun contactMoveBatch(contactId: Long, raw: ContactMoveRaw, rows: List<ContactMoveRow>, accountName: String?, accountType: String?): ArrayList<ContentProviderOperation> {
    val ops = arrayListOf(
        ContentProviderOperation.newAssertQuery(ContactsContract.RawContacts.CONTENT_URI)
            .withSelection("${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(contactId.toString()))
            .withExpectedCount(1).build(),
        ContentProviderOperation.newAssertQuery(ContactsContract.RawContacts.CONTENT_URI)
            .withSelection("${ContactsContract.RawContacts._ID}=? AND ${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.VERSION}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(raw.id.toString(), contactId.toString(), raw.version.toString()))
            .withExpectedCount(1).build(),
        ContentProviderOperation.newAssertQuery(ContactsContract.Data.CONTENT_URI)
            .withSelection("${ContactsContract.Data.RAW_CONTACT_ID}=?", arrayOf(raw.id.toString()))
            .withExpectedCount(rows.size).build(),
    )
    rows.forEach { row ->
        ops += ContentProviderOperation.newAssertQuery(ContactsContract.Data.CONTENT_URI)
            .withSelection("${ContactsContract.Data._ID}=? AND ${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.DATA_VERSION}=?", arrayOf(row.id.toString(), raw.id.toString(), row.version.toString()))
            .withExpectedCount(1).build()
    }
    val newRawIndex = ops.size
    ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, accountName)
        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, accountType)
        .withValue(ContactsContract.RawContacts.STARRED, raw.starred)
        .withValue(ContactsContract.RawContacts.PINNED, raw.pinned)
        .withValue(ContactsContract.RawContacts.CUSTOM_RINGTONE, raw.ringtone)
        .withValue(ContactsContract.RawContacts.SEND_TO_VOICEMAIL, raw.voicemail)
        .build()
    rows.forEach { row ->
        ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValues(row.values)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, newRawIndex)
            .build()
    }
    ops += ContentProviderOperation.newDelete(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, raw.id))
        .withSelection("${ContactsContract.RawContacts.VERSION}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(raw.version.toString()))
        .withExpectedCount(1).build()
    return ops
}
