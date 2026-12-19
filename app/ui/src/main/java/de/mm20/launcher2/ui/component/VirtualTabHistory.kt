package de.mm20.launcher2.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import de.mm20.launcher2.ui.locals.LocalBackStack

import androidx.compose.runtime.mutableStateListOf

/** Handles toolbar Back for nested tab screens without changing normal route mutations. */
class VirtualTabBackDispatcher {
    private data class Entry(
        val token: Any,
        val route: Any?,
        val canGoBack: () -> Boolean,
        val back: () -> Boolean,
    )
    private val entries = mutableStateListOf<Entry>()

    fun register(
        route: Any?,
        canGoBack: () -> Boolean = { false },
        back: () -> Boolean,
    ): Any = Any().also { entries.add(Entry(it, route, canGoBack, back)) }

    fun unregister(token: Any) {
        entries.removeAll { it.token === token }
    }

    fun canGoBack(route: Any?): Boolean =
        entries.asReversed().any { it.route == route && it.canGoBack() }

    fun back(route: Any?): Boolean =
        entries.asReversed().any { it.route == route && it.back() }
}

val LocalVirtualTabBackDispatcher = compositionLocalOf<VirtualTabBackDispatcher?> { null }

class VirtualTabHistory<T : Any> internal constructor(
    private val entries: MutableState<ArrayList<T>>,
    private val current: State<T>,
    private val onSelect: State<(T) -> Unit>,
) {
    val canGoBack: Boolean get() = entries.value.isNotEmpty()

    fun select(tab: T) {
        if (tab == current.value) return
        entries.value = ArrayList(entries.value + current.value)
        onSelect.value(tab)
    }

    fun back(): Boolean {
        val previous = entries.value.lastOrNull() ?: return false
        entries.value = ArrayList(entries.value.dropLast(1))
        onSelect.value(previous)
        return true
    }
}

/** Track user-selected tabs; deeper screens and dialogs retain their own Back priority. */
@Composable
fun <T : Any> rememberVirtualTabHistory(current: T, onSelect: (T) -> Unit): VirtualTabHistory<T> {
    val entries = rememberSaveable { mutableStateOf(arrayListOf<T>()) }
    val currentState = rememberUpdatedState(current)
    val selectState = rememberUpdatedState(onSelect)
    val history = remember(entries) { VirtualTabHistory(entries, currentState, selectState) }
    val backStack = LocalBackStack.current
    val route = remember(backStack) { backStack.lastOrNull() }
    val dispatcher = LocalVirtualTabBackDispatcher.current
    DisposableEffect(dispatcher, route, history) {
        val token = dispatcher?.register(route, canGoBack = { history.canGoBack }) { history.back() }
        onDispose { if (token != null) dispatcher?.unregister(token) }
    }
    BackHandler(enabled = history.canGoBack && backStack.lastOrNull() == route) { history.back() }
    return history
}
