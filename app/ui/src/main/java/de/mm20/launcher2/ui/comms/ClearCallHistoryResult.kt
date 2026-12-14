package de.mm20.launcher2.ui.comms

import kotlinx.coroutines.CancellationException
import de.mm20.launcher2.comms.repository.AmbiguousCallHistoryNumberException

internal suspend fun clearCallHistoryResult(delete: suspend () -> Unit): ClearCallHistoryState = try {
    delete()
    ClearCallHistoryState.Done
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: AmbiguousCallHistoryNumberException) {
    ClearCallHistoryState.Ambiguous
} catch (_: Exception) {
    ClearCallHistoryState.Failed
}
