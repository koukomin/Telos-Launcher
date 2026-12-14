package de.mm20.launcher2.ui.media.docs

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentTypesTest {
    @Test fun opensExtensionlessPdfFromThePickerOrFromAnotherApp() {
        assertEquals("Invoice.pdf", DocumentTypes.resolveName("Invoice", null, "application/pdf"))
        assertEquals("Invoice.pdf", DocumentTypes.resolveName("Invoice", "APPLICATION/PDF; charset=binary", null))
    }

    @Test fun providerCanSupplyAnOfficeFormatWhenIntentTypeIsGeneric() {
        assertEquals(
            "Budget.xlsx",
            DocumentTypes.resolveName(
                "Budget",
                "*/*",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            ),
        )
    }

    @Test fun knownExtensionsAndGoogleDriveShortcutsStillWork() {
        assertEquals("notes.md", DocumentTypes.resolveName("notes.md", "application/pdf", null))
        assertEquals("Report.gdoc", DocumentTypes.resolveName("Report", "application/vnd.google-apps.document", null))
        assertEquals("Report.gdoc", DocumentTypes.resolveName("Report.gdoc", null, "application/pdf"))
        assertEquals("notes", DocumentTypes.resolveName("notes", null, "text/plain"))
    }
}
