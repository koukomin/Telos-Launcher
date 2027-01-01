package de.mm20.launcher2.appmanagement.shizuku

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TelosShizukuWirelessDisablePolicyTest {
    private val binder = Any()
    private fun snapshot(
        development: Int? = 1,
        usb: Int? = 1,
        wifi: Int? = 1,
        uid: Int? = 2000,
        server: Any? = binder,
    ) = WirelessShutdownPolicy.Snapshot(development, usb, wifi, uid, server)

    private class Fixture(initial: WirelessShutdownPolicy.Snapshot) {
        var current = initial
        var requested = true
        var authorized = true
        var shizukuCalls = 0
        var adbCalls = 0
        var pauses = mutableListOf<Long>()
        var onPause: (Long) -> Unit = {}
        var onShizuku: () -> Boolean = { current = current.copy(wifi = 0); true }
        var beforePairedDispatch: () -> Unit = {}
        suspend fun run(): WirelessShutdownPolicy.Outcome =
            WirelessShutdownPolicy.run(
                requested = { requested },
                read = { current },
                pause = { pauses += it; onPause(it) },
                shizukuAvailable = { authorized },
                viaShizuku = { shizukuCalls++; onShizuku() },
                viaPairedAdb = { guard ->
                    beforePairedDispatch()
                    if (!guard()) {
                        false
                    } else {
                        adbCalls++
                        current = current.copy(wifi = 0)
                        true
                    }
                },
            )
    }

    @Test fun onlyWirelessDebuggingIsWrittenByTheGuardedCommand() {
        val command = WirelessShutdownPolicy.GUARDED_COMMAND
        assertTrue(command.contains("settings get global development_settings_enabled"))
        assertTrue(command.contains("settings get global adb_enabled"))
        assertTrue(command.contains("settings get global adb_wifi_enabled"))
        assertEquals(1, Regex("settings put global ").findAll(command).count())
        assertTrue(command.contains("settings put global adb_wifi_enabled 0"))
        assertFalse(command.contains("settings put global adb_enabled"))
        assertFalse(command.contains("settings put global development_settings_enabled"))
        assertFalse(command.contains("adb_wifi_enabled 1"))
        assertFalse(command.contains("stop adbd"))
    }

    @Test fun unsafeOrUnknownStateNeverWritesEvenIfServerUidIsRoot() = runBlocking {
        for (state in listOf(
            snapshot(usb = 0),
            snapshot(usb = 0, uid = 0),
            snapshot(usb = null),
            snapshot(development = 0),
            snapshot(development = null),
            snapshot(wifi = null),
            snapshot(uid = null),
            snapshot(uid = 1234),
            snapshot(server = null),
        )) {
            val f = Fixture(state)
            assertEquals(WirelessShutdownPolicy.Outcome.Unsafe, f.run())
            assertEquals(0, f.shizukuCalls + f.adbCalls)
        }
    }

    @Test fun rereadsUsbAndUserPreferenceAfterStartupDelay() = runBlocking {
        val f = Fixture(snapshot())
        f.onPause = { if (it == 800L) f.current = f.current.copy(usb = 0) }
        assertEquals(WirelessShutdownPolicy.Outcome.Unsafe, f.run())
        assertEquals(0, f.shizukuCalls + f.adbCalls)
        val g = Fixture(snapshot())
        g.onPause = { if (it == 800L) g.requested = false }
        assertEquals(WirelessShutdownPolicy.Outcome.NotRequested, g.run())
        assertEquals(0, g.shizukuCalls + g.adbCalls)
    }

    @Test fun disabledUserPreferenceAndAlreadyOffAreNoOps() = runBlocking {
        val f = Fixture(snapshot()).apply { requested = false }
        assertEquals(WirelessShutdownPolicy.Outcome.NotRequested, f.run())
        assertTrue(f.pauses.isEmpty())
        val g = Fixture(snapshot(wifi = 0))
        assertEquals(WirelessShutdownPolicy.Outcome.AlreadyOff, g.run())
        assertEquals(0, f.shizukuCalls + f.adbCalls + g.shizukuCalls + g.adbCalls)
    }

    @Test fun successfulWriteRequiresStableReadbackAndSameBinder() = runBlocking {
        val f = Fixture(snapshot())
        assertEquals(WirelessShutdownPolicy.Outcome.VerifiedOff, f.run())
        assertEquals(1, f.shizukuCalls)
        assertEquals(0, f.adbCalls)
        assertEquals(listOf(800L, 250L, 250L), f.pauses)
        assertEquals(snapshot(wifi = 0), f.current)
    }

    @Test fun failedOrAmbiguousShizukuDoesNotReplayThroughPairedAdb() = runBlocking {
        val f = Fixture(snapshot())
        f.onShizuku = { true } // ambiguous response; Wi-Fi remains enabled
        assertEquals(WirelessShutdownPolicy.Outcome.Unverified, f.run())
        assertEquals(1, f.shizukuCalls)
        assertEquals(0, f.adbCalls)
        val g = Fixture(snapshot())
        g.onShizuku = { throw IllegalStateException("unknown command outcome") }
        assertEquals(WirelessShutdownPolicy.Outcome.Unverified, g.run())
        assertEquals(1, g.shizukuCalls)
        assertEquals(0, g.adbCalls)
    }

    @Test fun explicitShellGuardRejectionIsNotReplayed() = runBlocking {
        val f = Fixture(snapshot())
        f.onShizuku = { false }
        assertEquals(WirelessShutdownPolicy.Outcome.NotAttempted, f.run())
        assertEquals(1, f.shizukuCalls)
        assertEquals(0, f.adbCalls)
    }

    @Test fun pairedFallbackOnlyBeforeShizukuAttemptAndRechecksAtDispatch() = runBlocking {
        val f = Fixture(snapshot()).apply { authorized = false }
        assertEquals(WirelessShutdownPolicy.Outcome.VerifiedOff, f.run())
        assertEquals(0, f.shizukuCalls)
        assertEquals(1, f.adbCalls)
        val g = Fixture(snapshot()).apply { authorized = false }
        g.beforePairedDispatch = { g.current = g.current.copy(development = 0) }
        assertEquals(WirelessShutdownPolicy.Outcome.NotAttempted, g.run())
        assertEquals(0, g.shizukuCalls + g.adbCalls)
    }

    @Test fun unexpectedUsbOrDeveloperChangesAreReportedWithoutRestoringFlags() = runBlocking {
        for (state in listOf(snapshot(usb = 0, wifi = 0), snapshot(development = 0, wifi = 0))) {
            val f = Fixture(snapshot())
            f.onShizuku = { f.current = state; true }
            assertEquals(WirelessShutdownPolicy.Outcome.GlobalsChanged, f.run())
            assertEquals(state, f.current)
            assertEquals(1, f.shizukuCalls)
            assertEquals(0, f.adbCalls)
        }
    }

    @Test fun lostOrReplacedBinderIsNeverReportedAsSuccessOrRestarted() = runBlocking {
        for (state in listOf(snapshot(wifi = 0, server = null), snapshot(wifi = 0, server = Any()))) {
            val f = Fixture(snapshot())
            f.onShizuku = { f.current = state; true }
            assertEquals(WirelessShutdownPolicy.Outcome.BinderLost, f.run())
            assertEquals(state, f.current)
            assertEquals(1, f.shizukuCalls)
            assertEquals(0, f.adbCalls)
        }
    }

    @Test fun transientWifiOffOrUnknownFlagsDoNotCountAsVerified() = runBlocking {
        val f = Fixture(snapshot())
        var observations = 0
        f.onPause = {
            if (it == 250L && ++observations >= 2) f.current = f.current.copy(wifi = 1)
        }
        assertEquals(WirelessShutdownPolicy.Outcome.Unverified, f.run())
        val g = Fixture(snapshot())
        g.onShizuku = { g.current = g.current.copy(wifi = 0, usb = null); true }
        assertEquals(WirelessShutdownPolicy.Outcome.Unverified, g.run())
        assertEquals(1, g.shizukuCalls)
        assertEquals(0, g.adbCalls)
    }

    @Test fun cancellationPropagatesWithoutTryingAnotherTransport() = runBlocking {
        val f = Fixture(snapshot())
        f.onShizuku = { throw CancellationException("cancelled") }
        try {
            f.run()
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertEquals(0, f.adbCalls)
        }
    }
}
