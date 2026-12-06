package de.mm20.launcher2.keepasstl

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepassKeyboardPolicyTest {
    @Test
    fun onlyCredentialEditorTypesAreAccepted() {
        val text = InputType.TYPE_CLASS_TEXT
        val number = InputType.TYPE_CLASS_NUMBER
        assertEquals(CredentialField.Username, credentialField(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertEquals(CredentialField.Username, credentialField(text or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT))
        assertEquals(CredentialField.Password, credentialField(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertEquals(CredentialField.Password, credentialField(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertNull(credentialField(text))
        assertNull(credentialField(number))
    }

    @Test
    fun onlyExplicitPackageBindingsAreTrusted() {
        assertEquals("com.example.app", matchedAndroidPackage(null, "androidapp://com.example.app", "app.telos"))
        assertEquals("com.example.app", matchedAndroidPackage("com.example.app", "https://example.com", "app.telos"))
        assertNull(matchedAndroidPackage(null, "https://com.example.app", "app.telos"))
        assertNull(matchedAndroidPackage("app.telos", null, "app.telos"))
    }

    @Test
    fun expiresAfterTwoMinutesAndStartsLockedAfterClearing() {
        val unlocked = KeyboardVaultSession.open(1_000L)
        assertTrue(unlocked.isUnlocked(120_999L))
        assertFalse(unlocked.isUnlocked(121_000L))
        assertFalse(KeyboardVaultSession().isUnlocked(2_000L))
    }
}
