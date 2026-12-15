package de.mm20.launcher2.data.comms

import android.content.ContentProviderOperation
import android.provider.ContactsContract

/** The assertions and links are applied together, without deleting any raw contact. */
internal fun contactAggregationBatch(ids: List<Long>, rawIdsByContact: List<List<Long>>): ArrayList<ContentProviderOperation>? {
    if (ids.size != rawIdsByContact.size || ids.size != ids.toSet().size) return null
    val links = contactAggregationPlan(rawIdsByContact) ?: return null
    val ops = ArrayList<ContentProviderOperation>()
    ids.forEachIndexed { index, contactId ->
        val raws = rawIdsByContact[index]
        // Abort the batch if Android reaggregated or changed the selected records.
        ops += ContentProviderOperation.newAssertQuery(ContactsContract.RawContacts.CONTENT_URI)
            .withSelection("${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(contactId.toString()))
            .withExpectedCount(raws.size).build()
        raws.forEach { rawId ->
            ops += ContentProviderOperation.newAssertQuery(ContactsContract.RawContacts.CONTENT_URI)
                .withSelection("${ContactsContract.RawContacts._ID}=? AND ${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(rawId.toString(), contactId.toString()))
                .withExpectedCount(1).build()
        }
    }
    links.forEach { (first, second) ->
        ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
            .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
            .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, first)
            .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, second)
            .withExpectedCount(1).build()
    }
    return ops
}
