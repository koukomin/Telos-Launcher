package de.mm20.launcher2.ui.keyboard

/** A verified editor suffix and its replacement. No cursor offsets cross editor sessions. */
internal data class KeyboardWordEdit(val before: String, val after: String) {
    fun reverse() = KeyboardWordEdit(after, before)

    fun matches(textBeforeCursor: CharSequence?, hasSelection: Boolean): Boolean =
        !hasSelection && before.isNotEmpty() && textBeforeCursor?.toString() == before

    companion object {
        fun suggestion(prefix: String, word: String): KeyboardWordEdit? =
            if (prefix.isBlank() || word.isBlank()) null else KeyboardWordEdit(prefix, "$word ")
    }
}
