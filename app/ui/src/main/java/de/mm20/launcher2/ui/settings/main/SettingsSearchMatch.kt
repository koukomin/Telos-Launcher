package de.mm20.launcher2.ui.settings.main

import java.text.Normalizer
import java.util.Locale

/**
 * Settings search matching: case- and diacritic-insensitive (Greek users routinely type without
 * tonos, e.g. "ταπετσαρια" for "ταπετσαρία"), and every word of a multi-word query must match
 * somewhere in the fields ("dark theme" finds Appearance even though no field contains the phrase).
 */
internal fun normalizeSettingsSearchText(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        .replace('ς', 'σ')

internal fun settingsSearchMatches(query: String, fields: List<String>): Boolean {
    val tokens = normalizeSettingsSearchText(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    val haystack = fields.joinToString(" ") { normalizeSettingsSearchText(it) }
    return tokens.all { it in haystack }
}
