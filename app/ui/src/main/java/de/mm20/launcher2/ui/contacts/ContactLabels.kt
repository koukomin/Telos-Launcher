package de.mm20.launcher2.ui.contacts

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts

internal data class LabelAccount(val name: String?, val type: String?, val dataSet: String?) {
    val local get() = name == null && type == null
}

internal data class ContactLabel(val id: Long, val account: LabelAccount, val editable: Boolean)

internal data class LabelMembership(val id: Long, val rawId: Long, val readOnly: Boolean)

internal fun canRemoveMemberships(memberships: List<LabelMembership>, writableRawIds: Set<Long>): Boolean =
    memberships.size <= 50 && memberships.all { !it.readOnly && it.rawId in writableRawIds }

private const val WRITABLE_LABEL =
    "${Groups.DELETED}=0 AND (${Groups.GROUP_IS_READ_ONLY}=0 OR ${Groups.GROUP_IS_READ_ONLY} IS NULL) AND " +
        "(${Groups.AUTO_ADD}=0 OR ${Groups.AUTO_ADD} IS NULL) AND (${Groups.FAVORITES}=0 OR ${Groups.FAVORITES} IS NULL)"
private const val WRITABLE_RAW =
    "${RawContacts.DELETED}=0 AND ${RawContacts.RAW_CONTACT_IS_READ_ONLY}=0"
private const val MEMBERSHIP = "${Data.MIMETYPE}=? AND ${GroupMembership.GROUP_ROW_ID}=?"

internal class ContactLabels(private val resolver: ContentResolver) {
    fun accounts(): List<LabelAccount> {
        val accounts = linkedSetOf(LabelAccount(null, null, null))
        resolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE, RawContacts.DATA_SET),
            WRITABLE_RAW, null, null,
        )?.use {
            while (it.moveToNext()) {
                val account = LabelAccount(it.getString(0), it.getString(1), it.getString(2))
                if (!account.name.isNullOrBlank() && !account.type.isNullOrBlank()) accounts += account
            }
        }
        return accounts.toList()
    }

    fun create(account: LabelAccount, title: String): Boolean {
        val name = labelTitle(title)
        if (account !in accounts()) return false
        val op = ContentProviderOperation.newInsert(Groups.CONTENT_URI)
            .withValue(Groups.ACCOUNT_NAME, account.name)
            .withValue(Groups.ACCOUNT_TYPE, account.type)
            .withValue(Groups.DATA_SET, account.dataSet)
            .withValue(Groups.TITLE, name)
            .withValue(Groups.GROUP_VISIBLE, 1)
            .build()
        return resolver.applyBatch(ContactsContract.AUTHORITY, arrayListOf(op)).single().uri != null
    }

    fun update(label: ContactLabel, title: String?): Boolean {
        if (!label.editable) return false
        val (where, args) = writableGroup(label)
        val op = if (title == null) {
            ContentProviderOperation.newDelete(Groups.CONTENT_URI)
        } else {
            ContentProviderOperation.newUpdate(Groups.CONTENT_URI).withValue(Groups.TITLE, labelTitle(title))
        }
        return resolver.applyBatch(
            ContactsContract.AUTHORITY,
            arrayListOf(op.withSelection(where, args).withExpectedCount(1).build()),
        ).single().count == 1
    }

    fun eligibleContacts(label: ContactLabel): Set<Long> {
        val (where, args) = accountFilter(label.account)
        return buildSet {
            resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID), "$WRITABLE_RAW AND $where", args, null)
                ?.use { while (it.moveToNext()) if (!it.isNull(0)) add(it.getLong(0)) }
        }
    }

    fun setMember(label: ContactLabel, contactId: Long, add: Boolean): Boolean {
        if (!label.editable) return false
        val (accountSql, accountArgs) = accountFilter(label.account)
        val rawSelection = "$WRITABLE_RAW AND ${RawContacts.CONTACT_ID}=? AND $accountSql"
        val rawArgs = arrayOf(contactId.toString(), *accountArgs)
        val rawIds = mutableSetOf<Long>()
        resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), rawSelection, rawArgs, "${RawContacts._ID} ASC")
            ?.use { while (it.moveToNext()) rawIds += it.getLong(0) }
        if (rawIds.isEmpty()) return false
        val (groupSelection, groupArgs) = writableGroup(label)
        val ops = arrayListOf(
            ContentProviderOperation.newAssertQuery(Groups.CONTENT_URI).withSelection(groupSelection, groupArgs)
                .withExpectedCount(1).build(),
        )
        val membershipArgs = arrayOf(GroupMembership.CONTENT_ITEM_TYPE, label.id.toString(), contactId.toString())
        val membershipWhere = "$MEMBERSHIP AND ${Data.CONTACT_ID}=?"
        val existing = mutableListOf<LabelMembership>()
        resolver.query(Data.CONTENT_URI, arrayOf(Data._ID, Data.RAW_CONTACT_ID, Data.IS_READ_ONLY), membershipWhere, membershipArgs, null)
            ?.use { while (it.moveToNext()) existing += LabelMembership(it.getLong(0), it.getLong(1), it.getInt(2) != 0) }
            ?: return false
        // A concurrent membership change must not result in a partial removal or false success.
        ops += ContentProviderOperation.newAssertQuery(Data.CONTENT_URI).withSelection(membershipWhere, membershipArgs)
            .withExpectedCount(existing.size).build()
        if (add) {
            if (existing.isEmpty()) {
                val rawId = rawIds.first()
                ops += ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI)
                    .withSelection("${RawContacts._ID}=? AND $rawSelection", arrayOf(rawId.toString(), *rawArgs))
                    .withExpectedCount(1).build()
                ops += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, rawId)
                    .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE)
                    .withValue(GroupMembership.GROUP_ROW_ID, label.id)
                    .build()
            }
        } else {
            // Refuse to remove only half of a linked contact's membership if any row is read-only.
            if (!canRemoveMemberships(existing, rawIds)) return false
            for ((rowId, rawId) in existing) {
                ops += ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI)
                    .withSelection("${RawContacts._ID}=? AND $rawSelection", arrayOf(rawId.toString(), *rawArgs))
                    .withExpectedCount(1).build()
                ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection("${Data._ID}=? AND ${Data.RAW_CONTACT_ID}=? AND $membershipWhere AND (${Data.IS_READ_ONLY}=0 OR ${Data.IS_READ_ONLY} IS NULL)",
                        arrayOf(rowId.toString(), rawId.toString(), *membershipArgs))
                    .withExpectedCount(1).build()
            }
        }
        resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return true
    }
}

private fun writableGroup(label: ContactLabel): Pair<String, Array<String>> {
    val (account, args) = accountFilter(label.account)
    return "${Groups._ID}=? AND $WRITABLE_LABEL AND $account" to arrayOf(label.id.toString(), *args)
}

private fun accountFilter(account: LabelAccount): Pair<String, Array<String>> {
    val columns = listOf(Groups.ACCOUNT_NAME to account.name, Groups.ACCOUNT_TYPE to account.type, Groups.DATA_SET to account.dataSet)
    return columns.joinToString(" AND ") { (key, value) -> if (value == null) "$key IS NULL" else "$key=?" } to
        columns.mapNotNull { it.second }.toTypedArray()
}

private fun labelTitle(value: String): String = value.trim().also {
    require(it.length in 1..120 && it.none(Char::isISOControl))
}
