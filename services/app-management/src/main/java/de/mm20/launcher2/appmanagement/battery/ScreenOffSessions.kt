package de.mm20.launcher2.appmanagement.battery

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

// INVARIANT: A screen event cancels and joins the previous session before starting another.
internal suspend fun collectScreenOffSessions(
    screenOffEvents: Flow<Boolean>,
    gracePeriodMillis: Long,
    session: suspend () -> Unit,
) {
    screenOffEvents.collectLatest { screenOff ->
        if (screenOff) {
            delay(gracePeriodMillis)
            session()
        }
    }
}
