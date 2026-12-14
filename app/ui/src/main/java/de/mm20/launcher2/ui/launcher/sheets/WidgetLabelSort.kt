package de.mm20.launcher2.ui.launcher.sheets

import java.text.Collator

/** Resolve each label once per sort while preserving the collator's stable ordering. */
internal fun <T> sortByLoadedLabel(items: List<T>, collator: Collator, label: (T) -> String): List<T> =
    items.map { it to label(it) }
        .sortedWith { left, right -> collator.compare(left.second, right.second) }
        .map { it.first }
