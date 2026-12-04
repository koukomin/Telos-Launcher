package de.mm20.launcher2.files

import java.net.Inet4Address
import java.net.InetAddress
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class LocalDropValidationTest {
    @Test
    fun rejectsTraversalAndControlCharacters() {
        for (name in listOf("../secret", "..", "a\\b", "a\u0000b", "/etc/passwd")) {
            assertNull(localDropFilename(name))
        }
        assertEquals("notes.txt", localDropFilename("notes.txt"))
    }

    @Test
    fun tokenAndPinMustMatchExactly() {
        val token = "randomToken".toCharArray()
        assertTrue(localDropEquals(token, "randomToken"))
        assertFalse(localDropEquals(token, "randomTokeN"))
        assertFalse(localDropEquals(token, "randomToken/"))
        fun auth(value: String) = "Basic " + Base64.getEncoder().encodeToString(value.toByteArray())
        val pin = "123456".toCharArray()
        assertTrue(localDropPinMatches(pin, auth("telos:123456")))
        assertFalse(localDropPinMatches(pin, auth("telos:123455")))
        assertFalse(localDropPinMatches(pin, auth("other:123456")))
        assertFalse(localDropPinMatches(pin, "Basic !!!!"))
    }

    @Test
    fun acceptsPrivateOrLinkLocalAddressesOnlyAndEnforcesSubnet() {
        fun ip(value: String) = InetAddress.getByName(value)
        val local = ip("192.168.3.8") as Inet4Address
        assertTrue(isLocalDropAddress(local))
        assertTrue(isLocalDropAddress(ip("169.254.1.1")))
        assertTrue(isLocalDropAddress(ip("172.16.0.1")))
        assertFalse(isLocalDropAddress(ip("172.32.0.1")))
        assertFalse(isLocalDropAddress(ip("0.0.0.0")))
        assertFalse(isLocalDropAddress(ip("127.0.0.1")))
        assertTrue(localDropSameSubnet(local, ip("192.168.3.9"), 24))
        assertFalse(localDropSameSubnet(local, ip("192.168.4.9"), 24))
    }
}
