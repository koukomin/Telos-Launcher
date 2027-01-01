package de.mm20.launcher2.ui.comms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimSelectorTest {
    @Test fun singleOrNoSimHasNothingToPreselect() {
        assertNull(preselectSimId(emptyList(), savedId = "1", defaultOutgoingId = "1"))
        assertNull(preselectSimId(listOf("1"), savedId = "1", defaultOutgoingId = "1"))
    }

    @Test fun lastUsedSimWinsOverSystemDefault() {
        assertEquals(
            "esim",
            preselectSimId(listOf("sim1", "sim2", "esim"), savedId = "esim", defaultOutgoingId = "sim1"),
        )
    }

    @Test fun removedSavedSimFallsBackToSystemDefaultOutgoing() {
        assertEquals(
            "sim2",
            preselectSimId(listOf("sim1", "sim2"), savedId = "gone", defaultOutgoingId = "sim2"),
        )
    }

    @Test fun noSavedOrDefaultFallsBackToFirstAccount() {
        assertEquals(
            "sim1",
            preselectSimId(listOf("sim1", "sim2"), savedId = null, defaultOutgoingId = null),
        )
        assertEquals(
            "sim1",
            preselectSimId(listOf("sim1", "sim2"), savedId = "", defaultOutgoingId = "other-app"),
        )
    }
}
