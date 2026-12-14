package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FitStepCounterTest {
    @Test
    fun widgetIgnoresAnObservedTotalFromThePreviousDay() {
        assertEquals(3, fitWidgetSteps("2026-12-15", FitDailySteps("2026-12-14", 900), 3))
        assertEquals(12, fitWidgetSteps("2026-12-15", FitDailySteps("2026-12-15", 12), 3))
    }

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
        val display = FitStepDisplay()
        assertEquals(0, display.observe("2026-12-15", 0, 0))
        assertEquals(5, display.observe("2026-12-15", 5, 0))
        assertEquals(500, display.syncHealth("2026-12-15", 5, 5, 500))
        assertEquals(501, display.observe("2026-12-15", 6, 500))
        assertEquals(501, display.observe("2026-12-15", 6, 501))
        assertEquals(502, display.observe("2026-12-15", 7, 501))
    }

    @Test
    fun deviceStepsSurviveRestartWithoutTheWidget() {
        var stored = FitStepSample(0)
        fun record(total: Float, timestamp: Long, session: String) =
            FitStepTotals.counter("2026-12-15", total, timestamp, timestamp, 1, "installation", session, { stored }) { stored = it }.steps
        assertEquals(0, record(1000f, 100, "first"))
        assertEquals(5, record(1005f, 105, "first"))
        assertEquals(5, record(1005f, 105, "restart"))
        assertEquals(7, record(1007f, 107, "restart"))
    }

    @Test
    fun sharedDeviceTotalDoesNotGoBackWhenAnOlderSampleArrives() {
        var stored = FitStepSample(20)
        fun record(total: Float, timestamp: Long) =
            FitStepTotals.counter("2026-12-15", total, timestamp, 500, 1, "installation", "session", { stored }) { stored = it }.steps
        assertEquals(20, record(100f, 100))
        assertEquals(25, record(105f, 105))
        assertEquals(25, record(103f, 103))
        assertEquals(25, record(105f, 105))
        assertEquals(26, record(106f, 106))
    }

    @Test
    fun healthConnectTotalDoesNotBecomeTheStoredDeviceCount() {
        var stored = FitStepSample(0)
        fun record(total: Float, timestamp: Long) =
            FitStepTotals.counter("2026-12-15", total, timestamp, timestamp, 1, "installation", "session", { stored }) { stored = it }.steps
        val display = FitStepDisplay()
        assertEquals(0, display.observe("2026-12-15", record(1000f, 100), 0))
        assertEquals(500, display.syncHealth("2026-12-15", stored.steps, 0, 500))
        assertEquals(505, display.observe("2026-12-15", record(1005f, 105), 500))
        assertEquals(5, stored.steps)
    }

    @Test
    fun rebootAndUnknownBootIdentityNeverAddOldSensorTotals() {
        var stored = FitStepSample(0)
        fun record(total: Float, timestamp: Long, boot: Int, session: String) =
            FitStepTotals.counter("2026-12-15", total, timestamp, 500, boot, "installation", session, { stored }) { stored = it }.steps
        assertEquals(0, record(100f, 100, 1, "first"))
        assertEquals(5, record(105f, 105, 1, "first"))
        assertEquals(5, record(500f, 200, 2, "second"))
        assertEquals(6, record(501f, 201, 2, "second"))
        assertEquals(6, record(700f, 300, -1, "third"))
        assertEquals(7, record(701f, 301, -1, "third"))
        assertEquals(7, record(900f, 400, -1, "fourth"))
    }

    @Test
    fun restoredBackupOnAnotherInstallationStartsANewSensorBaseline() {
        var stored = FitStepSample(0)
        fun record(total: Float, timestamp: Long, installation: String) =
            FitStepTotals.counter("2026-12-15", total, timestamp, 1000, 1, installation, "session", { stored }) { stored = it }.steps
        assertEquals(0, record(100f, 100, "device-a"))
        assertEquals(5, record(105f, 105, "device-a"))
        assertEquals(5, record(900f, 200, "device-b"))
        assertEquals(6, record(901f, 201, "device-b"))
    }

    @Test
    fun appAndWidgetDuplicateAndOutOfOrderSamplesAreCountedOnce() {
        var stored = FitStepSample(0)
        fun record(total: Float, timestamp: Long) =
            FitStepTotals.counter("2026-12-15", total, timestamp, 1000, 1, "installation", "session", { stored }) { stored = it }.steps
        record(100f, 100)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(3)
        try {
            val jobs = listOf(105f to 105L, 104f to 104L, 105f to 105L).map { (total, timestamp) ->
                pool.submit { start.await(); record(total, timestamp) }
            }
            start.countDown()
            jobs.forEach { it.get(10, TimeUnit.SECONDS) }
            assertEquals(5, stored.steps)
            assertEquals(6, record(106f, 106))
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun detectorDuplicateEventsAreNotCountedTwice() {
        var stored = FitStepSample(0)
        fun record(timestamp: Long) =
            FitStepTotals.detector("2026-12-15", timestamp, 1000, 1, "installation", "session", { stored }) { stored = it }.steps
        assertEquals(1, record(100))
        assertEquals(1, record(100))
        assertEquals(2, record(101))
    }

    @Test
    fun returningToAnEarlierDateStartsANewBaseline() {
        val days = mutableMapOf<String, FitStepSample>()
        var active = FitStepSample(0)
        fun record(day: String, total: Float, timestamp: Long): Int {
            fun read(): FitStepSample = (days[day] ?: FitStepSample(0)).copy(
                activeDay = active.activeDay, activeTimestampNanos = active.activeTimestampNanos,
                activeBootCount = active.activeBootCount, activeInstallationId = active.activeInstallationId,
                activeSessionId = active.activeSessionId,
            )
            return FitStepTotals.counter(day, total, timestamp, 1000, 1, "installation", "session", ::read) {
                days[day] = it
                active = it
            }.steps
        }
        assertEquals(0, record("2026-12-14", 100f, 100))
        assertEquals(5, record("2026-12-14", 105f, 105))
        assertEquals(0, record("2026-12-15", 108f, 108))
        assertEquals(2, record("2026-12-15", 110f, 110))
        assertEquals(5, record("2026-12-14", 107f, 107)) // delayed previous-day callback
        assertEquals("2026-12-15", active.activeDay)
        assertEquals(5, record("2026-12-14", 112f, 112)) // date changed back
        assertEquals(6, record("2026-12-14", 113f, 113))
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
