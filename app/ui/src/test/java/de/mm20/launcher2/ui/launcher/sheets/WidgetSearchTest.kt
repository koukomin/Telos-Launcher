package de.mm20.launcher2.ui.launcher.sheets

import de.mm20.launcher2.search.ResultScore
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSearchTest {
    private data class Widget(val label: String, val pkg: String)

    @Test fun directMatchesAndMissingAppsKeepTheirExistingBehavior() {
        val widgets = listOf(
            Widget("weather clock", "missing"), Widget("today", "forecast"),
            Widget("tomorrow", "forecast"), Widget("moon", "missing"), Widget("sun", "missing"),
        )
        val calls = mutableListOf<String>()
        val result = filterAppWidgets(widgets, "weather", Widget::label, Widget::pkg) {
            calls += it
            if (it == "forecast") "weather service" else null
        }
        assertEquals(widgets.take(3), result)
        assertEquals(listOf("forecast", "missing", "missing"), calls)
    }

    @Test fun missingAppsCanBecomeAvailableAndEachSearchStartsWithFreshLabels() {
        val widgets = listOf(Widget("today", "weather"), Widget("tomorrow", "weather"))
        var calls = 0
        val result = filterAppWidgets(widgets, "weather", Widget::label, Widget::pkg) {
            calls++
            if (calls == 1) null else "weather service"
        }
        assertEquals(listOf(widgets[1]), result)
        assertEquals(2, calls)

        val next = filterAppWidgets(widgets, "weather", Widget::label, Widget::pkg) { "calendar" }
        assertEquals(emptyList<Widget>(), next)
    }

    @Test fun matchesPreviousScoresAndResolvesEachSuccessfulPackageOnce() {
        val widgets = List(300) { Widget("widget $it", "package${it % 10}") }
        val labels = (0 until 10).associate { "package$it" to if (it % 2 == 0) "weather service" else "calendar" }
        val expected = widgets.filter {
            it.label.contains("weather") || ResultScore.from("weather", listOf(it.label, labels.getValue(it.pkg))).score >= 0.8f
        }
        var loads = 0
        val actual = filterAppWidgets(widgets, "weather", Widget::label, Widget::pkg) { loads++; labels[it] }
        assertEquals(expected, actual)
        assertEquals(10, loads)
    }

    @Test fun greeklishStillFindsAppLabels() {
        val widgets = listOf(Widget("κλήσεις", "phone"))
        assertEquals(widgets, filterAppWidgets(widgets, "tilef", Widget::label, Widget::pkg) { "τηλέφωνο" })
    }
}
