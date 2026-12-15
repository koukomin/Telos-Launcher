package de.mm20.launcher2.data.comms

/** Join every raw record in the selected aggregates, without deleting any contact data. */
internal fun contactAggregationPlan(rawIdsByContact: List<List<Long>>): List<Pair<Long, Long>>? {
    if (rawIdsByContact.size < 2 || rawIdsByContact.any { it.isEmpty() }) return null
    val ids = rawIdsByContact.flatten()
    if (ids.any { it <= 0 } || ids.toSet().size != ids.size) return null
    val anchor = ids.first()
    return ids.drop(1).map { anchor to it }
}

/** Reload groups after each merge because Android may replace the aggregate contact ID. */
internal suspend fun <T> mergeRefreshedGroups(
    find: suspend () -> List<List<T>>,
    id: (T) -> Long,
    merge: suspend (List<T>) -> Boolean,
): Int {
    val attempted = mutableSetOf<Set<Long>>()
    var count = 0
    while (true) {
        val group = find().firstOrNull { candidate -> candidate.map(id).toSet() !in attempted } ?: break
        attempted += group.map(id).toSet()
        if (merge(group)) count++
    }
    return count
}
