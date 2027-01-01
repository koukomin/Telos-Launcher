package de.mm20.launcher2.ui.settings.main

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchMatchTest {

    @Test
    fun `greek query without tonos matches`() {
        assertTrue(settingsSearchMatches("ταπετσαρια", listOf("Appearance", "θέμα ταπετσαρία γραμματοσειρά")))
        assertTrue(settingsSearchMatches("ΓΡΑΜΜΑΤΟΣΕΙΡΑ", listOf("γραμματοσειρά")))
        assertTrue(settingsSearchMatches("ρυθμισεισ", listOf("Ρυθμίσεις")))
    }

    @Test
    fun `every word of a multi word query must match somewhere`() {
        assertTrue(settingsSearchMatches("dark theme", listOf("Appearance", "theme wallpaper dark light")))
        assertFalse(settingsSearchMatches("dark battery", listOf("Appearance", "theme wallpaper dark light")))
        assertTrue(settingsSearchMatches("  ", listOf("Appearance")))
        assertFalse(settingsSearchMatches("xyz", listOf("Appearance")))
    }
}
