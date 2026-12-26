package de.mm20.launcher2.network.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalVpnParserTest {

    @Test
    fun detectsKnownVpnAppNames() {
        assertEquals("Surfshark", ExternalVpnParser.detectKnownVpnName("com.surfshark.vpnclient.android"))
        assertEquals("Proton VPN", ExternalVpnParser.detectKnownVpnName("ch.protonvpn.android"))
        assertEquals("Mullvad VPN", ExternalVpnParser.detectKnownVpnName("net.mullvad.mullvadvpn"))
        assertNull(ExternalVpnParser.detectKnownVpnName("com.example.unknown"))
    }

    @Test
    fun parsesDumpsysAndAlwaysOnPackages() {
        assertEquals("com.surfshark.vpnclient.android", ExternalVpnParser.parseDumpsysVpnPackage("com.surfshark.vpnclient.android"))
        assertEquals("ch.protonvpn.android", ExternalVpnParser.parseDumpsysVpnPackage("owner=ch.protonvpn.android state=CONNECTED"))
        assertNull(ExternalVpnParser.parseDumpsysVpnPackage("null"))
        assertNull(ExternalVpnParser.parseDumpsysVpnPackage(""))
    }

    @Test
    fun computesThroughputRatesSafely() {
        val (rx, tx) = ExternalVpnParser.computeThroughput(1000L, 500L, 6000L, 2500L, 2000L)
        assertEquals(2500L, rx)
        assertEquals(1000L, tx)
        assertEquals(0L to 0L, ExternalVpnParser.computeThroughput(5000L, 500L, 1000L, 500L, 1000L))
        assertEquals(0L to 0L, ExternalVpnParser.computeThroughput(0L, 0L, 100L, 100L, 0L))
    }

    @Test
    fun evaluatesDropAlertTransitions() {
        assertTrue(ExternalVpnParser.evaluateDropAlert(wasExternalActive = true, isExternalActive = false, alertEnabled = true))
        assertFalse(ExternalVpnParser.evaluateDropAlert(wasExternalActive = true, isExternalActive = false, alertEnabled = false))
        assertFalse(ExternalVpnParser.evaluateDropAlert(wasExternalActive = false, isExternalActive = false, alertEnabled = true))
        assertFalse(ExternalVpnParser.evaluateDropAlert(wasExternalActive = true, isExternalActive = true, alertEnabled = true))
    }
}
