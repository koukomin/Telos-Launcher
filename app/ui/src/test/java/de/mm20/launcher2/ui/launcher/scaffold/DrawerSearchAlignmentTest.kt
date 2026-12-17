package de.mm20.launcher2.ui.launcher.scaffold

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerSearchAlignmentTest {
    @Test fun startAndEndRespectLayoutDirection() {
        val item = IntSize(100, 40)
        val space = IntSize(500, 300)
        assertEquals(0, drawerSearchAlignment(true, true, true).align(item, space, LayoutDirection.Ltr).x)
        assertEquals(400, drawerSearchAlignment(true, true, true).align(item, space, LayoutDirection.Rtl).x)
        assertEquals(400, drawerSearchAlignment(true, false, false).align(item, space, LayoutDirection.Ltr).x)
        assertEquals(0, drawerSearchAlignment(true, false, false).align(item, space, LayoutDirection.Rtl).x)
        assertEquals(260, drawerSearchAlignment(true, false, false).align(item, space, LayoutDirection.Ltr).y)
        assertEquals(200, drawerSearchAlignment(false, true, true).align(item, space, LayoutDirection.Ltr).x)
    }
}
