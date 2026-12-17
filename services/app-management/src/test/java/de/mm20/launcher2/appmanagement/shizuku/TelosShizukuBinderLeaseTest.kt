package de.mm20.launcher2.appmanagement.shizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class TelosShizukuBinderLeaseTest {
    @Test
    fun processRestartIsNotAReboot() {
        assertFalse(TelosShizukuBinderLease.rebooted(savedElapsed = 3_600_000L, nowElapsed = 3_700_000L))
    }

    @Test
    fun elapsedRealtimeResetMeansReboot() {
        assertTrue(TelosShizukuBinderLease.rebooted(savedElapsed = 3_600_000L, nowElapsed = 8_000L))
    }

    @Test
    fun failedReattachmentRequestsAStart() = runBlocking {
        val calls = mutableListOf<String>()
        TelosShizukuBinderLease.reconnectOrStart(
            reconnect = { calls += "reconnect"; false },
            start = { calls += "start" },
        )
        org.junit.Assert.assertEquals(listOf("reconnect", "start"), calls)
    }

    @Test
    fun successfulReattachmentDoesNotRequestAStart() = runBlocking {
        var started = false
        TelosShizukuBinderLease.reconnectOrStart(
            reconnect = { true },
            start = { started = true },
        )
        assertFalse(started)
    }
}
