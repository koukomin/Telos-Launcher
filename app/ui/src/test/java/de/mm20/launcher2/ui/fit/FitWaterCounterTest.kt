package de.mm20.launcher2.ui.fit

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class FitWaterCounterTest {
    @Test
    fun concurrentAppAndWidgetAddsPreserveAllEntries() {
        var total = 0
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        try {
            val jobs = (1..8).map {
                pool.submit {
                    start.await()
                    repeat(100) {
                        FitWaterCounter.adjust(250, { total }) { next ->
                            Thread.yield()
                            total = next
                        }
                    }
                }
            }
            start.countDown()
            jobs.forEach { it.get(10, TimeUnit.SECONDS) }
            assertEquals(200_000, total)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun adjustmentAndResetStayWithinSupportedRange() {
        var total = 100
        assertEquals(0, FitWaterCounter.adjust(-250, { total }) { total = it })
        assertEquals(Int.MAX_VALUE, FitWaterCounter.adjust(Int.MAX_VALUE, { Int.MAX_VALUE }) { total = it })
        assertEquals(0, FitWaterCounter.set(-1) { total = it })
        assertEquals(0, total)
    }
}
