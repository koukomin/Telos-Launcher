package de.mm20.launcher2.data.comms

/** INVARIANT: Limit deletion to the requested time window, including its boundaries. */
internal fun deleteCallLogBetween(
    startMillis: Long?,
    endMillis: Long,
    delete: (selection: String, arguments: Array<String>) -> Int,
): Int {
    require(endMillis >= 0 && (startMillis == null || startMillis in 0..endMillis))
    return if (startMillis == null) delete("date <= ?", arrayOf(endMillis.toString()))
    else delete("date >= ? AND date <= ?", arrayOf(startMillis.toString(), endMillis.toString()))
}


/** INVARIANT: A failed batch is reported; callers must never claim the entire deletion succeeded. */
internal fun deleteCallLogIds(ids: List<Long>, delete: (String, Array<String>) -> Int): Int =
    ids.distinct().chunked(100).sumOf { batch ->
        delete("_id IN (${batch.joinToString(",") { "?" }})", batch.map(Long::toString).toTypedArray())
    }
