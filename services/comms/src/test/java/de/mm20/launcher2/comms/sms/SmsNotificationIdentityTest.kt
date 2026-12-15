package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class SmsNotificationIdentityTest {
    @Test fun collidingPhoneNumberHashesHaveDistinctNotificationKeys() {
        val first = "1276609324"
        val second = "6167727699"
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(smsNotificationKey(first), smsNotificationKey(second))
    }

    @Test fun sameAddressHasStableKeyWithoutEmbeddingTheNumber() {
        val number = "+30 123 456 7890"
        assertEquals(smsNotificationKey(number), smsNotificationKey(number))
        assertFalse(smsNotificationKey(number).contains(number))
    }
}
