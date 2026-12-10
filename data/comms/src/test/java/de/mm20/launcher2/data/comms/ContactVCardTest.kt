package de.mm20.launcher2.data.comms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactVCardTest {
    @Test
    fun readsFoldedRichVcardAndKeepsEscapesInStructuredFields() {
        val cards = ContactVCard.parse(
            """
            BEGIN:VCARD
            VERSION:3.0
            FN:Δανάη Δοκιμή
            N:Δοκιμή;Δανάη;;;
            item1.EMAIL;TYPE="HOME,INTERNET":danae@example.invalid
            ADR;TYPE=WORK:;;Πλατεία\; 10;Αθήνα;;;GR
            NOTE:A first line\nA second
             line
            ORG:Example;Research
            TITLE:Engineer
            BDAY:1990-01-02
            URL:https://example.invalid/profile
            END:VCARD
            """.trimIndent(),
        )
        val fields = cards.single().associateBy { it.kind }
        assertEquals("Δανάη Δοκιμή", fields.getValue("FN").text())
        assertEquals(listOf("Δοκιμή", "Δανάη", "", "", ""), fields.getValue("N").parts())
        assertEquals(setOf("HOME", "INTERNET"), fields.getValue("EMAIL").types)
        assertEquals("Πλατεία; 10", fields.getValue("ADR").parts()[2])
        assertEquals("A first line\nA secondline", fields.getValue("NOTE").text())
        assertEquals(listOf("Example", "Research"), fields.getValue("ORG").parts())
        assertEquals("1990-01-02", fields.getValue("BDAY").text())
        assertEquals("https://example.invalid/profile", fields.getValue("URL").text())
    }

    @Test
    fun readsV21QuotedPrintableWithLegacySoftContinuationAndInlinePhoto() {
        val fields = ContactVCard.parse(
            """
            BEGIN:VCARD
            VERSION:2.1
            FN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=CE=95=
            =CE=BB
            TEL;CELL:+302100000001
            PHOTO;ENCODING=BASE64;JPEG:
            QUJD
            REVG

            END:VCARD
            """.trimIndent(),
        ).single().associateBy { it.kind }
        assertEquals("Ελ", fields.getValue("FN").text())
        assertEquals(setOf("CELL"), fields.getValue("TEL").types)
        assertTrue(fields.getValue("PHOTO").inlinePhoto)
        assertEquals("QUJDREVG", fields.getValue("PHOTO").value)
    }

    @Test
    fun keepsEmailOnlyCardAndIgnoresIncompleteCardAndRemotePhoto() {
        val cards = ContactVCard.parse(
            "BEGIN:VCARD\nEMAIL:someone@example.invalid\nPHOTO:https://example.invalid/photo\nEND:VCARD\n" +
                "BEGIN:VCARD\nFN:incomplete",
        )
        assertEquals(1, cards.size)
        assertEquals("EMAIL", cards.single().first().kind)
        assertFalse(cards.single().last().inlinePhoto)
    }

    @Test
    fun trashPreflightRejectsProviderExportThatCannotCreateAnIdentifiableContact() {
        val unusable = ContactVCard.parse("BEGIN:VCARD\nTEL:tel:\nNOTE:only a note\nEND:VCARD").single()
        val emailOnly = ContactVCard.parse("BEGIN:VCARD\nEMAIL:example@example.invalid\nEND:VCARD").single()
        assertFalse(isRecoverableCard(unusable))
        assertTrue(isRecoverableCard(emailOnly))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnboundedFoldedPropertyBeforeImport() {
        ContactVCard.parse("BEGIN:VCARD\nPHOTO;ENCODING=B:abc\n " + "a".repeat(359_990) + "\n a\nEND:VCARD")
    }
}
