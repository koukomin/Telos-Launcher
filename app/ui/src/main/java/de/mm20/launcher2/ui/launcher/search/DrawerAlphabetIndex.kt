package de.mm20.launcher2.ui.launcher.search

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

internal data class DrawerLetter(val label: String, val appIndex: Int)

internal fun drawerInitial(label: String, locale: Locale): String? {
    val trimmed = label.trimStart()
    if (trimmed.isEmpty()) return null
    val codePoint = trimmed.codePointAt(0)
    if (!Character.isLetter(codePoint)) return "#"
    val uppercase = String(Character.toChars(codePoint)).uppercase(locale)
    return if (locale.language == "el") Normalizer.normalize(uppercase, Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() } else uppercase
}

/** Uses the actual display order, including frozen-app and profile ordering. */
internal fun indexDrawerInitials(initials: List<String?>, locale: Locale): List<DrawerLetter> {
    val first = linkedMapOf<String, Int>()
    initials.forEachIndexed { index, letter -> if (letter != null) first.putIfAbsent(letter, index) }
    val collator = Collator.getInstance(locale)
    return first.map { DrawerLetter(it.key, it.value) }.sortedWith { a, b ->
        when {
            a.label == "#" && b.label != "#" -> 1
            b.label == "#" && a.label != "#" -> -1
            else -> collator.compare(a.label, b.label)
        }
    }
}

internal fun drawerLetterRow(headerIndex: Int, appIndex: Int, columns: Int, list: Boolean, hasProfileHeader: Boolean): Int =
    headerIndex + 1 + (if (hasProfileHeader) 1 else 0) + if (list) appIndex else appIndex / columns.coerceAtLeast(1)


internal fun currentDrawerInitial(
    initials: List<String?>,
    firstAppRow: Int,
    visibleAppRow: Int,
    columns: Int,
    list: Boolean,
): String? {
    val row = visibleAppRow - firstAppRow
    if (row < 0) return null
    return initials.getOrNull(row * (if (list) 1 else columns.coerceAtLeast(1)))
}
