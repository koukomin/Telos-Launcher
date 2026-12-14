package de.mm20.launcher2.network.impl

import org.junit.Assert.assertEquals
import org.junit.Test

class TrafficRateTest {
    @Test fun usesElapsedTimeRatherThanAssumingAnExactSamplingInterval() {
        assertEquals(2_000L, trafficRate(1_000L, 4_000L, 1_500L))
    }

    @Test fun unsupportedOrResetCountersDoNotReportTraffic() {
        assertEquals(0L, trafficRate(-1L, 100L, 1_000L))
        assertEquals(0L, trafficRate(100L, -1L, 1_000L))
        assertEquals(0L, trafficRate(100L, 80L, 1_000L))
        assertEquals(0L, trafficRate(100L, 120L, 0L))
    }
}
