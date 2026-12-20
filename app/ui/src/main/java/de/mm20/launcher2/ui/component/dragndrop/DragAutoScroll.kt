package de.mm20.launcher2.ui.component.dragndrop

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Each drag state owns its scroll job so cancelling one gesture cannot stop another. */
internal class DragAutoScroll(private val state: ScrollableState) {
    private var scrollJob: Job? = null
    private var currentScrollDelta = 0.0f

    /**
     * Scroll the list or grid by `delta` px per second until [endScrolling] is called
     */
    suspend fun enableScrolling(delta: Float) {
        if (currentScrollDelta == delta) return
        coroutineScope {
            scrollJob?.cancelAndJoin()
            scrollJob = launch {
                currentScrollDelta = delta
                delay(500)
                var lastFrame = awaitFrame()
                while (isActive) {
                    val frame = awaitFrame()
                    val timeDelta = frame - lastFrame
                    state.scrollBy(delta * timeDelta / 1000_000_000f)
                    lastFrame = frame
                }
            }
        }
    }

    /**
     * Cancel scrolling
     */
    fun endScrolling() {
        currentScrollDelta = 0f
        scrollJob?.cancel()
        scrollJob = null
    }
}
