package de.mm20.launcher2.data.comms

import de.mm20.launcher2.comms.PhoneNumbers
import de.mm20.launcher2.ktx.PhoneNumberKey

internal enum class ContactHistoryMatch { Exact, Ambiguous, None }

/** Only a conservative identity can authorize deletion; loose matches stop the operation. */
internal fun contactHistoryMatch(
    numbers: List<String>,
    candidate: String,
    looseMatch: (String, String) -> Boolean = PhoneNumbers::match,
): ContactHistoryMatch {
    if (numbers.any { PhoneNumberKey.matches(it, candidate) }) return ContactHistoryMatch.Exact
    val candidateDigits = candidate.filter { it in '0'..'9' }
    val ambiguous = numbers.any { number ->
        val digits = number.filter { it in '0'..'9' }
        val possibleCountryPrefix = digits.length >= 7 && candidateDigits.length >= 7 &&
            (digits.endsWith(candidateDigits) || candidateDigits.endsWith(digits))
        possibleCountryPrefix || looseMatch(number, candidate)
    }
    return if (ambiguous) ContactHistoryMatch.Ambiguous else ContactHistoryMatch.None
}

/** Only numeric IDs read from the provider are used; an empty set never means delete all. */
internal fun contactCallHistorySelection(ids: List<Long>): String? {
    if (ids.isEmpty()) return null
    require(ids.all { it >= 0 })
    return "_id IN (${ids.distinct().joinToString(",")})"
}
