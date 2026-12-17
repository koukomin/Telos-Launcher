package de.mm20.launcher2.ui.launcher.search.common.grid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.staticCompositionLocalOf

/** Bounded to the existing item-view-model cache; entries contain composable functions, not views. */
internal class GridMovableItems(private val capacity: Int = 500) {
    private val entries = LinkedHashMap<String, @Composable (@Composable () -> Unit) -> Unit>(16, .75f, true)

    fun content(key: String): @Composable (@Composable () -> Unit) -> Unit {
        entries[key]?.let { return it }
        val movable = movableContentOf<@Composable () -> Unit> { content -> content() }
        entries[key] = movable
        if (entries.size > capacity) entries.remove(entries.keys.first())
        return movable
    }
}

internal val LocalGridMovableItems = staticCompositionLocalOf<GridMovableItems?> { null }
