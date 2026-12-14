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

/** Live device throughput, sampled only while a subscriber is active. */
object TelosNetworkSpeedometer {
    data class SpeedState(
        val downloadSpeedBytesPerSec: Long = 0L,
        val uploadSpeedBytesPerSec: Long = 0L,
        val formattedDownload: String = "0 KB/s",
        val formattedUpload: String = "0 KB/s",
        val sampledAtMs: Long = 0L,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // INVARIANT: timestamped samples preserve idle periods; sampling stops without subscribers.
    val speedState: StateFlow<SpeedState> = flow {
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var lastTime = SystemClock.elapsedRealtime()
        var lastDownload = -1L
        var lastUpload = -1L
        var formattedDownload = "0 KB/s"
        var formattedUpload = "0 KB/s"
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
            if (download != lastDownload) formattedDownload = formatSpeed(download)
            if (upload != lastUpload) formattedUpload = formatSpeed(upload)
            lastDownload = download
            lastUpload = upload
            emit(SpeedState(download, upload, formattedDownload, formattedUpload, time))
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), SpeedState())

    private fun formatSpeed(bytesPerSec: Long): String = when {
        bytesPerSec >= 1024 * 1024 -> String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        bytesPerSec >= 1024 -> "${bytesPerSec / 1024} KB/s"
        else -> "$bytesPerSec B/s"
    }
}

internal fun trafficRate(previous: Long, current: Long, elapsedMs: Long): Long {
    if (previous < 0 || current < previous || elapsedMs <= 0) return 0
    return ((current - previous) * 1_000.0 / elapsedMs).toLong()
}

internal fun trafficBytesPerSecond(previous: Long, current: Long, elapsedMs: Long): Long =
    trafficRate(previous, current, elapsedMs)
