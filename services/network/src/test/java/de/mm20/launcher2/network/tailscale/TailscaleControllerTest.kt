package de.mm20.launcher2.network.tailscale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleControllerTest {
    @Test
    fun cgnatRangeIsTailscale() {
        assertTrue(TailscaleController.isTailscaleV4("100.64.0.1"))
        assertTrue(TailscaleController.isTailscaleV4("100.100.100.100"))
        assertTrue(TailscaleController.isTailscaleV4("100.127.255.254"))
        assertFalse(TailscaleController.isTailscaleV4("100.63.0.1"))
        assertFalse(TailscaleController.isTailscaleV4("192.168.1.1"))
        assertFalse(TailscaleController.isTailscaleV4("10.0.0.1"))
    }

    @Test
    fun parsesKtailctlStyleStatusJson() {
        val json = """
            {"Self":{"DNSName":"phone.tail123.ts.net.","TailscaleIPs":["100.64.1.2"],"Online":true,"HostName":"phone","OS":"android"},
             "Peer":{"key1":{"HostName":"nas","DNSName":"nas.tail123.ts.net.","TailscaleIPs":["100.64.1.3"],"Online":true,"OS":"linux","ExitNode":true,"Tags":["tag:home"]}}}
        """.trimIndent()
        val parsed = TailscaleController.parseStatusJson(json)
        assertTrue(parsed != null)
        assertEquals("100.64.1.2", parsed!!.selfIp)
        assertEquals("phone.tail123.ts.net", parsed.selfDns)
        assertEquals(1, parsed.peers.size)
        assertEquals("nas", parsed.peers[0].name)
        assertTrue(parsed.peers[0].exitNode)
        assertTrue(parsed.peers[0].online)
    }
}
