package de.mm20.launcher2.ui.fit

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FitRoadmapTest {
    @Test
    fun trendsKeepMissingDatesSeparateFromReportedZero() {
        assertEquals(listOf(LocalDate.parse("2026-12-13"), LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-15")),
            FitTrendData.dates(LocalDate.parse("2026-12-15"), 3))
        assertEquals(listOf(0 to 1, 3 to 4), FitTrendData.adjacent(listOf(0.0, 50.0, null, 25.0, 10.0)))
        assertTrue(FitTrendData.adjacent(listOf(null)).isEmpty())
    }

    @Test
    fun nutritionTrendsExcludePartialDaysFromAveragesButKeepTheirCoverage() {
        val reported = LoggedMeal(name = "Reported", calories = 100, protein = 5f, carbs = 0f, fat = 0f,
            category = "lunch", facts = mapOf("kcal" to 100f, "protein" to 5f))
        val unknown = reported.copy(name = "Unknown", facts = emptyMap())
        val zero = reported.copy(facts = mapOf("kcal" to 0f, "protein" to 0f))
        assertNull(FitTrendData.nutritionDay(emptyList(), "kcal"))
        assertEquals(FitNutritionDay(100.0, 1, 2), FitTrendData.nutritionDay(listOf(reported, unknown), "kcal"))
        assertFalse(FitTrendData.nutritionDay(listOf(reported, unknown), "protein")!!.complete)
        assertEquals(FitNutritionDay(null, 0, 1), FitTrendData.nutritionDay(listOf(unknown), "kcal"))
        assertEquals(FitNutritionDay(0.0, 1, 1), FitTrendData.nutritionDay(listOf(zero), "protein"))
        assertTrue(FitTrendData.nutritionDay(listOf(zero), "protein")!!.complete)
        assertEquals(418.4, FitTrendData.nutritionDay(listOf(reported), "kcal", 4.184)!!.total!!, 0.001)
    }

    @Test
    fun personalLabelsScaleToServingAndBackupRetainsExplicitZeros() {
        val barcode = personalBarcode(" 5203159030651 ")
        val food = personalFood(null, " Sample ", barcode, 50.0, mapOf("kcal" to 160f, "fiber" to 0f))
        assertEquals("Sample", food.name)
        assertEquals("5203159030651", food.catalogId)
        assertEquals(80, food.calories)
        assertEquals(0f, food.facts?.get("fiber"))
        assertNull(food.facts?.get("sugars"))
        assertNull(personalBarcode("28"))
        val history = listOf(FitMedEvent("test-med", "Example", "2026-12-15", FitMedOutcome.Skipped))
        val backup = FitBackup(foods = listOf(food), goals = FitGoals(calories = 2100), medicationHistory = history,
            water = mapOf("2026-12-15" to 250))
        assertEquals(backup, FitBackupCodec.decode(FitBackupCodec.encode(backup)))
        assertFalse(FitBackupCodec.encode(backup.copy(medicationHistory = emptyList())).contains("medicationHistory"))
    }

    @Test
    fun unsupportedBackupsAndRowsWithoutIdsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { FitBackupCodec.decode("""{"format":"telos-fit","version":2}""") }
        assertThrows(org.json.JSONException::class.java) {
            FitBackupCodec.decode("""{"format":"telos-fit","version":1,"meals":[{"name":"X"}]}""")
        }
    }

    @Test
    fun remindersResumeAtTheSameLocalTimeAfterTheDstGap() {
        val zone = ZoneId.of("Europe/Athens")
        val aroundMidnight = Instant.parse("2026-03-28T22:30:00Z")
        val due = FitMedicationReminder.next(aroundMidnight, zone, 3 * 60 + 30)
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), due)
        assertEquals(Instant.parse("2026-03-30T00:30:00Z"),
            FitMedicationReminder.next(due, zone, 3 * 60 + 30))
    }
}
