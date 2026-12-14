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
        val formattedUpload: String = "0 KB/s"
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // INVARIANT: the dashboard is the only subscriber; never sample device traffic while it is hidden.
    val speedState: StateFlow<SpeedState> = flow {
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var lastTime = SystemClock.elapsedRealtime()
        var lastDownload = -1L
        var lastUpload = -1L

        while (true) {
            delay(1_000L)
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val time = SystemClock.elapsedRealtime()
            val download = trafficRate(lastRx, rx, time - lastTime)
            val upload = trafficRate(lastTx, tx, time - lastTime)
            lastRx = rx
            lastTx = tx
            lastTime = time

            if (download != lastDownload || upload != lastUpload) {
                emit(SpeedState(download, upload, formatSpeed(download), formatSpeed(upload)))
                lastDownload = download
                lastUpload = upload
            }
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

internal fun trafficRate(previous: Long, current: Long, elapsedMs: Long): Long {
    if (previous < 0 || current < previous || elapsedMs <= 0) return 0
    return ((current - previous) * 1_000.0 / elapsedMs).toLong()
}
