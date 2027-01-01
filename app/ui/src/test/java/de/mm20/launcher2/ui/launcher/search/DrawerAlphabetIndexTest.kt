package de.mm20.launcher2.ui.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class DrawerAlphabetIndexTest {

    @Test
    fun `greek tonos is stripped from the initial`() {
        assertEquals("Α", drawerInitial("Άλφα", Locale("el")))
        assertEquals("Ω", drawerInitial("Ώρα", Locale("el")))
        assertEquals("#", drawerInitial("123 App", Locale("el")))
        assertNull(drawerInitial("   ", Locale("el")))
    }

    @Test
    fun `current initial scans the visible grid row`() {
        val initials = listOf("Α", "Α", null, "Β", "Β", "Γ")
        // Row 0 starts with Α; row 1 (visible row 1, 3 columns) starts with Β.
        assertEquals("Α", currentDrawerInitial(initials, firstAppRow = 0, visibleAppRow = 0, columns = 3, list = false))
        assertEquals("Β", currentDrawerInitial(initials, firstAppRow = 0, visibleAppRow = 1, columns = 3, list = false))
        // A row whose first cell is blank still reports that row's first real initial.
        val blankFirst = listOf("Α", "Α", "Α", null, "Β", "Β")
        assertEquals("Β", currentDrawerInitial(blankFirst, firstAppRow = 0, visibleAppRow = 1, columns = 3, list = false))
        assertNull(currentDrawerInitial(initials, firstAppRow = 2, visibleAppRow = 1, columns = 3, list = false))
        assertNull(currentDrawerInitial(initials, firstAppRow = 0, visibleAppRow = 9, columns = 3, list = false))
    }
}
