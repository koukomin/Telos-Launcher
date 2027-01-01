package de.mm20.launcher2.ui.fit

import org.junit.Assert.*
import org.junit.Test
import java.net.URLDecoder
import java.util.Locale

class OpenFoodFactsApiTest {
    @Test
    fun usesDeviceLanguageAndKeepsSupplementFilterSeparateFromUserText() {
        assertEquals("el", OpenFoodFactsApi.languageTag(Locale("el", "GR")))
        assertEquals("de", OpenFoodFactsApi.languageTag(Locale.GERMANY))
        val greek = OpenFoodFactsApi.searchUrl("μήλο", "el")
        assertTrue(greek.startsWith("https://search.openfoodfacts.org/search"))
        assertTrue(greek.contains("langs=el,en"))
        assertTrue(URLDecoder.decode(greek, "UTF-8").contains("q=μήλο"))
        val supplements = OpenFoodFactsApi.searchUrl("vitamin d", "en", supplements = true)
        assertTrue(URLDecoder.decode(supplements, "UTF-8").contains("categories:\"en:dietary-supplements\""))
        assertTrue(OpenFoodFactsApi.barcodeUrl("12345678").contains("/product/12345678.json"))
    }

    @Test
    fun mapsNativeFoodWordsToEnglishFallback() {
        assertEquals("apple", OpenFoodFactsApi.englishFallback("μήλο"))
        assertEquals("bread", OpenFoodFactsApi.englishFallback("brot"))
        assertEquals("milk", OpenFoodFactsApi.englishFallback("leche"))
        assertEquals("rice", OpenFoodFactsApi.englishFallback("riz"))
    }

    @Test
    fun englishFallbackMatchesWholeWordsOnly() {
        // Substring matching turned "protein" into egg and "pancake" into bread.
        assertNull(OpenFoodFactsApi.englishFallback("protein"))
        assertNull(OpenFoodFactsApi.englishFallback("pancake"))
        assertEquals("whey", OpenFoodFactsApi.englishFallback("whey protein"))
        assertEquals("egg", OpenFoodFactsApi.englishFallback("egg white"))
        assertEquals("apple", OpenFoodFactsApi.englishFallback("red apple"))
        assertNull(OpenFoodFactsApi.englishFallback("eggplant"))
        assertEquals("apple", OpenFoodFactsApi.englishFallback("κόκκινο μήλο"))
    }

    @Test
    fun searchHitUsesLocalizedNameAndPreservesZeroAndMissingAmounts() {
        val hit = OpenFoodFactsApi.decodeSearch("""
            {"hits":[{"code":"12345678","product_name":"Milk","product_name_el":"Γάλα","brands":["xx:example-brand"],
            "nutriments":{"energy-kj_100g":418.4,"sugars_100g":0,"saturated-fat_100g":2,"calcium_100g":0.12,"selenium_100g":0.000004}}]}
        """.trimIndent(), "el").single()
        assertEquals("Γάλα", hit.displayName())
        assertEquals("example brand", hit.brands)
        val portion = FitNutritionFacts.portion(hit.nutriments, 50)
        assertEquals(50f, portion.getValue("kcal"), 0.01f)
        assertEquals(0f, portion.getValue("sugars"), 0f)
        assertEquals(1f, portion.getValue("sat"), 0f)
        assertEquals(60f, portion.getValue("ca"), 0.01f)
        assertEquals(2f, portion.getValue("se"), 0.01f)
        assertFalse(portion.containsKey("fiber"))
    }
}
