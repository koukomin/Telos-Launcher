package de.mm20.launcher2.ui.launcher.sheets

import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetLabelSortTest {
    private data class Widget(val id: Int, val label: String)

    @Test fun readsEachLabelOnceAndPreservesCollatedOrderAndTies() {
        val items = listOf(Widget(1, "ζ"), Widget(2, "alpha"), Widget(3, "Alpha"),
            Widget(4, "éclair"), Widget(5, "alpha"), Widget(6, ""))
        val collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }
        val baseline = items.sortedWith { left, right -> collator.compare(left.label, right.label) }
        val loaded = mutableListOf<Int>()

        val result = sortByLoadedLabel(items, collator) { loaded += it.id; it.label }

        assertEquals(baseline, result)
        assertEquals(items.map { it.id }, loaded)
        assertEquals(listOf(2, 3, 5), result.filter { it.label.equals("alpha", ignoreCase = true) }.map { it.id })
    }

    @Test fun emptyListDoesNotLoadLabels() {
        val collator = Collator.getInstance(Locale.ROOT)
        val result = sortByLoadedLabel(emptyList<Widget>(), collator) { error("unexpected label load") }
        assertEquals(emptyList<Widget>(), result)
    }
}
