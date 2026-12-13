package de.mm20.launcher2.ui.component

import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.*
import org.junit.Test

class VirtualTabHistoryTest {
    @Test
    fun visitsAreReversedAndReselectingDoesNotAddHistory() {
        val selected = mutableStateOf(0)
        val entries = mutableStateOf(arrayListOf<Int>())
        val change = mutableStateOf<(Int) -> Unit>({ selected.value = it })
        val history = VirtualTabHistory(entries, selected, change)
        history.select(0)
        assertFalse(history.canGoBack)
        history.select(1)
        history.select(2)
        history.select(1)
        for (expected in listOf(2, 1, 0)) {
            assertTrue(history.back())
            assertEquals(expected, selected.value)
        }
        assertFalse(history.back())
    }

    @Test
    fun nestedHistoryIsHandledBeforeParentAndOnlyForActiveRoute() {
        val dispatcher = VirtualTabBackDispatcher()
        val visits = mutableListOf<String>()
        dispatcher.register("route") { visits.add("parent"); true }
        val child = dispatcher.register("route") { visits.add("child"); true }
        assertFalse(dispatcher.back("other"))
        assertTrue(dispatcher.back("route"))
        dispatcher.unregister(child)
        assertTrue(dispatcher.back("route"))
        assertEquals(listOf("child", "parent"), visits)
    }
}
