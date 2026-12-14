package de.mm20.launcher2.data.comms

import android.provider.ContactsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactAggregationBatchTest {
    @Test fun batchChecksAllRecordsAndOnlyUpdatesAggregationRules() {
        val ops = contactAggregationBatch(listOf(1L, 2L), listOf(listOf(10L, 11L), listOf(20L)))!!
        assertEquals(5, ops.count { it.isAssertQuery })
        assertEquals(2, ops.count { it.isUpdate })
        assertTrue(ops.none { it.isDelete || it.isInsert })
        assertTrue(ops.filter { it.isUpdate }.all { it.uri == ContactsContract.AggregationExceptions.CONTENT_URI })
        val values = ops.filter { it.isUpdate }.map { it.resolveValueBackReferences(emptyArray(), 0)!! }
        assertTrue(values.all { it.getAsInteger(ContactsContract.AggregationExceptions.TYPE) == ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER })
        assertEquals(listOf(11L, 20L), values.map { it.getAsLong(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2) })
        assertTrue(values.all { it.getAsLong(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1) == 10L })
    }

    @Test fun batchRejectsMissingOrDuplicateContacts() {
        assertNull(contactAggregationBatch(listOf(1L, 2L), listOf(listOf(10L), emptyList())))
        assertNull(contactAggregationBatch(listOf(1L, 1L), listOf(listOf(10L), listOf(20L))))
    }
}
