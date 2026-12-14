package de.mm20.launcher2.ui.settings.protection

import de.mm20.launcher2.preferences.protection.CustomPinState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Unknown or unreadable protection settings never authorize access. */
internal fun customPinLockState(
    source: Flow<CustomPinState>,
    scope: CoroutineScope,
    stopTimeoutMillis: Long = 5_000,
): StateFlow<CustomPinState?> = source
    .map<CustomPinState, CustomPinState?> { it }
    .catch { error ->
        if (error is CancellationException) throw error
        emit(null)
    }
    .stateIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis, replayExpirationMillis = 0), null)
