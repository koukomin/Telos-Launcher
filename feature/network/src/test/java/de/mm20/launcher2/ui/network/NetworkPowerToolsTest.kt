package de.mm20.launcher2.ui.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPowerToolsTest {

    @Test
    fun temporaryAllow_tracksExpiryAndRemainingSeconds() {
        val now = 1_000_000L
        NetworkPowerTools.allowTemporarily("com.example.app", durationMinutes = 10, nowMs = now)
        assertTrue(NetworkPowerTools.isTemporarilyAllowed("com.example.app", nowMs = now + 60_000L))
        assertEquals(540L, NetworkPowerTools.remainingSeconds("com.example.app", nowMs = now + 60_000L))
        assertFalse(NetworkPowerTools.isTemporarilyAllowed("com.example.app", nowMs = now + 600_001L))
        NetworkPowerTools.revokeTemporaryAllow("com.example.app")
        assertFalse(NetworkPowerTools.isTemporarilyAllowed("com.example.app", nowMs = now + 1000L))
    }
}
