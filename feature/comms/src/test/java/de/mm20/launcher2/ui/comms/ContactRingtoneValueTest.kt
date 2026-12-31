package de.mm20.launcher2.ui.comms

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactRingtoneValueTest {
    @Test fun silentSelectionIsStoredAsTheProviderSilentValue() {
        assertEquals("", contactRingtoneValue(null))
    }

    @Test fun defaultAndCustomSelectionsKeepTheirUris() {
        assertEquals("content://settings/system/ringtone", contactRingtoneValue("content://settings/system/ringtone"))
        assertEquals("content://media/external/audio/media/42", contactRingtoneValue("content://media/external/audio/media/42"))
    }
}
