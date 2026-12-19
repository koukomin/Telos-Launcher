package de.mm20.launcher2.ui.component.dragndrop

import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class DragHover {
    private var target: Any? = null
    private var pending: Job? = null

    // INVARIANT: move once per uninterrupted hover, even if the target changes index.
    suspend fun over(key: Any, move: () -> Unit) {
        if (key == target) return
        leave()
        target = key
        coroutineScope {
            pending = launch {
                delay(300)
                move()
            }
        }
    }

    fun leave() {
        pending?.cancel()
        pending = null
        target = null
    }
}
