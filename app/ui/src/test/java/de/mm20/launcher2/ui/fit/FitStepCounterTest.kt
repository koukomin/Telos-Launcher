package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FitStepCounterTest {
    @Test
    fun startsANewDailyCountWithoutCarryingYesterday() {
        val counter = FitStepCounter()
        assertEquals(100, counter.count("2026-12-14", 1000f, 100))
        assertEquals(110, counter.count("2026-12-14", 1010f, 100))
        assertEquals(0, counter.count("2026-12-15", 1011f, 0))
        assertEquals(3, counter.count("2026-12-15", 1014f, 0))
    }

    @Test
    fun startsFromPreviouslyStoredStepsAndHandlesCounterReset() {
        val counter = FitStepCounter()
        assertEquals(350, counter.count("2026-12-15", 2000f, 350))
        assertEquals(355, counter.count("2026-12-15", 2005f, 350))
        assertEquals(355, counter.count("2026-12-15", 1f, 355))
        assertEquals(357, counter.count("2026-12-15", 3f, 355))
    }

    @Test
    fun invalidSamplesDoNotSetTheBaseline() {
        val counter = FitStepCounter()
        assertEquals(20, counter.count("2026-12-15", Float.NaN, 20))
        assertEquals(20, counter.count("2026-12-15", 100f, 20))
        assertEquals(21, counter.count("2026-12-15", 101f, 20))
    }

    @Test
    fun sensorContinuesFromLaterHealthConnectTotal() {
        val counter = FitStepCounter()
        assertEquals(0, counter.count("2026-12-15", 1000f, 0))
        assertEquals(5, counter.count("2026-12-15", 1005f, 0))
        counter.syncKnown("2026-12-15", 500)
        assertEquals(501, counter.count("2026-12-15", 1006f, 500))
        counter.syncKnown("2026-12-14", 10)
        assertEquals(502, counter.count("2026-12-15", 1007f, 501))
    }

    @Test
    fun deviceStepsSurviveRestartWithoutTheWidget() {
        var stored = 0
        fun record(candidate: Int) = FitStepTotals.record(candidate, { stored }) { stored = it }
        val first = FitStepCounter()
        record(first.count("2026-12-15", 1000f, stored))
        assertEquals(5, record(first.count("2026-12-15", 1005f, stored)))
        val restarted = FitStepCounter()
        assertEquals(5, record(restarted.count("2026-12-15", 1005f, stored)))
        assertEquals(7, record(restarted.count("2026-12-15", 1007f, stored)))
    }

    @Test
    fun sharedDeviceTotalDoesNotGoBackWhenAnOlderSampleArrives() {
        var stored = 20
        assertEquals(20, FitStepTotals.record(15, { stored }) { stored = it })
        assertEquals(25, FitStepTotals.record(25, { stored }) { stored = it })
        assertEquals(25, stored)
    }

    @Test
    fun healthConnectTotalDoesNotBecomeTheStoredDeviceCount() {
        val device = FitStepCounter()
        val display = FitStepCounter()
        device.count("2026-12-15", 1000f, 0)
        display.count("2026-12-15", 1000f, 0)
        display.syncKnown("2026-12-15", 500)
        assertEquals(5, device.count("2026-12-15", 1005f, 0))
        assertEquals(505, display.count("2026-12-15", 1005f, 500))
    }

    @Test
    fun oldHealthRefreshCannotReplaceTheNewerRefresh() {
        val gate = FitHealthRequestGate()
        val old = gate.begin("2026-12-14")
        val current = gate.begin("2026-12-14")
        assertFalse(gate.accepts(old, "2026-12-14"))
        assertTrue(gate.accepts(current, "2026-12-14"))
    }

    @Test
    fun healthRefreshExpiresWhenTheLocalDayChanges() {
        val gate = FitHealthRequestGate()
        val old = gate.begin("2026-12-14")
        assertFalse(gate.accepts(old, "2026-12-15"))
        assertTrue(gate.accepts(gate.begin("2026-12-15"), "2026-12-15"))
    }
}
