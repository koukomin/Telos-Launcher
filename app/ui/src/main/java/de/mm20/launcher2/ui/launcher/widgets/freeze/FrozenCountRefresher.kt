package de.mm20.launcher2.ui.launcher.widgets.freeze

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps package-manager reads off the UI thread and publishes only the latest request. */
internal class FrozenCountRefresher(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val isFrozen: (String) -> Boolean,
) {
    private var refreshJob: Job? = null

    // INVARIANT: a slower count must never overwrite a later refresh.
    fun refresh(candidates: Set<String>, publish: (Int) -> Unit): Job {
        refreshJob?.cancel()
        val snapshot = candidates.toSet()
        val job = scope.launch {
            val count = withContext(dispatcher) {
                var total = 0
                for (packageName in snapshot) {
                    ensureActive()
                    if (isFrozen(packageName)) total++
                }
                total
            }
            publish(count)
        }
        refreshJob = job
        return job
    }
}
