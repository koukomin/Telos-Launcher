package de.mm20.launcher2.preferences.ui

import org.junit.Assert.*
import org.junit.Test

class GridOverridesTest {
    @Test fun explicitEqualToDefaultIsStillAnOverride() {
        val override = GridOverrides(5, 48)
        assertTrue(override.enabled)
        assertEquals(override, override.withEnabled(true, 56))
        assertEquals(5, override.columns)
        assertEquals(48, override.iconSize)
    }

    @Test fun enablingKeepsInheritedColumnsIncludingAdaptiveDrawer() {
        val override = GridOverrides(null, null).withEnabled(true, 48)
        assertTrue(override.enabled)
        assertNull(override.columns)
        assertEquals(48, override.iconSize)
    }

    @Test fun enablingPreservesLegacyPartialOverrides() {
        val columnsOnly = GridOverrides(6, null)
        val iconOnly = GridOverrides(null, 40)
        assertEquals(columnsOnly, columnsOnly.withEnabled(true, 48))
        assertEquals(iconOnly, iconOnly.withEnabled(true, 48))
    }

    @Test fun disablingAtomicallyClearsBothExplicitFields() {
        val disabled = GridOverrides(5, 48).withEnabled(false, 56)
        assertFalse(disabled.enabled)
        assertNull(disabled.columns)
        assertNull(disabled.iconSize)
    }
}
