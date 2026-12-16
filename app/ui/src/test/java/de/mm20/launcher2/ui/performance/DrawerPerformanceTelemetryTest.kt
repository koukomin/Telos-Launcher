package de.mm20.launcher2.ui.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerPerformanceTelemetryTest {
    @Test fun restoringEffectsRetainsTheLastMeasuredWindow() {
        val sample = ScrollFramePolicy.Window(60, 30, 20_000_000, true)
        DrawerPerformanceTelemetry.record(sample)
        assertTrue(DrawerPerformanceTelemetry.state.value.effectsReduced)
        DrawerPerformanceTelemetry.effectsRestored()
        assertFalse(DrawerPerformanceTelemetry.state.value.effectsReduced)
        assertEquals(sample, DrawerPerformanceTelemetry.state.value.lastWindow)
    }
}
