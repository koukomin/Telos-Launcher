package de.mm20.launcher2.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class KeyboardLanguageTest {
    @Test
    fun localizedLayoutsUseNativeLettersAndCommonAccents() {
        assertEquals("a", KeyboardLanguage.French.rows.first().first())
        assertTrue("ß" in KeyboardLanguage.German.extraPage.flatten())
        assertTrue("έ" in KeyboardLanguage.Greek.accents("ε"))
        assertTrue("ộ" in KeyboardLanguage.Vietnamese.accents("o"))
        assertTrue("ض" in KeyboardLanguage.Arabic.rows.flatten())
        assertTrue("क" in KeyboardLanguage.Hindi.rows.flatten())
        assertTrue("খ" in KeyboardLanguage.Bengali.extraPage.flatten())
        assertTrue("ฟ" in KeyboardLanguage.Thai.rows.flatten())
        assertEquals("İ", "i".uppercase(KeyboardLanguage.Turkish.locale))
    }

    @Test
    fun directLayoutLookupNeverClaimsToSupportCompositionLanguages() {
        assertEquals(KeyboardLanguage.PortugueseBrazil, KeyboardLanguage.directLayout("pt-BR"))
        listOf("zh", "zh-CN", "zh-TW", "ja", "ko").forEach { tag ->
            assertTrue(KeyboardLanguage.entries.any { it.tag == tag })
            assertNull(KeyboardLanguage.directLayout(tag))
        }
    }
}
