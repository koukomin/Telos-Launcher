package de.mm20.launcher2.search

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** Accumulates concurrent provider batches in completion order; snapshots may conflate. */
suspend fun <P, T> FlowCollector<ImmutableList<T>>.emitImmutableProviderResults(
    providers: Iterable<P>,
    query: suspend (P) -> List<T>,
) = emitProviderResults(providers, persistentListOf<T>(), query) { current, found ->
    (current + found).toPersistentList()
}

suspend fun <P, T> FlowCollector<List<T>>.emitListProviderResults(
    providers: Iterable<P>,
    query: suspend (P) -> List<T>,
) = emitProviderResults(providers, emptyList<T>(), query) { current, found -> current + found }

private suspend fun <P, T, L : List<T>> FlowCollector<L>.emitProviderResults(
    providers: Iterable<P>,
    initial: L,
    query: suspend (P) -> List<T>,
    append: (L, List<T>) -> L,
) = supervisorScope {
    val result = MutableStateFlow(initial)
    for (provider in providers) {
        launch {
            val found = query(provider)
            result.update { append(it, found) }
        }
    }
    emitAll(result)
}
