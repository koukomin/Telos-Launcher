package de.mm20.launcher2.network.impl

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkTrafficRateTest {
    @Test fun rateUsesActualTimeBetweenSamples() {
        assertEquals(2000L, trafficBytesPerSecond(100, 1100, 500))
        assertEquals(500L, trafficBytesPerSecond(100, 1100, 2000))
        assertEquals(0L, trafficBytesPerSecond(1100, 1100, 1000))
    }

    @Test fun unsupportedOrResetCountersCannotCreateTrafficSpikes() {
        assertEquals(0L, trafficBytesPerSecond(-1, 10_000_000, 1000))
        assertEquals(0L, trafficBytesPerSecond(10_000_000, 100, 1000))
        assertEquals(0L, trafficBytesPerSecond(100, -1, 1000))
        assertEquals(0L, trafficBytesPerSecond(0, 1, 0))
    }
}
