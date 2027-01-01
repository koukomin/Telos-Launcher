package de.mm20.launcher2.ui.keyboard

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

data class KeyboardHitKey(val letter: String, val bounds: Rect)

object TelosKeyboardHits {
    private val keys = java.util.concurrent.ConcurrentHashMap<String, Rect>()

    fun remember(letter: String, bounds: Rect) {
        keys[letter.lowercase()] = bounds
    }

    fun snapshot(): List<KeyboardHitKey> = keys.map { KeyboardHitKey(it.key, it.value) }

    /** Drop stale bounds, e.g. after a language or one-handed layout change. */
    fun clear() {
        keys.clear()
    }
}

/** Maps a glide path onto letter keys, then scores against the dictionary. */
object TelosKeyboardSwipe {
    fun lettersAlongPath(path: List<Offset>, keys: List<KeyboardHitKey>): String {
        if (path.size < 4 || keys.isEmpty()) return ""
        val visited = ArrayList<String>(8)
        for (point in path) {
            val hit = keys.firstOrNull { it.bounds.contains(point) } ?: continue
            val letter = hit.letter.lowercase()
            if (letter.length != 1 || !letter[0].isLetter()) continue
            if (visited.isEmpty() || visited.last() != letter) visited += letter
        }
        return visited.joinToString("")
    }

    fun recognize(
        path: List<Offset>,
        keys: List<KeyboardHitKey>,
        lang: KeyboardLanguage,
        privateMode: Boolean = false,
    ): String? {
        if (!TelosKeyboardAppearance.glideEnabled) return null
        val raw = lettersAlongPath(path, keys)
        if (raw.length < 2) return null
        val suggestions = TelosKeyboardDictionary.suggestions(raw, lang, privateMode)
        return suggestions.firstOrNull { it.length >= 2 } ?: raw.takeIf { it.length >= 3 }
    }
}

/**
 * Conservative autocorrect, Gboard-style: only a single obvious typo is
 * rewritten, never an unknown or merely unfinished word. The service is
 * expected to call [correctionFor] on space/punctuation and apply the result
 * as an undoable word edit; until then the toggle only stores the choice.
 */
object TelosAutoCorrect {

    fun correctionFor(word: String, lang: KeyboardLanguage, privateMode: Boolean = false): String? {
        if (!TelosKeyboardAppearance.autocorrectEnabled || privateMode) return null
        val trimmed = word.trim()
        if (trimmed.length < 3 || trimmed.any { !it.isLetter() }) return null
        // The dictionary only answers prefix/contains queries, so a near-miss
        // typo ("hone") never surfaces its correction ("home") directly.
        // Query short prefixes for candidates, and bail out if the word
        // itself is already known.
        val exact = TelosKeyboardDictionary.suggestions(trimmed, lang, privateMode)
        if (exact.any { it.equals(trimmed, ignoreCase = true) }) return null
        val candidates = (exact +
            TelosKeyboardDictionary.suggestions(trimmed.take(3), lang, privateMode) +
            TelosKeyboardDictionary.suggestions(trimmed.take(2), lang, privateMode)
            ).distinct()
        return correction(trimmed, candidates, lang)
    }

    /** Pure decision, kept separate so it can be unit-tested without prefs. */
    internal fun correction(word: String, candidates: List<String>, lang: KeyboardLanguage): String? {
        val lower = word.lowercase(lang.locale)
        // Already a known word (suggestions include exact matches): leave it.
        if (candidates.any { it.equals(word, ignoreCase = true) }) return null
        val best = candidates
            .filter { candidate ->
                candidate.length >= 3 &&
                    candidate.none { it.isWhitespace() } &&
                    // Same opening letter: a different start is a different word.
                    candidate.first().lowercaseChar() == lower.first()
            }
            .map { it to editDistance(lower, it.lowercase(lang.locale)) }
            .filter { (candidate, distance) ->
                when {
                    distance == 0 -> false
                    // Substitution/transposition typo, e.g. "hone" -> "home".
                    candidate.length == word.length -> distance <= 1
                    // Missing/extra letter only in longer words, so a short
                    // unfinished word ("hell") is never completed for the user.
                    word.length >= 5 -> distance <= 1
                    else -> false
                }
            }
            .minByOrNull { it.second }
            ?.first
            ?: return null
        // Preserve a capitalised first letter.
        return if (word.first().isUpperCase()) {
            best.replaceFirstChar { it.titlecase(lang.locale) }
        } else {
            best
        }
    }

    /** Levenshtein plus adjacent transposition ("teh" -> "the") as one edit. */
    internal fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var beforePrevious = IntArray(b.length + 1)
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val substitution = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(previous[j] + 1, current[j - 1] + 1, substitution)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, beforePrevious[j - 2] + 1)
                }
                current[j] = best
            }
            val recycled = beforePrevious
            beforePrevious = previous
            previous = current
            current = recycled
        }
        return previous[b.length]
    }
}
