package de.mm20.launcher2.ui.network

import de.mm20.launcher2.network.NetState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPrimaryActionTest {
    @Test
    fun startingTunnelCanBeStoppedBeforeItConnects() {
        assertTrue(networkPrimaryActionStops(NetState.Starting, permissionInFlight = false))
        assertTrue(networkPrimaryActionStops(NetState.On, permissionInFlight = false))
        assertFalse(networkPrimaryActionStops(NetState.Off, permissionInFlight = false))
        assertFalse(networkPrimaryActionStops(NetState.Error("unavailable"), permissionInFlight = false))
    }
}
