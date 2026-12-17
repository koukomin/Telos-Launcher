package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class SmsPartResultsTest {
    @Test fun waitsForAllPartsAndIgnoresDuplicateCallbacks() {
        val partial = SmsPartResults.pending(3).sentPart(1, true).sentPart(1, true)
        assertFalse(partial.allSent)
        assertFalse(partial.sentPart(0, true).allSent)
        assertTrue(partial.sentPart(2, true).sentPart(0, true).allSent)
    }

    @Test fun failureCannotBeOverwrittenByLaterSuccess() {
        val state = SmsPartResults.pending(2).sentPart(1, false).sentPart(0, true).sentPart(1, true)
        assertTrue(state.sendFailed)
        assertFalse(state.allSent)
        assertTrue(SmsPartResults.pending(1).sentPart(0, true).sentPart(0, false).sendFailed)
    }

    @Test fun deliveryIsIndependentOfSending() {
        val state = SmsPartResults.pending(2).sentPart(0, true).sentPart(1, true)
        assertTrue(state.allSent)
        assertFalse(state.allDelivered)
        assertTrue(state.deliveredPart(1, true).deliveredPart(0, true).allDelivered)
        assertTrue(state.deliveredPart(0, false).deliveryFailed)
    }
    @Test fun deliveryReportsRequireAnUnambiguousReceipt() {
        assertEquals(DeliveryReport.DELIVERED, deliveryReport(0, "3gpp", true))
        assertEquals(DeliveryReport.DELIVERED, deliveryReport(2 shl 16, "3gpp2", true))
        assertEquals(DeliveryReport.FAILED, deliveryReport(64, "3gpp", true))
        assertEquals(DeliveryReport.UNKNOWN, deliveryReport(0, null, true))
        assertEquals(DeliveryReport.UNKNOWN, deliveryReport(0, "3gpp2", true))
        assertEquals(DeliveryReport.UNKNOWN, deliveryReport(0, "3gpp", false))
        assertEquals(DeliveryReport.UNKNOWN, deliveryReport(32, "3gpp", true))
    }

}
