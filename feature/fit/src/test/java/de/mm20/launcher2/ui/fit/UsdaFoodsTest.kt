package de.mm20.launcher2.ui.fit

import org.junit.Assert.*
import org.junit.Test

class UsdaFoodsTest {
    @Test
    fun scalesFoundationEnergyAndMicronutrientUnitsByPortion() {
        val product = UsdaFoods.decodeSearch("""
            {"foods":[{"fdcId":42,"description":"Test food","foodNutrients":[
                {"nutrientId":1062,"nutrientName":"Energy","unitName":"KJ","value":500},
                {"nutrientId":2047,"nutrientName":"Energy (Atwater General Factors)","unitName":"KCAL","value":117},
                {"nutrientId":1258,"unitName":"G","value":4},
                {"nutrientId":1093,"unitName":"MG","value":400},
                {"nutrientId":1106,"unitName":"UG","value":80},
                {"nutrientId":1087,"unitName":"MG","value":0},
                {"nutrientId":1162,"unitName":"G","value":500}
            ]}]}
        """.trimIndent()).single()
        val meal = FitNutritionFacts.meal(product, 50, "dinner")
        val facts = meal.facts.orEmpty()
        assertEquals(59, meal.calories)
        assertEquals(2f, facts.getValue("sat"), 0.01f)
        assertEquals(0.5f, facts.getValue("salt"), 0.01f)
        assertEquals(200f, facts.getValue("na"), 0.01f)
        assertEquals(40f, facts.getValue("va"), 0.01f)
        assertEquals(0f, facts.getValue("ca"), 0f)
        assertFalse(facts.containsKey("vc"))
    }

    @Test
    fun loggedCatalogFactsSurviveStorageAndResizingFromLibrary() {
        val meal = FitNutritionFacts.meal(
            FoodProduct(code = "usda:42", product_name = "Rice", nutriments = Nutriments(
                energyKcal100g = 101f, fiber100g = 0.5f, vitaminC100g = 0f, calcium100g = 0.09f,
            )),
            50, "dinner",
        )
        val restored = FitDiary.decodeMeals(FitDiary.encodeMeals(listOf(meal))).single()
        assertEquals(meal, restored)
        val relogged = FitNutritionFacts.resize(restored, 200, "lunch")
        val reloggedFacts = requireNotNull(relogged.facts)
        assertNotEquals(meal.id, relogged.id)
        assertEquals(202, relogged.calories)
        assertEquals(1f, reloggedFacts.getValue("fiber"), 0f)
        assertEquals(180f, relogged.micros.calciumMg, 0.01f)
        assertEquals(0f, reloggedFacts.getValue("vc"), 0f)
        assertFalse(reloggedFacts.containsKey("va"))
    }

    @Test
    fun legacyMealsKeepKnownFactsAndDoNotInventMissingFields() {
        val meal = FitDiary.decodeMeals("""[{"id":"a","name":"Rice","grams":150,"calories":200,"micros":{"ca":30}}]""").single()
        assertEquals(mapOf("kcal" to 200f, "ca" to 30f), FitNutritionFacts.known(meal))
        assertEquals(0f, meal.micros.vitaminAUg, 0f)
        assertEquals(0f, meal.fiber, 0f)
    }
}
