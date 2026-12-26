package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.model.RadioStation
import java.text.Normalizer
import java.util.Locale

/**
 * Pure matching and ranking helpers for refreshing stale or broken radio station URLs.
 *
 * INVARIANT: Name matching compares whole normalized tokens (never arbitrary substrings),
 * so "Off Radio" matches "Off Radio - Athens" or "OffRadio" without ever matching
 * unrelated stations such as "Kamonoff Radio".
 */
object RadioStreamMatcher {
    private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val nonWord = Regex("[^\\p{L}\\p{Nd}]+")
    private val trailingNoise = Regex("(?:\\s*[-|/–—:]\\s*.*$|\\s+\\d{2,3}(?:[.,]\\d)?\\s*(?:fm|mhz)?$)", RegexOption.IGNORE_CASE)

    /** Lowercased, accent-stripped, whitespace-collapsed station name. */
    fun normalizeName(name: String): String {
        val nfd = Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
        val noMarks = combiningMarks.replace(nfd, "")
        return nonWord.replace(noMarks.lowercase(Locale.ROOT), " ").trim()
    }

    /** Strips location/frequency suffixes (e.g. "Off Radio - Athens" -> "Off Radio") for broader fallback lookup. */
    fun baseSearchName(name: String): String {
        val stripped = trailingNoise.replace(name.trim(), "").trim()
        return if (stripped.length >= 3) stripped else name.trim()
    }

    /**
     * True when [candidateName] refers to the same station as [savedName].
     * Prevents false positives like "Off Radio" matching "Kamonoff Radio".
     */
    fun namesMatch(savedName: String, candidateName: String): Boolean {
        val a = normalizeName(savedName)
        val b = normalizeName(candidateName)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val compactA = a.replace(" ", "")
        val compactB = b.replace(" ", "")
        if (compactA.length >= 4 && compactA == compactB) return true

        val tokensA = a.split(' ').filter { it.isNotEmpty() }
        val tokensB = b.split(' ').filter { it.isNotEmpty() }
        val (shorter, longer) = if (tokensA.size <= tokensB.size) tokensA to tokensB else tokensB to tokensA

        // Require the shorter name to match as a contiguous token prefix of the longer name
        // (e.g., ["off", "radio"] is a prefix of ["off", "radio", "athens"]).
        if (shorter.size >= 2 || (shorter.size == 1 && shorter[0].length >= 4)) {
            if (longer.size >= shorter.size && longer.subList(0, shorter.size) == shorter) {
                return true
            }
        }
        // Also handle compact brand prefix like "offradio" vs "off radio athens"
        if (compactA.length >= 5 && compactB.startsWith(compactA) && tokensB.firstOrNull()?.let { compactA.startsWith(it) } == true) {
            return true
        }
        if (compactB.length >= 5 && compactA.startsWith(compactB) && tokensA.firstOrNull()?.let { compactB.startsWith(it) } == true) {
            return true
        }
        return false
    }

    /**
     * Collects and ranks candidate stream URLs for [saved] from a direct UUID lookup and name search matches.
     * Direct UUID matches come first, followed by HTTPS-preferred name matches; invalid or excluded URLs are omitted.
     */
    fun selectCandidateUrls(
        saved: RadioStation,
        uuidMatch: RadioStation?,
        searchMatches: List<RadioStation>,
        excludeUrls: Set<String> = emptySet(),
    ): List<String> {
        val result = LinkedHashSet<String>()
        fun addIfValid(url: String) {
            val trimmed = url.trim()
            if (trimmed.isNotEmpty() && trimmed !in excludeUrls && RadioArchives.validStream(trimmed)) {
                result.add(trimmed)
            }
        }

        uuidMatch?.let { match ->
            addIfValid(match.streamUrl)
            match.alternateStreams.forEach(::addIfValid)
        }

        val matching = searchMatches.filter { candidate ->
            candidate.id == saved.id || namesMatch(saved.name, candidate.name)
        }
        // Prefer HTTPS streams first while keeping API popularity/quality ordering within each bucket.
        val (httpsMatches, httpMatches) = matching.partition { it.streamUrl.trim().startsWith("https://", ignoreCase = true) }
        (httpsMatches + httpMatches).forEach { candidate ->
            addIfValid(candidate.streamUrl)
            candidate.alternateStreams.forEach(::addIfValid)
        }

        return result.toList()
    }

    /**
     * Produces an updated [RadioStation] with [newPrimaryUrl] and up to [MAX_ALTERNATES] fallback URLs,
     * preserving user-edited name, logo, and playback history metadata.
     */
    fun mergeUpdatedUrls(
        saved: RadioStation,
        newPrimaryUrl: String,
        discoveredUrls: List<String>,
        keepPreviousAsAlternate: Boolean = false,
    ): RadioStation {
        val primary = newPrimaryUrl.trim()
        val alts = LinkedHashSet<String>()
        for (url in discoveredUrls) {
            val trimmed = url.trim()
            if (trimmed.isNotEmpty() && trimmed != primary && RadioArchives.validStream(trimmed)) {
                alts.add(trimmed)
            }
        }
        if (keepPreviousAsAlternate) {
            val prev = saved.streamUrl.trim()
            if (prev.isNotEmpty() && prev != primary && RadioArchives.validStream(prev)) {
                alts.add(prev)
            }
        }
        for (existingAlt in saved.alternateStreams) {
            val trimmed = existingAlt.trim()
            if (trimmed.isNotEmpty() && trimmed != primary && RadioArchives.validStream(trimmed)) {
                alts.add(trimmed)
            }
        }
        return saved.copy(
            streamUrl = primary,
            alternateStreams = alts.take(MAX_ALTERNATES),
        )
    }

    private const val MAX_ALTERNATES = 4
}
