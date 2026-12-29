package de.mm20.launcher2.ui.media.stremio

private val firstRange = Regex("""bytes 0-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

// INVARIANT: a short partial response must not be reported as a complete stream buffer.
internal fun bufferTarget(code: Int, length: Long, range: String?, budget: Long): Long {
    require(budget > 0 && length != 0L)
    if (code == 200) return if (length < 0) budget else minOf(length, budget)
    require(code == 206)
    val match = requireNotNull(firstRange.matchEntire(range.orEmpty().trim()))
    val last = match.groupValues[1].toLong()
    val total = match.groupValues[2].let { if (it == "*") budget else it.toLong() }
    val expected = minOf(total, budget)
    require(expected > 0 && last == expected - 1 && (length < 0 || length == expected))
    return expected
}
