package de.mm20.launcher2.ui.keyboard

/** A verified editor suffix and its replacement. No cursor offsets cross editor sessions. */
data class KeyboardWordEdit(val before: String, val after: String) {
    fun reverse() = KeyboardWordEdit(after, before)

    fun matches(textBeforeCursor: CharSequence?, hasSelection: Boolean): Boolean =
        !hasSelection && before.isNotEmpty() && textBeforeCursor?.toString() == before

    companion object {
        fun suggestion(prefix: String, word: String): KeyboardWordEdit? =
            if (prefix.isBlank() || word.isBlank()) null else KeyboardWordEdit(prefix, "$word ")
    }
}


/** Length in UTF-16 code units for a backward word-delete gesture. */
internal fun keyboardPreviousWordLength(tail: String): Int {
    var end = tail.length
    fun previous(): Int = tail.codePointBefore(end)
    fun retreat() { end -= Character.charCount(previous()) }
    while (end > 0 && Character.isWhitespace(previous())) retreat()
    val wordEnd = end
    fun part(cp: Int): Boolean = Character.isLetterOrDigit(cp) ||
        Character.getType(cp) in setOf(Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt())
    while (end > 0 && part(previous())) retreat()
    if (end == wordEnd && end > 0) retreat()
    return tail.length - end
}
