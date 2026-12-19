package de.mm20.launcher2.ui.component.dragndrop

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One pending move per gesture. All calls run on the gesture's UI dispatcher. */
internal class DropHover<T : Any>(
    private val visibleItems: () -> List<T>,
    private val key: (T) -> Any,
    private val onMove: (T, T) -> Unit,
) {
    private var targetKey: Any? = null
    private var pending: Job? = null

    fun clear() {
        pending?.cancel()
        pending = null
        targetKey = null
    }

    suspend fun enter(source: T, target: T) {
        val destination = key(target)
        if (targetKey == destination) return
        clear()
        targetKey = destination
        val origin = key(source)
        coroutineScope {
            pending = launch(start = CoroutineStart.UNDISPATCHED) {
                delay(300)
                // Both indices can change as the viewport scrolls during the hold.
                val items = visibleItems()
                val from = items.find { key(it) == origin } ?: return@launch
                val to = items.find { key(it) == destination } ?: return@launch
                onMove(from, to)
            }
        }
    }
}
