package de.mm20.launcher2.ui.launcher.widgets.clock

import de.mm20.launcher2.preferences.ClockWidgetStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockTimingTest {
    @Test fun minuteOnlyClocksAvoidSecondTicks() {
        assertFalse(clockNeedsSecondUpdates(ClockWidgetStyle.Digital1(), false))
        assertFalse(clockNeedsSecondUpdates(ClockWidgetStyle.Digital2, false))
        assertFalse(clockNeedsSecondUpdates(ClockWidgetStyle.Binary, false))
        assertTrue(clockNeedsSecondUpdates(ClockWidgetStyle.Digital1(), true))
        assertTrue(clockNeedsSecondUpdates(ClockWidgetStyle.Analog(), false))
        assertTrue(clockNeedsSecondUpdates(ClockWidgetStyle.Orbit, false))
        assertTrue(clockNeedsSecondUpdates(ClockWidgetStyle.Segment, false))
    }
}
