package de.mm20.launcher2.ui.comms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommsPowerToolsTest {

    @Test
    fun extractOtpCode_handlesEnglishAndGreekSms() {
        assertEquals("482910", CommsPowerTools.extractOtpCode("Your verification code is 482910. Do not share."))
        assertEquals("7391", CommsPowerTools.extractOtpCode("Ο κωδικός επιβεβαίωσης σας είναι 7391."))
        assertEquals("554433", CommsPowerTools.extractOtpCode("G-554433 is your Google code"))
        assertNull(CommsPowerTools.extractOtpCode("See you at 19:30 tonight!"))
    }

    @Test
    fun classifySms_separatesOtpPromotionAndPersonal() {
        assertEquals(SmsCategory.Otp, CommsPowerTools.classifySms("Bank", "Your OTP code is 123456"))
        assertEquals(SmsCategory.Promotion, CommsPowerTools.classifySms("Shop", "50% έκπτωση μόνο σήμερα!"))
        assertEquals(SmsCategory.Personal, CommsPowerTools.classifySms("+306900000000", "Καλησπέρα, τι κάνεις;"))
    }

    @Test
    fun toT9Digits_supportsGreekAndLatin() {
        assertEquals("64567", CommsPowerTools.toT9Digits("Nikos"))
        assertEquals("64567", CommsPowerTools.toT9Digits("Νίκος"))
    }

    @Test
    fun isPrivateOrHiddenNumber_detectsHiddenCallers() {
        assertTrue(CommsPowerTools.isPrivateOrHiddenNumber(null))
        assertTrue(CommsPowerTools.isPrivateOrHiddenNumber("Private"))
        assertFalse(CommsPowerTools.isPrivateOrHiddenNumber("+306912345678"))
    }

    @Test
    fun buildVCard_outputsValidVCard30() {
        val vcard = CommsPowerTools.buildVCard("Nikos", "+306912345678", "nikos@example.com")
        assertTrue(vcard.startsWith("BEGIN:VCARD"))
        assertTrue(vcard.contains("FN:Nikos"))
        assertTrue(vcard.contains("TEL;TYPE=CELL:+306912345678"))
        assertTrue(vcard.endsWith("END:VCARD"))
    }
}
