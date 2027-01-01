package de.mm20.launcher2.applications

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Replace an authoritative query's existing rows, even when the same callback arrives twice. */
internal fun <T, K> replaceInventoryRows(
    current: List<T>,
    matches: (T) -> Boolean,
    fresh: List<T>,
    identity: (T) -> K,
): List<T> = (current.filterNot(matches) + fresh).distinctBy(identity)

/** Reconcile whole snapshots; never infer profile membership from only profiles that have apps. */
internal suspend fun <T, U, K> reconcileInventoryProfiles(
    current: List<T>, previous: Set<U>, users: Set<U>,
    userOf: (T) -> U, load: suspend (U) -> List<T>, identity: (T) -> K,
): List<T> {
    var rows = current.filter { userOf(it) in users }
    for (user in users - previous) {
        rows = replaceInventoryRows(rows, { userOf(it) == user }, load(user), identity)
    }
    return rows.distinctBy(identity)
}

/** A single process-lifetime worker applies callback and profile events in FIFO order. */
internal class OrderedInventoryEvents(scope: CoroutineScope, onFailure: (Exception) -> Unit) {
    private val events = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            try {
                for (event in events) {
                    try {
                        event()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        onFailure(error)
                    }
                }
            } finally {
                events.close()
            }
        }
    }

    fun enqueue(event: suspend () -> Unit) {
        events.trySend(event)
    }
}
