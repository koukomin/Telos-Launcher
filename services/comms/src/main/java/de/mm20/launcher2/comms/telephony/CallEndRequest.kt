package de.mm20.launcher2.comms.telephony

enum class CallEndResult { REQUESTED, ALREADY_ENDED, UNAVAILABLE }

internal enum class CallEndState { CONTROLLABLE, ENDED, UNAVAILABLE }

/** A retry may only reach the exact call and conference target captured by the first request. */
internal fun <T : Any> requestCallEnd(
    expectedToken: Long,
    calls: List<T>,
    tokenOf: (T) -> Long,
    targetOf: (T) -> T?,
    stateOf: (T) -> CallEndState,
    disconnect: (T) -> Unit,
    retryLater: (() -> Unit) -> Unit,
): CallEndResult {
    if (expectedToken == 0L) return CallEndResult.UNAVAILABLE
    val matching = calls.filter { tokenOf(it) == expectedToken }
    if (matching.isEmpty()) return CallEndResult.ALREADY_ENDED
    val selected = matching.singleOrNull() ?: return CallEndResult.UNAVAILABLE
    when (stateOf(selected)) {
        CallEndState.ENDED -> return CallEndResult.ALREADY_ENDED
        CallEndState.UNAVAILABLE -> return CallEndResult.UNAVAILABLE
        CallEndState.CONTROLLABLE -> Unit
    }
    val target = targetOf(selected) ?: return CallEndResult.UNAVAILABLE
    when (stateOf(target)) {
        CallEndState.ENDED -> return CallEndResult.ALREADY_ENDED
        CallEndState.UNAVAILABLE -> return CallEndResult.UNAVAILABLE
        CallEndState.CONTROLLABLE -> Unit
    }
    try {
        disconnect(target)
    } catch (_: RuntimeException) {
        return if (stateOf(target) == CallEndState.ENDED) CallEndResult.ALREADY_ENDED else CallEndResult.UNAVAILABLE
    }
    retryLater {
        if (targetOf(selected) === target && stateOf(selected) == CallEndState.CONTROLLABLE &&
            stateOf(target) == CallEndState.CONTROLLABLE
        ) {
            // Telecom commands are asynchronous. Some adapters ignore the first request.
            runCatching { disconnect(target) }
        }
    }
    return CallEndResult.REQUESTED
}
