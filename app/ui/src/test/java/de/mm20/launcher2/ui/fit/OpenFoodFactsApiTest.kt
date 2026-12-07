package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OpenFoodFactsApiTest {
    @Test
    fun usesDeviceLanguageHostInsteadOfAlwaysGreek() {
        assertEquals("el.openfoodfacts.org", OpenFoodFactsApi.hostFor("el"))
        assertEquals("de.openfoodfacts.org", OpenFoodFactsApi.hostFor("de"))
        assertEquals("fr.openfoodfacts.org", OpenFoodFactsApi.hostFor("fr"))
        assertEquals("world.openfoodfacts.org", OpenFoodFactsApi.hostFor("en"))
        assertEquals("el", OpenFoodFactsApi.languageTag(Locale("el", "GR")))
        assertEquals("de", OpenFoodFactsApi.languageTag(Locale.GERMANY))
        val greek = OpenFoodFactsApi.searchUrl("μήλο", "el", localizedHost = true)
        assertTrue(greek.contains("el.openfoodfacts.org"))
        assertTrue(greek.contains("lc=el"))
        val english = OpenFoodFactsApi.searchUrl("apple", "en", localizedHost = false)
        assertTrue(english.contains("world.openfoodfacts.org"))
        assertFalse(english.contains("cc=gr"))
        val supplements = OpenFoodFactsApi.searchUrl("vitamin d", "en", localizedHost = false, supplements = true)
        assertTrue(supplements.contains("en:dietary-supplements"))
        assertTrue(UsdaFoods.searchUrl("apple").contains("api.nal.usda.gov"))
    }

    @Test
    fun mapsNativeFoodWordsToEnglishFallback() {
        assertEquals("apple", OpenFoodFactsApi.englishFallback("μήλο"))
        assertEquals("bread", OpenFoodFactsApi.englishFallback("brot"))
        assertEquals("milk", OpenFoodFactsApi.englishFallback("leche"))
        assertEquals("rice", OpenFoodFactsApi.englishFallback("riz"))
    }
}
