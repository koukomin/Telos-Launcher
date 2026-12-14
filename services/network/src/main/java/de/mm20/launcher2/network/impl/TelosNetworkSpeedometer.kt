package de.mm20.launcher2.network.impl

import android.net.TrafficStats
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

internal fun trafficBytesPerSecond(previous: Long, current: Long, elapsedMs: Long): Long {
    if (previous < 0 || current < previous || elapsedMs <= 0L) return 0L
    return ((current - previous) * 1000.0 / elapsedMs).toLong()
}

/**
 * Real-Time Network Speedometer & Traffic Monitor for Telos Launcher.
 * Calculates live download and upload throughput (KB/s or MB/s)
 * off the main thread with low overhead.
 */
object TelosNetworkSpeedometer {

    data class SpeedState(
        val downloadSpeedBytesPerSec: Long = 0L,
        val uploadSpeedBytesPerSec: Long = 0L,
        val formattedDownload: String = "0 KB/s",
        val formattedUpload: String = "0 KB/s",
        val sampledAtMs: Long = 0L,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val speedState: StateFlow<SpeedState> = flow {
        var lastRxBytes = TrafficStats.getTotalRxBytes()
        var lastTxBytes = TrafficStats.getTotalTxBytes()
        var lastTimeMs = SystemClock.elapsedRealtime()

        while (true) {
            delay(1_000L)
            val nowMs = SystemClock.elapsedRealtime()
            val currentRxBytes = TrafficStats.getTotalRxBytes()
            val currentTxBytes = TrafficStats.getTotalTxBytes()
            val rxRate = trafficBytesPerSecond(lastRxBytes, currentRxBytes, nowMs - lastTimeMs)
            val txRate = trafficBytesPerSecond(lastTxBytes, currentTxBytes, nowMs - lastTimeMs)

            lastRxBytes = currentRxBytes
            lastTxBytes = currentTxBytes
            lastTimeMs = nowMs

            emit(SpeedState(rxRate, txRate, formatSpeed(rxRate), formatSpeed(txRate), nowMs))
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), SpeedState())

    private fun formatSpeed(bytesPerSec: Long): String {
        return when {
            bytesPerSec >= 1024 * 1024 -> String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
            bytesPerSec >= 1024 -> "${bytesPerSec / 1024} KB/s"
            else -> "$bytesPerSec B/s"
        }
    }
}
