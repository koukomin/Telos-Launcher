package de.mm20.launcher2.ui.keyboard

/** The actual three displayed slots, also used to detect accessibility subtree changes. */
internal data class KeyboardStripCandidate(val word: String, val isTop: Boolean, val isVerbatim: Boolean)

internal fun visibleKeyboardCandidates(
    suggestions: List<String>,
    typedWord: String?,
): List<KeyboardStripCandidate?> {
    val top = suggestions.firstOrNull() ?: return emptyList()
    val typed = typedWord?.takeIf { it.isNotBlank() }
    val showVerbatim = typed != null &&
        typed.length >= 3 &&
        !top.equals(typed, ignoreCase = true) &&
        !top.startsWith(typed, ignoreCase = true) &&
        suggestions.none { it.equals(typed, ignoreCase = true) }
    return if (showVerbatim) {
        listOf(
            KeyboardStripCandidate(typed, isTop = false, isVerbatim = true),
            KeyboardStripCandidate(top, isTop = true, isVerbatim = false),
            suggestions.getOrNull(1)?.let { KeyboardStripCandidate(it, isTop = false, isVerbatim = false) },
        )
    } else {
        listOf(
            suggestions.getOrNull(1)?.let { KeyboardStripCandidate(it, isTop = false, isVerbatim = false) },
            KeyboardStripCandidate(top, isTop = true, isVerbatim = false),
            suggestions.getOrNull(2)?.let { KeyboardStripCandidate(it, isTop = false, isVerbatim = false) },
        )
    }
}
