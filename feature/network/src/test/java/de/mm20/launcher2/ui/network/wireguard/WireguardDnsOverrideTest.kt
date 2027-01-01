package de.mm20.launcher2.ui.network.wireguard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WireguardDnsOverrideTest {
    @Test fun permitsMultipleResolvers() {
        assertTrue(isValidDnsOverride("1.1.1.1, 8.8.8.8"))
        assertTrue(isValidDnsOverride("2001:4860:4860::8888, dns.example.org"))
        assertTrue(isValidDnsOverride("[2001:db8::1], resolver_name.example"))
    }

    @Test fun rejectsMalformedParts() {
        assertFalse(isValidDnsOverride("1.1.1.1, 999.1.2.3"))
        assertFalse(isValidDnsOverride("1.1.1.1,"))
        assertFalse(isValidDnsOverride("dns example.org"))
        assertFalse(isValidDnsOverride("1.1.1.1\nPrivateKey = x"))
    }
}
