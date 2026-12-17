package de.mm20.launcher2.ui.comms

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Uses local calendar days rather than fixed 24-hour intervals across daylight-saving changes. */
internal fun sameHistoryDay(first: Long, second: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
    val a = Calendar.getInstance(zone).apply { timeInMillis = first }
    val b = Calendar.getInstance(zone).apply { timeInMillis = second }
    return a.get(Calendar.ERA) == b.get(Calendar.ERA) && a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}

/** Match literal query terms without accents while retaining offsets in the original UTF-16 text. */
internal fun searchHighlightRanges(text: String, query: String): List<IntRange> {
    val folded = StringBuilder()
    val starts = mutableListOf<Int>()
    val ends = mutableListOf<Int>()
    var offset = 0
    while (offset < text.length) {
        val next = offset + Character.charCount(text.codePointAt(offset))
        val chunk = Normalizer.normalize(text.substring(offset, next), Normalizer.Form.NFD)
            .lowercase(Locale.ROOT).filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        chunk.forEach { c -> folded.append(c); starts.add(offset); ends.add(next) }
        offset = next
    }
    val words = Normalizer.normalize(query, Normalizer.Form.NFD).lowercase(Locale.ROOT)
        .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        .split(Regex("\\s+")).filter(String::isNotBlank)
    val ranges = mutableListOf<IntRange>()
    for (word in words) {
        var from = 0
        var literalMatch = false
        while (from < folded.length) {
            val index = folded.indexOf(word, from)
            if (index < 0) break
            ranges += starts[index] until ends[index + word.length - 1]
            literalMatch = true
            from = index + word.length
        }
        // For Greeklish and phonetic matches, highlight the matching word when no literal span exists.
        if (!literalMatch && word.any(Char::isLetterOrDigit)) {
            val matcher = de.mm20.launcher2.comms.search.TelosSearch.compile(word)
            Regex("[\\p{L}\\p{M}\\p{N}]+").findAll(text).forEach { match ->
                if (matcher.matches(match.value)) ranges += match.range
            }
        }
    }
    return ranges
}

@Composable
internal fun highlightedCommsText(text: String, query: String): AnnotatedString {
    val style = SpanStyle(color = MaterialTheme.colorScheme.onSecondary, background = MaterialTheme.colorScheme.secondary)
    return buildAnnotatedString {
        append(text)
        searchHighlightRanges(text, query).forEach { addStyle(style, it.first, it.last + 1) }
    }
}
