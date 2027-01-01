package de.mm20.launcher2.ui.fit

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FitLabelAndBackupTest {
    @Test fun labelColumnsAreDistinctAndPortionsNeedAGramWeight() {
        val text = """
            Ενέργεια 418 kJ 100 kcal 209 kJ 50 kcal
            Λιπαρά 3,5 g 1,75 g
            εκ των οποίων κορεσμένα 2 g 1 g
            Σάκχαρα 8 g 4 g
            Salt 300 mg 150 mg
            Sodium 20 mg 10 mg
            Fibre 3 g
        """.trimIndent()
        val first = FitLabelParser.read(text, 0)
        val serving = FitLabelParser.read(text, 1)
        assertEquals(mapOf("kcal" to 100f, "fat" to 3.5f, "sat" to 2f, "sugars" to 8f, "salt" to 0.3f, "na" to 20f, "fiber" to 3f), first)
        assertEquals(mapOf("kcal" to 50f, "fat" to 1.75f, "sat" to 1f, "sugars" to 4f, "salt" to 0.15f, "na" to 10f), serving)
        assertNull(FitLabelParser.per100(serving, FitLabelBasis.Serving, null))
        assertNull(FitLabelParser.per100(serving, FitLabelBasis.Milliliters, 0.0))
        assertEquals(first - "fiber", FitLabelParser.per100(serving, FitLabelBasis.Serving, 50.0))
    }

    @Test fun energyUsesKilojoulesOnlyWhenCaloriesAreMissing() {
        val parsed = FitLabelParser.read("Energy 418.4 kJ\nDietary fiber 0 g\nProtein illegible", 0)
        assertEquals(100f, parsed.getValue("kcal"), 0.001f)
        assertEquals(0f, parsed.getValue("fiber"), 0f)
        assertFalse("protein" in parsed)
        assertEquals(mapOf("kcal" to 180f), FitLabelParser.read("Calories 180", 0))
    }

    @Test fun greekLabelRowsWithFinalSigmaParse() {
        val parsed = FitLabelParser.read("Υδατάνθρακες 20 g\nΠρωτεΐνες 5 g\nΣίδηρος 2 mg", 0)
        assertEquals(20f, parsed.getValue("carbs"), 0f)
        assertEquals(5f, parsed.getValue("protein"), 0f)
        assertEquals(2f, parsed.getValue("fe"), 0f)
    }

    @Test fun barcodeCheckDigitIsValidated() {
        assertTrue(validBarcodeChecksum("4006381333931"))
        assertFalse(validBarcodeChecksum("4006381333932"))
        assertFalse(validBarcodeChecksum("123"))
    }

    @Test fun csvExportQuotesTextAndNeutralisesFormulas() {
        val meal = LoggedMeal(name = "=2+2, \"quoted\"", calories = 10, protein = 1f, carbs = 2f,
            fat = 3f, category = "snack", day = "2026-12-15")
        val csv = FitDiary.exportCsv(listOf(meal))
        assertTrue(csv.contains("\"'=2+2, \"\"quoted\"\"\""))
    }

    @Test fun adaptiveExpenditureDividesByRealWeighInSpan() {
        val intake = mapOf("2026-12-01" to 2000, "2026-12-02" to 2000)
        // 1 kg over 30 days is ~257 kcal/day, not 7700/2.
        val estimate = FitDiary.adaptiveExpenditure(intake, listOf("2026-11-02" to 81f, "2026-12-02" to 80f))
        assertTrue(estimate in 2200..2300)
    }

    @Test fun encryptedBackupAuthenticatesBeforeExposingPayloadAndPlainBackupStillReads() {
        val legacy = FitBackupCodec.encode(FitBackup(water = mapOf("2026-12-15" to 500)))
        val password = "correct horse".toCharArray()
        val locked = FitBackupEncryption.encrypt(legacy, password)
        assertFalse(FitBackupEncryption.isEncrypted(legacy))
        assertTrue(FitBackupEncryption.isEncrypted(locked))
        assertFalse(locked.contains("2026-12-15"))
        assertEquals(legacy, FitBackupEncryption.decrypt(locked, password))
        assertNotEquals(locked, FitBackupEncryption.encrypt(legacy, password))
        assertTrue(runCatching { FitBackupEncryption.decrypt(locked, "wrong password".toCharArray()) }.isFailure)
        val broken = JSONObject(locked).apply {
            val ciphertext = getString("ciphertext")
            put("ciphertext", (if (ciphertext[0] == 'A') "B" else "A") + ciphertext.drop(1))
        }.toString()
        assertTrue(runCatching { FitBackupEncryption.decrypt(broken, password) }.isFailure)
        assertEquals(500, FitBackupCodec.decode(legacy).water["2026-12-15"])
    }
}
