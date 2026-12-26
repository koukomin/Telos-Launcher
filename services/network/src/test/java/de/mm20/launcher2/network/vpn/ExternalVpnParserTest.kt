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

    @Test
    fun parsesProcNetDevForTunInterface() {
        val sample = """
            Inter-|   Receive                                                |  Transmit
             face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
              lo:    1000      10    0    0    0     0          0         0     1000      10    0    0    0     0       0          0
            tun0: 1234567     900    0    0    0     0          0         0   765432     600    0    0    0     0       0          0
        """.trimIndent()
        assertEquals(1234567L to 765432L, ExternalVpnParser.parseProcNetDev(sample, "tun0"))
        assertNull(ExternalVpnParser.parseProcNetDev(sample, "tun1"))
    }

    @Test
    fun evaluatesAutoResumeTelosVpnPolicy() {
        assertTrue(ExternalVpnParser.shouldAutoResumeTelosVpn(true, false, true, true))
        assertFalse(ExternalVpnParser.shouldAutoResumeTelosVpn(true, false, false, true))
        assertFalse(ExternalVpnParser.shouldAutoResumeTelosVpn(true, false, true, false))
        assertFalse(ExternalVpnParser.shouldAutoResumeTelosVpn(true, true, true, true))
    }
}
