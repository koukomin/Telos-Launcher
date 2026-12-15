package de.mm20.launcher2.data.comms

import android.content.ContentProviderResult
import android.content.ContentUris
import android.content.ContentValues
import android.provider.ContactsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactMoveBatchTest {
    @Test fun copyUsesVerifiedRowsAndDeletesOnlyTheSourceRawContact() {
        val raw = ContactMoveRaw(10, 7, "source", "type", null, false, false, 1, 2, "", 0)
        val row = ContactMoveRow(20, 4, ContentValues().apply {
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
            put(ContactsContract.CommonDataKinds.Phone.NUMBER, "123456789")
            put(ContactsContract.Data.DATA13, 42L)
            put(ContactsContract.Data.DATA15, byteArrayOf(1, 2, 3))
        })
        val ops = contactMoveBatch(1, raw, listOf(row), "target", "type")
        assertEquals(4, ops.count { it.isAssertQuery })
        assertEquals(2, ops.count { it.isInsert })
        assertEquals(1, ops.count { it.isDelete })
        assertEquals(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, 10), ops.last().uri)
        assertTrue(ops.last().isDelete)
        assertArrayEquals(arrayOf("10", "1", "7"), ops[1].resolveSelectionArgsBackReferences(emptyArray(), 0))
        val targetIndex = ops.indexOfFirst { it.isInsert }
        val rawValues = ops[targetIndex].resolveValueBackReferences(emptyArray(), 0)!!
        assertEquals("target", rawValues.getAsString(ContactsContract.RawContacts.ACCOUNT_NAME))
        assertEquals("", rawValues.getAsString(ContactsContract.RawContacts.CUSTOM_RINGTONE))
        val backRefs = Array(ops.size) { ContentProviderResult(0) }
        backRefs[targetIndex] = ContentProviderResult(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, 99))
        val values = ops[targetIndex + 1].resolveValueBackReferences(backRefs, targetIndex + 1)!!
        assertEquals(99L, values.getAsLong(ContactsContract.Data.RAW_CONTACT_ID).toLong())
        assertEquals("123456789", values.getAsString(ContactsContract.CommonDataKinds.Phone.NUMBER))
        assertEquals(42L, values.getAsLong(ContactsContract.Data.DATA13).toLong())
        assertArrayEquals(byteArrayOf(1, 2, 3), values.getAsByteArray(ContactsContract.Data.DATA15))
    }
}
