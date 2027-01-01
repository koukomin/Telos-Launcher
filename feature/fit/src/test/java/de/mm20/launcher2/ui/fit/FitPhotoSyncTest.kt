package de.mm20.launcher2.ui.fit

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FitPhotoSyncTest {

    @Test fun barcodeInputNormalisesAndGatesBadChecksum() {
        assertEquals("4006381333931", FitBarcodeInput.normalize("4006 3813 3393 1"))
        assertEquals("4006381333931", FitBarcodeInput.normalize("4006-3813-3393-1"))
        assertNull(FitBarcodeInput.normalize("4006381333932"))
        assertTrue(FitBarcodeInput.hasBadChecksum("4006381333932"))
        assertFalse(FitBarcodeInput.hasBadChecksum("4006381333931"))
        // Ordinary search text is never treated as a barcode.
        assertNull(FitBarcodeInput.normalize("greek yogurt"))
        assertFalse(FitBarcodeInput.hasBadChecksum("greek yogurt"))
        assertNull(FitBarcodeInput.normalize("12345"))
    }

    @Test fun csvRoundTripsExportAndDedupesByStableId() {
        val meal = LoggedMeal(
            name = "=2+2, \"quoted\"", calories = 250, protein = 10f, carbs = 20f, fat = 5f,
            category = "lunch", grams = 150, servingGrams = 150.0, day = "2026-12-15",
        )
        val parsed = FitDiaryCsv.parse(FitDiary.exportCsv(listOf(meal, meal)))
        assertEquals(0, parsed.skippedRows)
        assertEquals(1, parsed.meals.size)
        val imported = parsed.meals.single()
        assertEquals("=2+2, \"quoted\"", imported.name)
        assertEquals("2026-12-15", imported.day)
        assertEquals("lunch", imported.category)
        assertEquals(250, imported.calories)
        assertEquals(150.0, imported.servingGrams, 0.001)
        assertTrue(imported.id.startsWith("csv-"))
        // Re-importing the same file yields the same id, so restore adds nothing.
        assertEquals(imported.id, FitDiaryCsv.parse(FitDiary.exportCsv(listOf(meal))).meals.single().id)
    }

    @Test fun csvParsesCrLfAndMultilineQuotedNames() {
        val csv = "day,name,category,grams,kcal,protein,carbs,fat\r\n" +
            "2026-12-15,\"Soup, \"\"home\"\"\r\nmade\",dinner,300,180,9,20,6\r\n" +
            "2026-12-16,Tea,\"\",100,2,0,0,0\r\n"
        val parsed = FitDiaryCsv.parse(csv)
        assertEquals(0, parsed.skippedRows)
        assertEquals(listOf("Soup, \"home\"\r\nmade", "Tea"), parsed.meals.map { it.name })
        assertEquals("snack", parsed.meals.last().category)
    }

    @Test fun csvRejectsUnterminatedQuotedFieldRatherThanDroppingRows() {
        assertThrows(IllegalArgumentException::class.java) {
            FitDiaryCsv.parse("day,name,kcal\n2026-12-15,\"Soup,180\n")
        }
    }

    @Test fun csvImportSkipsInvalidRowsAndAcceptsAliases() {
        val csv = """
            date,food,type,grams,calories,protein,carbs,fat
            2026-12-15,Soup,dinner,300,180,9,20,6
            15/12/2026,Bad day,lunch,100,100,1,1,1
            2026-12-16,,lunch,100,100,1,1,1
            2026-12-16,Negative,lunch,100,-5,1,1,1
            2026-12-16,Unknown category,brunch,100,100,1,1,1
        """.trimIndent()
        val parsed = FitDiaryCsv.parse(csv)
        assertEquals(2, parsed.meals.size)
        assertEquals(3, parsed.skippedRows)
        assertEquals("snack", parsed.meals.last().category)
    }

    @Test fun csvImportRejectsMissingRequiredColumns() {
        assertThrows(IllegalArgumentException::class.java) {
            FitDiaryCsv.parse("day,name\n2026-12-15,Soup\n")
        }
    }

    @Test fun photoTextHintsKeepNamesAndDropNutrientRows() {
        val hints = FitPhotoTextHints.extract(
            """
            Greek Yogurt
            Energy 100 kcal
            Πρωτεΐνες 9 g
            5203159030651
            Greek Yogurt
            Feta Cheese
            """.trimIndent(),
        )
        assertEquals(listOf("Greek Yogurt", "Feta Cheese"), hints)
    }

    @Test fun photoMealKeepsBlankValuesUnknown() {
        val meal = photoMeal("Salad", "lunch", "2026-12-15", "250", "", "", "", "")
        assertNotNull(meal)
        assertEquals("photo", meal!!.source)
        assertEquals(250.0, meal.servingGrams, 0.001)
        assertTrue(meal.facts.orEmpty().isEmpty())
        val full = photoMeal("Salad", "lunch", "2026-12-15", "250", "320", "12", "30", "15")
        assertEquals(320, full!!.calories)
        assertEquals(12f, full.protein, 0.001f)
        // Invalid input never produces an entry.
        assertNull(photoMeal("", "lunch", "2026-12-15", "250", "320", "", "", ""))
        assertNull(photoMeal("Salad", "lunch", "2026-12-15", "0", "320", "", "", ""))
        assertNull(photoMeal("Salad", "lunch", "2026-12-15", "250", "many", "", "", ""))
    }

    @Test fun defaultRecognizerHonestlyReportsUnavailable() = runBlocking {
        // No model is bundled; the default must not invent candidates.
        assertSame(
            FitPhotoRecognition.Unavailable,
            UnavailableFitFoodPhotoRecognizer.recognize(
                org.robolectric.RuntimeEnvironment.getApplication(),
                android.net.Uri.parse("content://test/photo"),
            ),
        )
    }
}
