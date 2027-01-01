package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPrivacyPolicyTest {
    @Test
    fun unknownOrUnconfirmedStorageNeverEnablesLearning() {
        assertTrue(keyboardPrivacyActive(false, false, false, false))
        assertTrue(keyboardPrivacyActive(true, true, false, false))
    }

    @Test
    fun eitherStoredPrivacyOrPrivateEditorDisablesLearning() {
        assertTrue(keyboardPrivacyActive(true, false, true, false))
        assertTrue(keyboardPrivacyActive(true, false, false, true))
        assertFalse(keyboardPrivacyActive(true, false, false, false))
    }
}
