package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsdaFoodsTest {
    @Test
    fun invalidNutrientRowsDoNotMaskValidValuesOrProduceNan() {
        val response = """
            {"foods":[{"description":"Food", "fdcId":12, "foodNutrients":[
              {"nutrientId":1003,"nutrientName":"Protein"},
              {"nutrientId":1003,"value":4.5},
              {"nutrientName":"Carbohydrate","value":"NaN"},
              {"nutrientName":"Carbohydrate","value":6.0},
              {"nutrientId":1004,"value":"Infinity"},
              {"nutrientId":1079,"value":0}
            ]}]}
        """.trimIndent()

        val nutrients = requireNotNull(UsdaFoods.parseResults(response).single().nutriments)
        assertEquals(4.5f, requireNotNull(nutrients.proteins100g), 0f)
        assertEquals(6f, requireNotNull(nutrients.carbohydrates100g), 0f)
        assertNull(nutrients.fat100g)
        assertEquals(0f, requireNotNull(nutrients.fiber100g), 0f)
    }

    @Test
    fun validValuesAndFoodIdentityRemainUnchanged() {
        val response = """
            {"foods":[{"description":"Beans", "fdcId":42, "brandOwner":"Brand", "foodNutrients":[
              {"nutrientId":1008,"value":120}, {"nutrientName":"Sodium","value":25}
            ]}]}
        """.trimIndent()
        val food = UsdaFoods.parseResults(response).single()
        assertEquals("usda:42", food.code)
        assertEquals("Beans", food.displayName())
        assertEquals("Brand", food.brands)
        assertEquals(120f, requireNotNull(food.nutriments?.energyKcal100g), 0f)
        assertEquals(0.025f, requireNotNull(food.nutriments?.sodium100g), 0.00001f)
    }
}
