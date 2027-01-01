package de.mm20.launcher2.appmanagement.battery

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class MobileDataGuardTest {
    private class Port(var actual: Boolean? = true) : MobileDataPort {
        val writes = mutableListOf<Boolean>()
        var fail = false
        var suspendWrite: CompletableDeferred<Unit>? = null
        var entered: CompletableDeferred<Unit>? = null
        override fun read(): Boolean? = actual
        override suspend fun change(expected: Boolean, enabled: Boolean): Boolean {
            if (actual != expected) return false
            writes.add(enabled)
            entered?.complete(Unit)
            suspendWrite?.await()
            if (fail) return false
            actual = enabled
            return true
        }
    }

    private suspend fun MobileDataSession.quiet() = tick(true, true, false, DataActivity.Quiet)
    private suspend fun MobileDataSession.active() = tick(true, true, false, DataActivity.Active)

    @Test fun activeOrUnknownResetsQuietWindows() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet()
        session.active()
        session.quiet()
        session.tick(true, true, false, DataActivity.Unknown)
        session.quiet()
        assertTrue(port.writes.isEmpty())
        session.quiet()
        assertEquals(listOf(false), port.writes)
        session.finish()
        assertEquals(listOf(false, true), port.writes)
    }

    @Test fun protectionDisabledKeepsExistingOptInButCallsStillHold() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.tick(true, false, true, DataActivity.Active)
        assertTrue(port.writes.isEmpty())
        session.tick(true, false, false, DataActivity.Active)
        assertEquals(listOf(false), port.writes)
        session.finish()
        assertEquals(listOf(false, true), port.writes)
    }

    @Test fun dataInitiallyOffOrUnknownIsNeverEnabled() = runBlocking {
        for (initial in listOf(false, null)) {
            val port = Port(initial)
            val session = MobileDataSession(port, initial)
            session.quiet(); session.quiet(); session.beginWakeWindow(); session.finish()
            assertTrue(port.writes.isEmpty())
        }
    }

    @Test fun manualOffWhileWaitingWins() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet()
        port.actual = false
        session.quiet(); session.beginWakeWindow(); session.finish()
        assertTrue(port.writes.isEmpty())
        assertFalse(port.actual!!)
    }

    @Test fun manualOnAfterOwnedShutoffWinsForRestOfSession() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet(); session.quiet()
        port.actual = true
        session.quiet(); session.quiet()
        port.actual = false
        session.beginWakeWindow(); session.finish()
        assertEquals(listOf(false), port.writes)
        assertFalse(port.actual!!)
    }

    @Test fun onlyOwnedWakeRestoresAndNewQuietWindowsRequired() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.beginWakeWindow()
        assertTrue(port.writes.isEmpty())
        session.quiet(); session.quiet()
        session.beginWakeWindow()
        assertEquals(listOf(false, true), port.writes)
        session.quiet()
        assertTrue(port.actual!!)
        session.quiet()
        assertEquals(listOf(false, true, false), port.writes)
        session.finish()
        assertEquals(listOf(false, true, false, true), port.writes)
    }

    @Test fun manualOffDuringOwnedWakeIsRespected() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet(); session.quiet(); session.beginWakeWindow()
        port.actual = false
        session.quiet(); session.beginWakeWindow(); session.finish()
        assertEquals(listOf(false, true), port.writes)
        assertFalse(port.actual!!)
    }

    @Test fun activePlaybackStartingAfterOwnedOffRestoresThenWaits() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet(); session.quiet(); session.active(); session.active(); session.quiet()
        assertEquals(listOf(false, true), port.writes)
        session.quiet()
        assertEquals(listOf(false, true, false), port.writes)
    }

    @Test fun turningPolicyOffReleasesOwnedDataAndDisarmsSession() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet(); session.quiet()
        session.tick(false, true, false, DataActivity.Quiet)
        session.quiet(); session.quiet(); session.finish()
        assertEquals(listOf(false, true), port.writes)
    }

    @Test fun unverifiedWriteIsNeverRetriedOrRestored() = runBlocking {
        val port = Port().apply { fail = true }
        val session = MobileDataSession(port, true)
        session.quiet(); session.quiet()
        // The shell could have changed the setting before returning an ambiguous failure.
        port.actual = false
        session.quiet(); session.beginWakeWindow(); session.finish()
        assertEquals(listOf(false), port.writes)
    }

    @Test fun unknownStateAfterOwnedShutoffDoesNotGuessRestoration() = runBlocking {
        val port = Port()
        val session = MobileDataSession(port, true)
        session.quiet(); session.quiet()
        port.actual = null
        session.active(); session.beginWakeWindow(); session.finish()
        assertEquals(listOf(false), port.writes)
    }

    @Test fun cancellationDuringWriteWaitsForOwnershipAndRestore() = runBlocking {
        withTimeout(5_000) {
            val port = Port()
            val entered = CompletableDeferred<Unit>()
            val finishWrite = CompletableDeferred<Unit>()
            port.entered = entered
            port.suspendWrite = finishWrite
            val session = MobileDataSession(port, true)
            val job = launch {
                try {
                    session.quiet(); session.quiet()
                } finally {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        session.finish()
                    }
                }
            }
            entered.await()
            job.cancel()
            finishWrite.complete(Unit)
            job.cancelAndJoin()
            assertEquals(listOf(false, true), port.writes)
            assertTrue(port.actual!!)
        }
    }

    @Test fun trafficObservationRequiresCompleteWindowsAndDetectsEitherDirection() {
        val meter = MobileTrafficMonitor()
        assertEquals(DataActivity.Unknown, meter.sample(MobileTraffic(0, 0, 0)))
        assertEquals(DataActivity.Unknown, meter.sample(MobileTraffic(0, 0, 5_000)))
        assertEquals(DataActivity.Quiet, meter.sample(MobileTraffic(0, 0, 15_000)))
        assertEquals(DataActivity.Active, meter.sample(MobileTraffic(1, 0, 16_000)))
        assertEquals(DataActivity.Active, meter.sample(MobileTraffic(1, 1, 17_000)))
        assertEquals(DataActivity.Unknown, meter.sample(MobileTraffic(0, 1, 18_000)))
        assertEquals(DataActivity.Unknown, meter.sample(MobileTraffic(-1, -1, 19_000)))
        assertEquals(DataActivity.Unknown, meter.sample(MobileTraffic(1, 1, 20_000)))
        assertEquals(DataActivity.Quiet, meter.sample(MobileTraffic(1, 1, 35_000)))
        meter.reset()
        assertEquals(DataActivity.Unknown, meter.sample(MobileTraffic(1, 1, 60_000)))
    }

    @Test fun privilegedCommandTargetsOnlyMobileDataAndChecksBothUserFlags() {
        val disable = mobileDataCommand(3, "1", null, false)
        val enable = mobileDataCommand(3, "0", "0", true)
        assertArrayEquals(arrayOf("telos-mobile-data", "3", "disable", "1", "null"), disable.drop(3).toTypedArray())
        assertArrayEquals(arrayOf("telos-mobile-data", "3", "enable", "0", "0"), enable.drop(3).toTypedArray())
        assertEquals(disable[2], enable[2])
        assertTrue(disable[2].contains("exec svc data"))
        assertTrue(disable[2].contains("settings get global mobile_data"))
        assertTrue(disable[2].contains("settings get global multi_sim_data_call"))
        assertFalse(disable[2].contains("settings put"))
        assertFalse(disable[2].contains("svc wifi"))
        assertFalse(disable[2].contains("svc airplane"))
    }

    @Test fun activitySignalsMergeConservatively() {
        assertEquals(DataActivity.Active, dataActivity(true, null, DataActivity.Unknown))
        assertEquals(DataActivity.Active, dataActivity(false, true, DataActivity.Quiet))
        assertEquals(DataActivity.Active, dataActivity(false, false, DataActivity.Active))
        assertEquals(DataActivity.Unknown, dataActivity(null, false, DataActivity.Quiet))
        assertEquals(DataActivity.Unknown, dataActivity(false, null, DataActivity.Quiet))
        assertEquals(DataActivity.Unknown, dataActivity(false, false, DataActivity.Unknown))
        assertEquals(DataActivity.Quiet, dataActivity(false, false, DataActivity.Quiet))
    }
}
