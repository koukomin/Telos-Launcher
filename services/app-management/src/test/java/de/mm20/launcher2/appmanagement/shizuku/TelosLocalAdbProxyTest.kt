package de.mm20.launcher2.appmanagement.shizuku

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket

class TelosLocalAdbProxyTest {
    @Test
    fun proxyStartsOffBindsOnlyLoopbackAndReleasesPortOnStop() = runBlocking {
        val proxy = TelosLocalAdbProxy
        assertFalse(proxy.running.value)
        try {
            assertTrue(proxy.start())
            assertTrue(proxy.running.value)
            // Binding the same port on a different address fails if the proxy uses a wildcard.
            ServerSocket().use { it.bind(InetSocketAddress("127.0.0.2", TelosLocalAdbProxy.DEFAULT_PORT)) }
        } finally {
            proxy.stop()
        }
        assertFalse(proxy.running.value)
        ServerSocket().use { it.bind(InetSocketAddress("127.0.0.1", TelosLocalAdbProxy.DEFAULT_PORT)) }
    }
}
