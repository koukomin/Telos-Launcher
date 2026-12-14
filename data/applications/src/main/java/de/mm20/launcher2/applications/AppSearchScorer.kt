package de.mm20.launcher2.applications

import de.mm20.launcher2.search.ResultScore

/** Preserve typed matches while allowing the configured transliterator to find additional apps. */
internal class AppSearchScorer(query: String, normalizedQuery: String) {
    private val typed = ResultScore.prepare(query)
    private val normalized = ResultScore.prepare(normalizedQuery)

    fun score(primary: List<String>, secondary: List<String>): ResultScore {
        val typedScore = typed.score(primary, secondary)
        return if (typedScore.score >= ResultScore.MATCH_THRESHOLD) typedScore
        else normalized.score(primary, secondary)
    }
}
