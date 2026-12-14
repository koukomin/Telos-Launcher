package de.mm20.launcher2.data.comms

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import de.mm20.launcher2.comms.PhoneNumbers
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.comms.model.ContactAccount
import de.mm20.launcher2.comms.repository.ContactDirectoryRepository
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Reads the full aggregated Contacts table, then attaches Data rows from every local account -
 * deliberately not routed through `:data:contacts`' `ContactRepository`, whose `search()` only
 * returns non-empty results for a 2+ character query and is built around `SavableSearchable`
 * rendering. Email-only contacts are retained and no account or visibility filter is applied.
 */
internal class ContactDirectoryRepositoryImpl(
    private val context: Context,
    private val permissionsManager: PermissionsManager,
) : ContactDirectoryRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeContacts(): Flow<List<DialerContact>> {
        return permissionsManager.hasPermission(PermissionGroup.Contacts).flatMapLatest { granted ->
            if (!granted) flowOf(emptyList()) else {
                // reloads whenever the address book changes (added, edited or deleted contacts)
                callbackFlow {
                    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            trySend(Unit)
                        }
                    }
                    context.contentResolver.registerContentObserver(
                        android.net.Uri.parse("content://${ContactsContract.AUTHORITY}"),
                        true,
                        observer,
                    )
                    trySend(Unit)
                    awaitClose { context.contentResolver.unregisterContentObserver(observer) }
                }.conflate().map { queryContacts() }
            }
        }
    }

    override suspend fun containsNumber(number: String): Boolean {
        if (number.isBlank()) return false
        // a single lookup instead of loading the whole address book for every incoming call
        val found = withContext(Dispatchers.IO) {
            runCatching {
                val uri = android.net.Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    android.net.Uri.encode(number),
                )
                context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
                    ?.use { it.count > 0 }
            }.getOrNull()
        }
        if (found != null) return found
        return queryContacts().any { contact ->
            contact.phoneNumbers.any { PhoneNumbers.match(it, number) }
        }
    }

    override suspend fun findDuplicateGroups(): List<List<DialerContact>> = withContext(Dispatchers.IO) {
        val contacts = queryContacts()
        val buckets = LinkedHashMap<String, MutableList<DialerContact>>()
        for (contact in contacts) {
            val keys = contact.phoneNumbers.map { PhoneNumbers.digits(it) }.filter { it.length >= 7 }.toSet()
            for (key in keys) {
                buckets.getOrPut(key) { mutableListOf() }.add(contact)
            }
        }
        buckets.values
            .map { group -> group.distinctBy { it.id } }
            .filter { it.size > 1 }
            .distinctBy { it.map { c -> c.id }.sorted() }
    }

    override suspend fun deleteContact(id: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            // Delete contact via official ContactsContract.Contacts CONTENT_URI
            val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)
            val rows = context.contentResolver.delete(contactUri, null, null)
            if (rows > 0) return@withContext true

            // Fallback: Delete raw contacts
            val rawUri = ContactsContract.RawContacts.CONTENT_URI
            val rawRows = context.contentResolver.delete(
                rawUri,
                "${ContactsContract.RawContacts.CONTACT_ID}=?",
                arrayOf(id.toString()),
            )
            rawRows > 0
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun moveContactToAccount(contactId: Long, accountName: String?, accountType: String?): Boolean = withContext(Dispatchers.IO) {
        try {
            if ((accountName == null) != (accountType == null)) return@withContext false
            val rawCursor = context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts._ID, ContactsContract.RawContacts.VERSION,
                    ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE,
                    ContactsContract.RawContacts.DATA_SET, ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY,
                    ContactsContract.RawContacts.STARRED, ContactsContract.RawContacts.CUSTOM_RINGTONE,
                    ContactsContract.RawContacts.SEND_TO_VOICEMAIL, ContactsContract.RawContacts.PINNED,
                    ContactsContract.RawContacts.RAW_CONTACT_IS_USER_PROFILE,
                ),
                "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
                arrayOf(contactId.toString()), null,
            ) ?: return@withContext false
            val raw = rawCursor.use { cursor ->
                if (cursor.count != 1 || !cursor.moveToFirst() || cursor.isNull(1)) return@withContext false
                ContactMoveRaw(
                    id = cursor.getLong(0), version = cursor.getLong(1),
                    accountName = cursor.getString(2), accountType = cursor.getString(3), dataSet = cursor.getString(4),
                    readOnly = cursor.getInt(5) != 0, starred = cursor.getInt(6), pinned = cursor.getInt(9),
                    ringtone = cursor.getString(7), voicemail = cursor.getInt(8), userProfile = cursor.getInt(10) != 0,
                )
            }
            if (raw.accountName == accountName && raw.accountType == accountType) return@withContext true
            if (raw.readOnly || raw.userProfile || raw.dataSet != null) return@withContext false
            if (accountName != null && accountType != null) {
                val accountExists = android.accounts.AccountManager.get(context).getAccountsByType(accountType).any { it.name == accountName }
                val canUpload = android.content.ContentResolver.getSyncAdapterTypes().any {
                    it.authority == ContactsContract.AUTHORITY && it.accountType == accountType && it.supportsUploading()
                }
                if (!canMoveToContactAccount(accountName, accountType, accountExists, canUpload)) return@withContext false
            }

            val columns = (1..15).map { "data$it" }
            val extraColumns = listOf(ContactsContract.Data.RES_PACKAGE) + if (android.os.Build.VERSION.SDK_INT >= 28) listOf(
                ContactsContract.Data.PREFERRED_PHONE_ACCOUNT_COMPONENT_NAME, ContactsContract.Data.PREFERRED_PHONE_ACCOUNT_ID,
            ) else emptyList()
            val projection = arrayOf(
                ContactsContract.Data._ID, ContactsContract.Data.DATA_VERSION, ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.IS_READ_ONLY, ContactsContract.Data.IS_PRIMARY, ContactsContract.Data.IS_SUPER_PRIMARY,
            ) + columns + extraColumns
            val dataCursor = context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection, "${ContactsContract.Data.RAW_CONTACT_ID}=?", arrayOf(raw.id.toString()), null,
            ) ?: return@withContext false
            val rows = mutableListOf<ContactMoveRow>()
            dataCursor.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.isNull(0) || cursor.isNull(1) || cursor.isNull(2)) return@withContext false
                    val mime = cursor.getString(2)
                    if (!canMoveContactData(1, raw.readOnly, raw.dataSet, listOf(mime), cursor.getInt(3) != 0, raw.userProfile)) return@withContext false
                    val values = android.content.ContentValues().apply {
                        put(ContactsContract.Data.MIMETYPE, mime)
                        if (!cursor.isNull(4)) put(ContactsContract.Data.IS_PRIMARY, cursor.getInt(4))
                        if (!cursor.isNull(5)) put(ContactsContract.Data.IS_SUPER_PRIMARY, cursor.getInt(5))
                        extraColumns.forEachIndexed { index, column ->
                            val position = 6 + columns.size + index
                            if (!cursor.isNull(position)) put(column, cursor.getString(position))
                        }
                    }
                    columns.forEachIndexed { index, column ->
                        val position = index + 6
                        when (cursor.getType(position)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> Unit
                            android.database.Cursor.FIELD_TYPE_INTEGER -> values.put(column, cursor.getLong(position))
                            android.database.Cursor.FIELD_TYPE_FLOAT -> values.put(column, cursor.getDouble(position))
                            android.database.Cursor.FIELD_TYPE_STRING -> values.put(column, cursor.getString(position))
                            android.database.Cursor.FIELD_TYPE_BLOB -> values.put(column, cursor.getBlob(position))
                            else -> return@withContext false
                        }
                    }
                    rows += ContactMoveRow(cursor.getLong(0), cursor.getLong(1), values)
                }
            }
            if (rows.isEmpty()) return@withContext false

            val ops = contactMoveBatch(contactId, raw, rows, accountName, accountType)
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun mergeContactGroup(group: List<DialerContact>): Boolean = withContext(Dispatchers.IO) {
        val ids = group.map { it.id }.distinct()
        if (ids.size < 2) return@withContext true
        try {
            // A stale duplicate list must not join contacts that no longer share a number.
            val stillDuplicate = findDuplicateGroups().any { current -> current.map { it.id }.containsAll(ids) }
            if (!stillDuplicate) return@withContext false
            val rawIdsByContact = ids.map { id ->
                val rawIds = mutableListOf<Long>()
                val cursor = context.contentResolver.query(
                    ContactsContract.RawContacts.CONTENT_URI,
                    arrayOf(ContactsContract.RawContacts._ID),
                    "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
                    arrayOf(id.toString()), null,
                ) ?: return@withContext false
                cursor.use { while (it.moveToNext()) rawIds.add(it.getLong(0)) }
                rawIds
            }
            val ops = contactAggregationBatch(ids, rawIdsByContact) ?: return@withContext false
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun mergeAllDuplicateGroups(): Int = withContext(Dispatchers.IO) {
        mergeRefreshedGroups(::findDuplicateGroups, { it.id }, ::mergeContactGroup)
    }

    override fun canRestoreVcf(content: String): Boolean =
        ContactVCard.parse(content).singleOrNull()?.let(::isRecoverableCard) == true

    override suspend fun importVcf(content: String): Int = withContext(Dispatchers.IO) {
        ContactVCard.parse(content).count { card ->
            kotlin.coroutines.coroutineContext.ensureActive()
            importContactCard(context.contentResolver, card)
        }
    }

    private suspend fun queryContacts(): List<DialerContact> = withContext(Dispatchers.IO) {
        data class Acc(
            var name: String,
            var photoUri: String?,
            val phones: MutableList<String> = mutableListOf(),
            val emails: MutableList<String> = mutableListOf(),
            var starred: Boolean = false,
            var company: String? = null,
            var jobTitle: String? = null,
            var birthdayMillis: Long? = null,
            val accounts: MutableSet<ContactAccount> = linkedSetOf(),
        )
        val byId = LinkedHashMap<Long, Acc>()

        // Seed from Contacts, not Phone: contacts from another account may have no phone row.
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_URI, ContactsContract.Contacts.STARRED),
            null, null, "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                byId[id] = Acc(cursor.getString(1).orEmpty(), cursor.getString(2), starred = cursor.getInt(3) != 0)
            }
        }

        // Aggregated contacts may belong to several accounts: retain every membership.
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts.CONTACT_ID,
                ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE),
            "${ContactsContract.RawContacts.DELETED}=0", null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                byId[cursor.getLong(0)]?.accounts?.add(ContactAccount(cursor.getString(1), cursor.getString(2)))
            }
        }

        val phoneProjection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
            ContactsContract.CommonDataKinds.Phone.STARRED,
        )
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            phoneProjection,
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val numberCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val photoCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
            val starredCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
            if (idCol < 0 || numberCol < 0) return@use

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                val number = cursor.getString(numberCol) ?: continue
                val photoUri = if (photoCol >= 0) cursor.getString(photoCol) else null
                val starred = starredCol >= 0 && cursor.getInt(starredCol) != 0
                val entry = byId.getOrPut(id) { Acc(name, photoUri, starred = starred) }
                if (number !in entry.phones) entry.phones += number
                if (entry.photoUri == null) entry.photoUri = photoUri
            }
        }

        val emailProjection = arrayOf(
            ContactsContract.CommonDataKinds.Email.CONTACT_ID,
            ContactsContract.CommonDataKinds.Email.ADDRESS,
        )
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            emailProjection,
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE),
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val addrCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            if (idCol < 0 || addrCol < 0) return@use
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val address = cursor.getString(addrCol) ?: continue
                val entry = byId[id] ?: continue
                if (address !in entry.emails) entry.emails += address
            }
        }

        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.Organization.COMPANY,
                ContactsContract.CommonDataKinds.Organization.TITLE,
            ),
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE),
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            val companyCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Organization.COMPANY)
            val titleCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Organization.TITLE)
            if (idCol >= 0) {
                while (cursor.moveToNext()) {
                    val entry = byId[cursor.getLong(idCol)] ?: continue
                    if (entry.company == null) entry.company = cursor.getString(companyCol)
                    if (entry.jobTitle == null) entry.jobTitle = cursor.getString(titleCol)
                }
            }
        }

        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.Event.START_DATE,
                ContactsContract.CommonDataKinds.Event.TYPE,
            ),
            "${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE),
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            val dateCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Event.START_DATE)
            val typeCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Event.TYPE)
            if (idCol >= 0 && dateCol >= 0) {
                while (cursor.moveToNext()) {
                    val type = if (typeCol >= 0) cursor.getInt(typeCol) else 0
                    if (type != ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY) continue
                    val entry = byId[cursor.getLong(idCol)] ?: continue
                    val raw = cursor.getString(dateCol) ?: continue
                    entry.birthdayMillis = parseContactDate(raw)
                }
            }
        }

        byId.map { (id, data) ->
            DialerContact(
                id = id,
                displayName = data.name,
                phoneNumbers = data.phones,
                photoUri = data.photoUri,
                emails = data.emails,
                starred = data.starred,
                company = data.company,
                jobTitle = data.jobTitle,
                birthdayMillis = data.birthdayMillis,
                accounts = data.accounts.toList(),
            )
        }
    }

    private fun parseContactDate(raw: String): Long? {
        return try {
            val normalized = raw.removePrefix("--")
            val parts = normalized.split("-").mapNotNull { it.toIntOrNull() }
            if (parts.size < 2) return null
            val cal = java.util.Calendar.getInstance()
            if (parts.size >= 3) {
                cal.set(parts[0], parts[1] - 1, parts[2], 0, 0, 0)
            } else {
                cal.set(cal.get(java.util.Calendar.YEAR), parts[0] - 1, parts[1], 0, 0, 0)
            }
            cal.set(java.util.Calendar.MILLISECOND, 0)
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }
}
