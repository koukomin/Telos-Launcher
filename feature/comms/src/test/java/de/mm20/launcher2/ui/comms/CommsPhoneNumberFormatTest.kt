package de.mm20.launcher2.ui.comms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommsPhoneNumberFormatTest {
    @Test fun formatsOnlyPlainDialableNumbers() {
        assertTrue(shouldFormatPhoneNumber("+302103254112"))
        assertTrue(shouldFormatPhoneNumber("210 325 4112"))
        assertTrue(shouldFormatPhoneNumber("(210) 325-4112"))
    }

    @Test fun leavesShortCodesAndUssdVerbatim() {
        assertFalse(shouldFormatPhoneNumber("112"))
        assertFalse(shouldFormatPhoneNumber("*#06#"))
        assertFalse(shouldFormatPhoneNumber("#1234"))
        assertFalse(shouldFormatPhoneNumber("+30 210;123"))
        assertFalse(shouldFormatPhoneNumber("210-CALL-NOW"))
        assertFalse(shouldFormatPhoneNumber("30+2103254112"))
        assertEquals("*#06#", formatPhoneNumberDisplay("*#06#"))
        assertEquals("112", formatPhoneNumberDisplay("112"))
        assertEquals("", formatPhoneNumberDisplay(null))
        assertEquals("", formatPhoneNumberDisplay("  "))
    }
}
