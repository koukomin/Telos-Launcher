package de.mm20.launcher2.base

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePerformanceProfileTest {
    @Test fun detectsLowRamAndSmallCpuDevices() {
        assertTrue(DevicePerformanceProfile.limitIconPreloading(true, 8L * 1024 * 1024 * 1024, 8))
        assertTrue(DevicePerformanceProfile.limitIconPreloading(false, 2L * 1024 * 1024 * 1024, 8))
        assertTrue(DevicePerformanceProfile.limitIconPreloading(false, 8L * 1024 * 1024 * 1024, 2))
        assertFalse(DevicePerformanceProfile.limitIconPreloading(false, 8L * 1024 * 1024 * 1024, 8))
        assertFalse(DevicePerformanceProfile.limitIconPreloading(false, 0, 8))
    }

    @Test fun cacheBudgetFollowsHeapRamPressureAndManualMode() {
        val mib = 1024 * 1024
        fun budget(auto: Boolean, heap: Int, low: Boolean, total: Long, available: Long, threshold: Long, pressure: Boolean) =
            DevicePerformanceProfile.renderedIconCacheBudget(auto, heap, low, total, available, threshold, pressure)
        assertEquals(4 * mib, budget(false, 64, true, 2L * 1024 * mib, 1, 10, true))
        assertEquals(2 * mib, budget(true, 256, false, 2L * 1024 * mib, 300, 100, false))
        assertEquals(8 * mib, budget(true, 512, false, 8L * 1024 * mib, 300, 100, false))
        assertEquals(mib, budget(true, 256, false, 8L * 1024 * mib, 150, 100, false))
        assertEquals(mib, budget(true, 256, false, 8L * 1024 * mib, 0, 0, true))
        assertEquals(4 * mib, budget(true, 0, false, 0, 0, 0, false))
    }
}
