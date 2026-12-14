package de.mm20.launcher2.data.comms

import android.provider.ContactsContract.CommonDataKinds
import org.junit.Assert.*
import org.junit.Test

class ContactMovePolicyTest {
    @Test fun permitsPortableContactFields() {
        assertTrue(canMoveContactData(1, false, null, listOf(CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE, CommonDataKinds.Phone.CONTENT_ITEM_TYPE, CommonDataKinds.Note.CONTENT_ITEM_TYPE), false))
    }

    @Test fun refusesDataThatCannotBeMovedLosslessly() {
        assertFalse(canMoveContactData(1, false, null, listOf(CommonDataKinds.Photo.CONTENT_ITEM_TYPE), false))
        assertFalse(canMoveContactData(1, false, null, listOf(CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE), false))
        assertFalse(canMoveContactData(1, false, null, listOf("vnd.example.contact"), false))
        assertFalse(canMoveContactData(2, false, null, listOf(CommonDataKinds.Phone.CONTENT_ITEM_TYPE), false))
        assertFalse(canMoveContactData(1, true, null, listOf(CommonDataKinds.Phone.CONTENT_ITEM_TYPE), false))
        assertFalse(canMoveContactData(1, false, "sync-dataset", listOf(CommonDataKinds.Phone.CONTENT_ITEM_TYPE), false))
        assertFalse(canMoveContactData(1, false, null, listOf(CommonDataKinds.Phone.CONTENT_ITEM_TYPE), true))
        assertFalse(canMoveContactData(1, false, null, listOf(CommonDataKinds.Phone.CONTENT_ITEM_TYPE), false, userProfile = true))
        assertFalse(canMoveContactData(1, false, null, emptyList(), false))
    }

    @Test fun onlyAllowsDeviceStorageOrAnAvailableWritableContactsAccount() {
        assertTrue(canMoveToContactAccount(null, null, false, false))
        assertTrue(canMoveToContactAccount("account", "type", true, true))
        assertFalse(canMoveToContactAccount("account", "type", false, true))
        assertFalse(canMoveToContactAccount("account", "type", true, false))
        assertFalse(canMoveToContactAccount("account", null, true, true))
    }
}
