package de.mm20.launcher2.preferences

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerSearchPreferenceTest {
    @Test fun oldGridSettingsDefaultToEndEdge() {
        val settings = Json.decodeFromString<GridGroup>("""{"drawerFullWidth":true}""")
        assertTrue(settings.drawerFullWidth)
        assertFalse(settings.drawerSearchAtStart)
    }

    @Test fun startEdgePersists() {
        val settings = GridGroup(drawerSearchAtStart = true)
        assertTrue(Json.decodeFromString<GridGroup>(Json.encodeToString(settings)).drawerSearchAtStart)
    }
}
