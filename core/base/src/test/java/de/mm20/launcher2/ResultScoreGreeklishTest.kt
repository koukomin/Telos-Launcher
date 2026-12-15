package de.mm20.launcher2

import de.mm20.launcher2.search.ResultScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultScoreGreeklishTest {
    @Test
    fun greeklishFindsGreekLabels() {
        assertTrue(ResultScore.from("tilefono", listOf("Τηλέφωνο")).score >= ResultScore.MATCH_THRESHOLD)
        assertTrue(ResultScore.from("anazitisi", listOf("Αναζήτηση")).score >= ResultScore.MATCH_THRESHOLD)
        assertTrue(ResultScore.from("kalhmera", listOf("Καλημέρα")).score >= ResultScore.MATCH_THRESHOLD)
        assertTrue(ResultScore.from("emfanisi", listOf("Εμφάνιση")).score >= ResultScore.MATCH_THRESHOLD)
    }

    @Test
    fun englishStillMatches() {
        assertTrue(ResultScore.from("wifi", listOf("Wi-Fi")).score >= ResultScore.MATCH_THRESHOLD)
        assertTrue(ResultScore.from("Phone", listOf("Phone")).score >= ResultScore.MATCH_THRESHOLD)
    }

    @Test
    fun englishAliasFindsLocalizedLabel() {
        val maps = ResultScore.from("maps", listOf("Χάρτες"), listOf("Maps"))
        assertTrue(maps.isExact || maps.isPrefix)
        assertTrue(maps.score >= ResultScore.MATCH_THRESHOLD)
    }

    @Test
    fun typedSpellingRanksAboveGreeklishFold() {
        val typed = ResultScore.from("set", listOf("Settings", "Ρυθμίσεις"))
        val folded = ResultScore.from("set", listOf("Ρυθμίσεις"))
        assertTrue(typed.score >= folded.score)
        assertTrue(typed.isPrefix)
    }

    @Test
    fun literalExactMatchesKeepTheirOriginalTierAndSimilarity() {
        val primary = ResultScore.from("PhOnE", listOf("Phone"), listOf("phone"))
        assertTrue(primary.isExact)
        assertTrue(primary.isPrimary)
        assertEquals(10f, primary.score, 0f)
        assertEquals(1f, primary.similarity, 0f)

        val alias = ResultScore.from("maps", listOf("Χάρτες"), listOf("Maps"))
        assertTrue(alias.isExact)
        assertFalse(alias.isPrimary)
        assertEquals(9f, alias.score, 0f)
        assertEquals(1f, alias.similarity, 0f)

        val punctuation = ResultScore.from("wi-fi", listOf("wifi"))
        assertTrue(punctuation.isExact)
        assertTrue(punctuation.isPrimary)
    }

    @Test
    fun nonExactQueriesStillFindGreekAndGreeklish() {
        val greek = ResultScore.from("τηλεφ", listOf("Τηλέφωνο"))
        val greeklish = ResultScore.from("tilef", listOf("Τηλέφωνο"))
        assertTrue(greek.score >= ResultScore.MATCH_THRESHOLD)
        assertTrue(greeklish.score >= ResultScore.MATCH_THRESHOLD)
    }

    @Test
    fun preparedQueryCanRankDifferentResultsWithoutChangingMatchRules() {
        val wifi = ResultScore.prepare("wi-fi")
        val exact = wifi.score(listOf("WiFi"))
        val prefix = wifi.score(listOf("WiFiSettings"))
        val secondary = wifi.score(listOf("Δίκτυο"), listOf("wifi"))
        assertTrue(exact.isExact && exact.isPrimary)
        assertTrue(prefix.isPrefix && prefix.isPrimary)
        assertTrue(secondary.isExact && !secondary.isPrimary)
        assertTrue(exact.score > secondary.score && secondary.score > prefix.score)

        val greeklish = ResultScore.prepare("tilef")
        assertTrue(greeklish.score(listOf("Τηλέφωνο")).score >= ResultScore.MATCH_THRESHOLD)
        assertTrue(greeklish.score(listOf("Tilefon service")).isPrefix)
        assertEquals(ResultScore.Zero, ResultScore.prepare("  ").score(listOf("anything")))
    }

    @Test
    fun greeklishToGreekHelpsNetworkQueries() {
        assertTrue(de.mm20.launcher2.search.GreekFold.hasGreek(de.mm20.launcher2.search.GreekFold.greeklishToGreek("athina")))
    }
}
