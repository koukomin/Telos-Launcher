package de.mm20.launcher2.ui.fit

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class FitImprovementsTest {
    @Test fun energyCoverageDistinguishesZeroFromMissing() {
        val meal = LoggedMeal(name = "Food", calories = 0, protein = 0f, carbs = 0f, fat = 0f, category = "snack")
        assertTrue(FitNutritionFacts.caloriesComplete(emptyList()))
        assertFalse(FitNutritionFacts.caloriesComplete(listOf(meal.copy(facts = emptyMap()))))
        assertTrue(FitNutritionFacts.caloriesComplete(listOf(meal.copy(facts = mapOf("kcal" to 0f)))))
        assertFalse(FitNutritionFacts.caloriesComplete(listOf(meal)))
        assertTrue(FitNutritionFacts.caloriesComplete(listOf(meal.copy(calories = 42))))
    }

    @Test fun labelMicronutrientsUseStableUnitsAndMissingRemainsMissing() {
        val labels = FitLabelParser.read("""
            Vitamin D 0.01 mg
            Βιταμίνη B12 2,5 μg
            Ασβέστιο 0,12 g
            Σίδηρος 2000 μg
            Sodium 0.3 g
        """.trimIndent(), 0)
        assertEquals(10f, labels.getValue("vd"), 0.001f)
        assertEquals(2.5f, labels.getValue("b12"), 0.001f)
        assertEquals(120f, labels.getValue("ca"), 0.001f)
        assertEquals(2f, labels.getValue("fe"), 0.001f)
        assertEquals(300f, labels.getValue("na"), 0.001f)
        assertFalse("salt" in labels)
        assertEquals(20f, FitLabelParser.per100(labels, FitLabelBasis.Serving, 50.0)!!.getValue("vd"), 0.001f)
    }

    @Test fun greekNamesAreRankedBeforeTranslatedMatches() {
        assertEquals(0, FitFoodMatching.score("ΓΑΛΑ", "γάλα"))
        assertEquals(1, FitFoodMatching.score("Γάλα αγελάδας", "γαλα"))
        assertEquals(2, FitFoodMatching.score("Milk", "γάλα"))
        assertEquals("water", OpenFoodFactsApi.englishFallback("νερο"))
        assertNull(FitFoodMatching.score("Cheese", "γάλα"))
    }

    @Test fun restoredOlderFoodEditorKeepsTypedAndPreviouslyKnownValues() {
        val restored = restoredFoodEditorValues(
            listOf("kcal", "protein", "ca", "vd"),
            listOf("125", ""),
            mapOf("kcal" to 80f, "protein" to 5f, "ca" to 50f),
            50.0,
        )
        assertEquals(listOf("125", "", "100", ""), restored)
    }

    @Test fun catalogCachePreservesRetrievalDatesAndDoesNotReplaceNewerValues() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val prefs = FitDiary.prefs(context)
        val original = FoodProduct(code = "12345678", product_name = "Milk", nutriments = Nutriments(energyKcal100g = 60f))
        val updated = original.copy(nutriments = Nutriments(energyKcal100g = 80f))
        try {
            prefs.edit().remove("recent_catalog_foods").remove("recent_catalog_foods_times").commit()
            FitCatalogCache.save(context, false, listOf(original))
            assertTrue(FitCatalogCache.readTimes(context, false).isEmpty())
            FitCatalogCache.save(context, false, listOf(original), mapOf("12345678" to 1000L))
            val logged = FitCatalogCache.read(context, false).single()
            FitCatalogCache.save(context, false, listOf(updated), mapOf("12345678" to 2000L))
            FitCatalogCache.save(context, false, listOf(original), mapOf("12345678" to 1000L))
            assertEquals(2000L, FitCatalogCache.readTimes(context, false)["12345678"])
            assertEquals(80f, FitNutritionFacts.known(FitCatalogCache.read(context, false).single())["kcal"]!!, 0f)
            assertEquals(60f, FitNutritionFacts.known(logged)["kcal"]!!, 0f)
        } finally {
            prefs.edit().remove("recent_catalog_foods").remove("recent_catalog_foods_times").commit()
        }
    }

    @Test fun explicitCatalogRefreshBypassesMemoryWithoutChangingPastDatesOnReuse() = runBlocking {
        var now = 1000L
        var requests = 0
        val product = FoodProduct(code = "12345678", product_name = "Milk")
        val cache = FitCatalogMemoryCache<String> { now }
        suspend fun get(force: Boolean) = cache.get("milk", force) { requests++; listOf(product) }
        assertEquals(1000L, get(false).checkedAt)
        now = 2000L
        assertEquals(1000L, get(false).checkedAt)
        assertEquals(1, requests)
        assertEquals(2000L, get(true).checkedAt)
        assertEquals(2, requests)
        assertEquals(2000L, get(false).checkedAt)
    }

    @Test fun cachePreservesNutritionAndWorkoutDraftSurvivesReload() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val prefs = FitDiary.prefs(context)
        val product = FoodProduct(code = "12345678", product_name = "Γάλα",
            nutriments = Nutriments(energyKcal100g = 60f, calcium100g = 0.12f, extra = mapOf("se" to 0.000004f)))
        try {
            FitCatalogCache.save(context, false, listOf(product))
            val cached = FitCatalogCache.read(context, false).single()
            assertEquals(60f, FitNutritionFacts.known(cached).getValue("kcal"), 0f)
            assertEquals(4f, FitNutritionFacts.known(cached).getValue("se"), 0.01f)
            val routine = FitRoutine(title = "Strength", moves = listOf(FitRoutineMove("Squat", 2, 8, 40.0)))
            val draft = FitWorkoutDraft.start(routine, emptyList(), 1000L)
            FitWorkoutDraftStore.save(context, draft.copy(sets = draft.sets.map { it.copy(done = true) }))
            assertTrue(FitWorkoutDraftStore.load(context)!!.sets.all { it.done })
            FitWorkoutDraftStore.clear(context, "different-id")
            assertNotNull(FitWorkoutDraftStore.load(context))
            FitWorkoutDraftStore.clear(context, draft.id)
            assertNull(FitWorkoutDraftStore.load(context))
        } finally {
            prefs.edit().remove("recent_catalog_foods").remove("recent_catalog_foods_times").remove("active_workout_draft").commit()
        }
    }
}
