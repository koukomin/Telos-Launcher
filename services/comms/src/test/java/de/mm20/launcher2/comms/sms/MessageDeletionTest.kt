package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class MessageDeletionTest {
    @Test fun messageDeletesOnlyItsOwnStoreEvenWhenIdsCollide() {
        val sms = mutableListOf<String>()
        val mms = mutableListOf<String>()
        val deleteSms: (String) -> Int = { sms.add(it); 1 }
        val deleteMms: (String) -> Int = { mms.add(it); 1 }
        assertTrue(deleteSelectedMessage("s42", deleteSms, deleteMms))
        assertEquals(listOf("42"), sms)
        assertTrue(mms.isEmpty())
        assertTrue(deleteSelectedMessage("m42", deleteSms, deleteMms))
        assertEquals(listOf("42"), mms)
        assertEquals(listOf("42"), sms)
        val local = mutableListOf<String>()
        assertTrue(deleteSelectedMessage("t42", deleteSms, deleteMms) { local.add(it); 1 })
        assertEquals(listOf("42"), local)
        assertEquals(listOf("42"), sms)
        assertEquals(listOf("42"), mms)
    }

    @Test fun malformedIdsNeverDeleteSystemMessages() {
        for (id in listOf("42", "s-42", "m", "s42x", "")) {
            assertFalse(deleteSelectedMessage(id, { error("SMS touched") }, { error("MMS touched") }))
        }
    }

    @Test fun providerFailuresAndMissingMessagesAreReported() {
        assertFalse(deleteSelectedMessage("s1", { 0 }, { error("MMS touched") }))
        assertFalse(deleteSelectedMessage("m1", { error("SMS touched") }, { throw SecurityException() }))
        var attemptedMms = false
        assertFalse(deleteConversationStores({ throw SecurityException() }, { attemptedMms = true; 1 }))
        assertTrue(attemptedMms)
        assertFalse(deleteConversationStores({ 0 }, { 0 }))
        assertTrue(deleteConversationStores({ 0 }, { 1 }))
        assertTrue(deleteConversationStores({ 0 }, { 0 }, { 1 }))
        assertFalse(deleteConversationStores({ 1 }, { 0 }, { error("private store failed") }))
    }
}
