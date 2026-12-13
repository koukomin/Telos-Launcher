package de.mm20.launcher2.ui.ermis

import androidx.compose.ui.text.input.KeyboardType
import de.mm20.launcher2.ui.keyboard.keyPreviewFor
import org.junit.Assert.*
import org.junit.Test

class ErmisPasswordInputTest {
    @Test fun passwordFieldSignalsPasswordAndDisablesAutocorrect() {
        val options = ermisPasswordKeyboardOptions()
        assertEquals(KeyboardType.Password, options.keyboardType)
        assertEquals(false, options.autoCorrectEnabled)
    }
    @Test fun privateKeyboardDoesNotShowPressedCharacters() {
        assertNull(keyPreviewFor(true, "a"))
        assertEquals("a", keyPreviewFor(false, "a"))
    }
}
