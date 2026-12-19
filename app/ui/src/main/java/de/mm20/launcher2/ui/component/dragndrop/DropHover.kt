package de.mm20.launcher2.ui.component.dragndrop

import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// INVARIANT: Only a continuous 300 ms hover may reorder items. Called on the UI thread.
internal class DropHover {
    private var targetKey: Any? = null
    private var pending: Job? = null

    fun clear() {
        pending?.cancel()
        pending = null
        targetKey = null
    }

    suspend fun enter(key: Any, move: () -> Unit) {
        if (targetKey == key) return
        clear()
        targetKey = key
        coroutineScope {
            pending = launch {
                delay(300)
                move()
            }
        }
    }
}
