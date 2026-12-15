package de.mm20.launcher2.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CloseOnRootBackStackTest {
    @Test
    fun childBackPopsAndRootBackRequestsClose() {
        val mediaTv = Any()
        val entries = mutableListOf(mediaTv, Any())
        var closed = 0
        val navigation = CloseOnRootBackStack(entries) { closed++ }

        navigation.removeLastOrNull()
        assertEquals(0, closed)
        assertEquals(listOf(mediaTv), entries)
        repeat(3) { navigation.removeLastOrNull() }
        assertEquals(3, closed)
        assertEquals(listOf(mediaTv), entries)
    }

    @Test
    fun explicitRouteReplacementStillWorks() {
        val entries = mutableListOf("media")
        var closed = false
        val navigation = CloseOnRootBackStack(entries) { closed = true }
        navigation.clear()
        navigation.add("television")
        navigation.add("settings")
        navigation.removeLastOrNull()
        assertEquals(listOf("television"), entries)
        assertEquals(false, closed)
    }
}
