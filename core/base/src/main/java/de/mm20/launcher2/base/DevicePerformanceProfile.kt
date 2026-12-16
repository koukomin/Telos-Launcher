package de.mm20.launcher2.base

import android.app.ActivityManager
import android.content.Context

/** Coarse, local capability signals for avoiding unnecessary background icon work. */
object DevicePerformanceProfile {
    private const val LOW_MEMORY_BYTES = 2560L * 1024 * 1024
    private const val MIB = 1024 * 1024

    // INVARIANT: Unknown RAM must not be treated as a low-memory device.
    fun limitIconPreloading(lowRam: Boolean, totalMemoryBytes: Long, cpuCount: Int): Boolean =
        lowRam || (totalMemoryBytes in 1..LOW_MEMORY_BYTES) || cpuCount in 1..2

    /** Byte budget for rendered icons, distinct from the user-selected icon count. */
    fun renderedIconCacheBudget(
        automatic: Boolean, memoryClassMb: Int, lowRam: Boolean, totalBytes: Long,
        availableBytes: Long, lowThresholdBytes: Long, lowMemory: Boolean,
    ): Int {
        if (!automatic || memoryClassMb <= 0) return 4 * MIB
        var budget = (memoryClassMb.toLong() * MIB / 32).coerceIn(MIB.toLong(), 8L * MIB).toInt()
        if (lowRam || totalBytes in 1..LOW_MEMORY_BYTES) budget = minOf(budget, 2 * MIB)
        if (lowMemory || (availableBytes > 0 && lowThresholdBytes > 0 &&
                availableBytes <= lowThresholdBytes + lowThresholdBytes / 2)) {
            budget = minOf(budget, MIB)
        }
        return budget
    }

    fun limitIconPreloading(context: Context): Boolean {
        val manager = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRam = runCatching { manager?.isLowRamDevice == true }.getOrDefault(false)
        val memory = runCatching {
            ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }.totalMem
        }.getOrDefault(0L)
        return limitIconPreloading(lowRam, memory, Runtime.getRuntime().availableProcessors())
    }
}
