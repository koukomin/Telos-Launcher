package de.mm20.launcher2.ui.component

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// INVARIANT: holding an edge item still selects only that item, even if the toolbar resizes the list.
internal fun selectionDragStarted(distance: Float, slop: Float) = distance.isFinite() && distance > slop

/** Include items crossed between pointer events, even when a fast swipe skips visible rows. */
internal fun selectionRange(keys: List<String>, from: String, to: String): List<String> {
    val a = keys.indexOf(from)
    val b = keys.indexOf(to)
    return if (a < 0 || b < 0) emptyList() else keys.subList(minOf(a, b), maxOf(a, b) + 1)
}

@Composable
internal fun Modifier.dragSelectList(state: LazyListState, keys: List<String>, onSelect: (List<String>) -> Unit): Modifier =
    dragSelect(keys, state, { p ->
        val layout = state.layoutInfo
        // Lazy item offsets use the content origin, which excludes leading content padding.
        val coordinate = (if (layout.orientation == Orientation.Horizontal) p.x else p.y) + layout.viewportStartOffset
        layout.visibleItemsInfo.firstOrNull { coordinate >= it.offset && coordinate < it.offset + it.size }?.key as? String
    }, { p -> if (state.layoutInfo.orientation == Orientation.Horizontal) p.x else p.y },
        { if (state.layoutInfo.orientation == Orientation.Horizontal) state.layoutInfo.viewportSize.width else state.layoutInfo.viewportSize.height },
        { state.scrollBy(it) }, onSelect)

@Composable
internal fun Modifier.dragSelectGrid(
    state: LazyGridState, keys: List<String>, contentPadding: PaddingValues = PaddingValues(),
    onSelect: (List<String>) -> Unit,
): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    val leftPadding = with(LocalDensity.current) { contentPadding.calculateLeftPadding(layoutDirection).roundToPx() }
    return dragSelect(keys, state, { p ->
        val layout = state.layoutInfo
        val x = p.x - leftPadding
        val y = p.y + layout.viewportStartOffset
        layout.visibleItemsInfo.firstOrNull {
            x >= it.offset.x && x < it.offset.x + it.size.width && y >= it.offset.y && y < it.offset.y + it.size.height
        }?.key as? String
    }, { it.y }, { state.layoutInfo.viewportSize.height }, { state.scrollBy(it) }, onSelect)
}

@Composable
private fun Modifier.dragSelect(
    keys: List<String>, state: Any, hit: (Offset) -> String?, axis: (Offset) -> Float, extent: () -> Int,
    scroll: suspend (Float) -> Float, onSelect: (List<String>) -> Unit,
): Modifier {
    val latestHit by rememberUpdatedState(hit)
    val latestAxis by rememberUpdatedState(axis)
    val latestExtent by rememberUpdatedState(extent)
    val latestScroll by rememberUpdatedState(scroll)
    val latestSelect by rememberUpdatedState(onSelect)
    return pointerInput(state, keys) {
        coroutineScope {
            var position = Offset.Zero
            var anchor = Offset.Zero
            var dragging = false
            var previous: String? = null
            var scrolling: Job? = null
            fun addAtPointer() {
                val key = latestHit(position)?.takeIf { it in keys } ?: return
                val last = previous
                latestSelect(if (last == null) listOf(key) else selectionRange(keys, last, key))
                previous = key
            }
            detectDragGesturesAfterLongPress(
                onDragStart = { start ->
                    position = start
                    anchor = start
                    dragging = false
                    previous = null
                    addAtPointer()
                    if (previous != null) scrolling = launch {
                        while (isActive) {
                            val edge = 48.dp.toPx()
                            val coordinate = latestAxis(position)
                            val delta = when {
                                coordinate < edge -> -12.dp.toPx()
                                coordinate > latestExtent() - edge -> 12.dp.toPx()
                                else -> 0f
                            }
                            if (dragging && delta != 0f && latestScroll(delta) != 0f) addAtPointer()
                            delay(32)
                        }
                    }
                },
                onDrag = { change, amount ->
                    if (previous != null) {
                        position += amount
                        if (!dragging) dragging = selectionDragStarted((position - anchor).getDistance(), viewConfiguration.touchSlop)
                        if (dragging) addAtPointer()
                        change.consume()
                    }
                },
                onDragEnd = { scrolling?.cancel(); scrolling = null; previous = null },
                onDragCancel = { scrolling?.cancel(); scrolling = null; previous = null },
            )
        }
    }
}
