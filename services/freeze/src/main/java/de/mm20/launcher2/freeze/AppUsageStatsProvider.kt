package de.mm20.launcher2.freeze

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.core.content.getSystemService
import de.mm20.launcher2.permissions.PermissionGroup
import de.mm20.launcher2.permissions.PermissionsManager

/**
 * Wraps [UsageStatsManager] queries shared by [FreezeExclusionChecker] (is this one package
 * foreground right now) and the Freeze Dashboard's app status view (which package is foreground,
 * and total per-package runtime). Everything here needs [PermissionGroup.UsageAccess]; every
 * method degrades to an empty/false result rather than throwing if it isn't granted.
 */
class AppUsageStatsProvider internal constructor(
    private val context: Context,
    private val permissionsManager: PermissionsManager,
) {
    fun hasPermission(): Boolean = permissionsManager.checkPermissionOnce(PermissionGroup.UsageAccess)

    /** The package currently in the foreground, reconstructed from the last day of usage
     * events, or null if unknown (no permission, or nothing moved to foreground recently). */
    fun currentForegroundPackage(): String? {
        if (!hasPermission()) return null
        val usageStatsManager = context.getSystemService<UsageStatsManager>() ?: return null

        val end = System.currentTimeMillis()
        val begin = end - FOREGROUND_LOOKBACK_MS
        val events = usageStatsManager.queryEvents(begin, end) ?: return null

        var foregroundPackage: String? = null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> foregroundPackage = event.packageName
                UsageEvents.Event.MOVE_TO_BACKGROUND ->
                    if (event.packageName == foregroundPackage) foregroundPackage = null
            }
        }
        return foregroundPackage
    }

    /**
     * Last app that moved to the foreground, even after [MOVE_TO_BACKGROUND] (screen off).
     * [currentForegroundPackage] is null once the screen is off; this still names the window
     * that was in front so auto-freeze can leave it alone.
     */
    fun lastForegroundPackage(): String? {
        if (!hasPermission()) return null
        val usageStatsManager = context.getSystemService<UsageStatsManager>() ?: return null
        val end = System.currentTimeMillis()
        val begin = end - FOREGROUND_LOOKBACK_MS
        val events = usageStatsManager.queryEvents(begin, end) ?: return null
        var last: String? = null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                last = event.packageName
            }
        }
        return last
    }

    /**
     * Total foreground time per package over the last [sinceMillisAgo] (default: 24h), in
     * milliseconds. One batched query, not one per package - `queryUsageStats` can return
     * multiple bucketed entries per package, so they're summed.
     */
    fun totalTimeInForeground(sinceMillisAgo: Long = ONE_DAY_MS): Map<String, Long> {
        if (!hasPermission()) return emptyMap()
        val usageStatsManager = context.getSystemService<UsageStatsManager>() ?: return emptyMap()

        val end = System.currentTimeMillis()
        val begin = end - sinceMillisAgo
        val stats = usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_BEST, begin, end)
            ?: return emptyMap()

        return stats
            .groupBy { it.packageName }
            .mapValues { (_, entries) -> entries.sumOf { it.totalTimeInForeground } }
    }

    /**
     * Most recent [android.app.usage.UsageStats.getLastTimeUsed] timestamp per package across
     * the last [lookbackMs] (default: 60 days). Used to surface dormant apps and sort by usage.
     */
    fun lastTimeUsedByPackage(lookbackMs: Long = SIXTY_DAYS_MS): Map<String, Long> {
        if (!hasPermission()) return emptyMap()
        val usageStatsManager = context.getSystemService<UsageStatsManager>() ?: return emptyMap()
        val end = System.currentTimeMillis()
        val begin = (end - lookbackMs).coerceAtLeast(0L)
        val stats = usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_MONTHLY, begin, end)
            ?: return emptyMap()
        val result = HashMap<String, Long>(stats.size)
        for (entry in stats) {
            val prev = result[entry.packageName] ?: 0L
            if (entry.lastTimeUsed > prev) result[entry.packageName] = entry.lastTimeUsed
        }
        return result
    }

    companion object {
        private const val FOREGROUND_LOOKBACK_MS = 24 * 60 * 60 * 1000L
        private const val ONE_DAY_MS = 24 * 60 * 60 * 1000L
        private const val SIXTY_DAYS_MS = 60L * 24 * 60 * 60 * 1000L
        const val DORMANT_THRESHOLD_MS = 30L * 24 * 60 * 60 * 1000L

        /**
         * Pure dormant heuristic: true when the app was installed longer than [thresholdMs] ago
         * and its last recorded foreground use is either absent (0) or older than [thresholdMs].
         */
        fun isDormant(
            lastTimeUsedMs: Long,
            firstInstallTimeMs: Long,
            nowMs: Long = System.currentTimeMillis(),
            thresholdMs: Long = DORMANT_THRESHOLD_MS,
        ): Boolean {
            if (firstInstallTimeMs > 0L && (nowMs - firstInstallTimeMs) < thresholdMs) return false
            return lastTimeUsedMs <= 0L || (nowMs - lastTimeUsedMs) >= thresholdMs
        }
    }
}
