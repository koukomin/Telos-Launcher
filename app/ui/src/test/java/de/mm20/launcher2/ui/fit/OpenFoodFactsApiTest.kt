package de.mm20.launcher2.ui.fit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Locale

class OpenFoodFactsApiTest {
    @Test
    fun unavailableOpenFoodFactsDoesNotHideUsdaResults() = runBlocking {
        val usda = FoodProduct(code = "usda:1", product_name = "Apple")
        val results = OpenFoodFactsApi.searchCatalogs(
            localized = { throw java.io.IOException("unavailable") },
            world = { throw java.io.IOException("unavailable") },
            fallback = { throw java.io.IOException("unavailable") },
            secondary = { listOf(usda) },
        )
        assertEquals(listOf(usda), results)
    }

    @Test
    fun worldFallbackSurvivesSecondaryFailure() = runBlocking {
        val worldFood = FoodProduct(code = "123", product_name = "Bread")
        val results = OpenFoodFactsApi.searchCatalogs(
            localized = { throw java.io.IOException("unavailable") },
            world = { listOf(worldFood) },
            fallback = { fail("A successful world search should not use the fallback"); emptyList() },
            secondary = { throw java.io.IOException("unavailable") },
        )
        assertEquals(listOf(worldFood), results)
    }

    @Test
    fun cancellationStopsFurtherCatalogRequests() = runBlocking {
        var secondaryCalled = false
        try {
            OpenFoodFactsApi.searchCatalogs(
                localized = { throw CancellationException("cancelled") },
                world = { emptyList() },
                fallback = { emptyList() },
                secondary = { secondaryCalled = true; emptyList() },
            )
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertFalse(secondaryCalled)
        }
    }

    @Test
    fun cancellationAfterAProviderReturnsStopsFurtherRequests() = runBlocking {
        var secondaryCalled = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            OpenFoodFactsApi.searchCatalogs(
                localized = { currentCoroutineContext().cancel(); emptyList() },
                world = { emptyList() },
                fallback = { emptyList() },
                secondary = { secondaryCalled = true; emptyList() },
            )
        }
        job.join()
        assertFalse(secondaryCalled)
    }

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
