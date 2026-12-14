package de.mm20.launcher2.network.api

/** Byte totals of retained flows grouped by their opening time, not an OS traffic-meter replacement. */
data class NetworkTrafficTotals(
    val received: Long = 0,
    val sent: Long = 0,
    val metered: Long = 0,
    val unmetered: Long = 0,
    val unknownMetering: Long = 0,
    val connections: Int = 0,
    val blocked: Int = 0,
    val apps: List<AppTrafficTotals> = emptyList(),
) {
    val bytes: Long get() = saturatingBytes(received, sent)
}
data class AppTrafficTotals(val appId: Int, val received: Long, val sent: Long, val connections: Int) {
    val bytes: Long get() = saturatingBytes(received, sent)
}
private fun saturatingBytes(a: Long, b: Long): Long = if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b

object NetworkTrafficStats {
    private class MutableAppTotals {
        var received = 0L
        var sent = 0L
        var connections = 0
    }

    fun aggregate(entries: List<ConnectionLogEntry>, sinceMs: Long, untilMs: Long): NetworkTrafficTotals {
        var received = 0L; var sent = 0L; var metered = 0L; var unmetered = 0L; var unknown = 0L
        var connections = 0; var blocked = 0
        val apps = androidx.collection.SparseArrayCompat<MutableAppTotals>()
        for (entry in entries) {
            if (entry.timeMs !in sinceMs..untilMs) continue
            val rx = entry.bytesReceived.coerceAtLeast(0)
            val tx = entry.bytesSent.coerceAtLeast(0)
            val bytes = saturatingBytes(rx, tx)
            received = saturatingBytes(received, rx); sent = saturatingBytes(sent, tx)
            when (entry.metered) {
                true -> metered = saturatingBytes(metered, bytes)
                false -> unmetered = saturatingBytes(unmetered, bytes)
                null -> unknown = saturatingBytes(unknown, bytes)
            }
            connections++
            if (entry.verdict == Verdict.Block) blocked++
            val appId = if (entry.uid < 0) -1 else entry.uid % 100000
            // INVARIANT: keep one accumulator per app; snapshots exposed to callers stay immutable.
            val app = apps.get(appId) ?: MutableAppTotals().also { apps.put(appId, it) }
            app.received = saturatingBytes(app.received, rx)
            app.sent = saturatingBytes(app.sent, tx)
            app.connections++
        }
        val appList = ArrayList<AppTrafficTotals>(apps.size())
        for (i in 0 until apps.size()) {
            val app = apps.valueAt(i)
            appList.add(AppTrafficTotals(apps.keyAt(i), app.received, app.sent, app.connections))
        }
        appList.sortByDescending { it.bytes }
        return NetworkTrafficTotals(received, sent, metered, unmetered, unknown, connections, blocked, appList)
    }
}
