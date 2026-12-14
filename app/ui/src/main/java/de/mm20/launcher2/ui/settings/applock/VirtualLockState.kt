package de.mm20.launcher2.ui.settings.applock

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** INVARIANT: unknown or unreadable lock settings never mean that a virtual app is unlocked. */
internal fun virtualLockState(
    source: Flow<Set<String>>,
    scope: CoroutineScope,
    stopTimeoutMillis: Long = 5_000,
): StateFlow<Set<String>?> = source
    .map<Set<String>, Set<String>?> { it }
    .catch { error ->
        if (error is CancellationException) throw error
        emit(null)
    }
    .stateIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis, replayExpirationMillis = 0), null)
