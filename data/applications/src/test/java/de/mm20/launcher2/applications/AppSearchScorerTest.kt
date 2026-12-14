package de.mm20.launcher2.applications

import de.mm20.launcher2.search.ResultScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchScorerTest {
    @Test fun typedPrefixKeepsItsRankOverNormalizedOnlyExactMatch() {
        val primary = listOf("hello", "world")
        val expected = ResultScore.from("hel", primary)
        val actual = AppSearchScorer("hel", "world").score(primary, emptyList())
        assertTrue(actual.isPrefix)
        assertEquals(expected, actual)
    }

    @Test fun transliteratedQueryFindsLabelsWhenTypedQueryDoesNot() {
        val primary = listOf("tokyo tower")
        assertTrue(ResultScore.from("東京", primary).score < ResultScore.MATCH_THRESHOLD)
        assertTrue(AppSearchScorer("東京", "tokyo").score(primary, emptyList()).isPrefix)
    }
}
