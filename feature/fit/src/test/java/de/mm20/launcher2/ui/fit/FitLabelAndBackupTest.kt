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
