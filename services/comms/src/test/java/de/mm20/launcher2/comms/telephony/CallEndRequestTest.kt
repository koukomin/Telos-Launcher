package de.mm20.launcher2.comms.telephony

import org.junit.Assert.assertEquals
import org.junit.Test

class CallEndRequestTest {
    private class FakeCall(val token: Long, var state: CallEndState = CallEndState.CONTROLLABLE) {
        var parent: FakeCall? = null
    }

    private class Telecom {
        val live = mutableSetOf<FakeCall>()
        val disconnected = mutableListOf<FakeCall>()
        var retry: (() -> Unit)? = null
        var onDisconnect: (FakeCall) -> Unit = {}
        private var nextToken = 0L
        var serviceBound = true
        fun add() = FakeCall(++nextToken).also { live.add(it) }
        fun end(displayed: FakeCall) = requestCallEnd(
            expectedToken = displayed.token,
            calls = live.toList(),
            tokenOf = FakeCall::token,
            targetOf = { call -> (call.parent ?: call).takeIf { serviceBound && call in live && it in live } },
            stateOf = FakeCall::state,
            disconnect = { disconnected += it; onDisconnect(it) },
            retryLater = { retry = it },
        )
    }

    @Test fun ignoredFirstRequestRetriesOnlyTheDisplayedCall() {
        val telecom = Telecom()
        val displayed = telecom.add()
        telecom.add() // Another call is waiting or held.
        assertEquals(CallEndResult.REQUESTED, telecom.end(displayed))
        telecom.retry?.invoke()
        assertEquals(listOf(displayed, displayed), telecom.disconnected)
    }

    @Test fun replacementAndConferenceChangesDoNotInheritARetry() {
        val telecom = Telecom()
        val child = telecom.add()
        val parent = telecom.add()
        child.parent = parent
        assertEquals(CallEndResult.REQUESTED, telecom.end(child))
        telecom.live.remove(parent)
        child.parent = telecom.add()
        telecom.retry?.invoke()
        assertEquals(listOf(parent), telecom.disconnected)
        telecom.live.remove(child)
        assertEquals(CallEndResult.ALREADY_ENDED, telecom.end(child))
        assertEquals(listOf(parent), telecom.disconnected)
    }

    @Test fun disconnectedCallDoesNotGetRetriedEvenBeforeRemovalCallback() {
        val telecom = Telecom()
        val call = telecom.add()
        telecom.end(call)
        call.state = CallEndState.ENDED
        telecom.retry?.invoke()
        assertEquals(CallEndResult.ALREADY_ENDED, telecom.end(call))
        assertEquals(listOf(call), telecom.disconnected)
    }

    @Test fun incomingOrUnboundCallCannotBeDisconnectedByEndAction() {
        val telecom = Telecom()
        val call = telecom.add()
        call.state = CallEndState.UNAVAILABLE
        assertEquals(CallEndResult.UNAVAILABLE, telecom.end(call))
        call.state = CallEndState.CONTROLLABLE
        telecom.serviceBound = false
        assertEquals(CallEndResult.UNAVAILABLE, telecom.end(call))
        assertEquals(emptyList<FakeCall>(), telecom.disconnected)
    }

    @Test fun telecomExceptionDuringDisconnectDistinguishesAnEndedCall() {
        val telecom = Telecom()
        val call = telecom.add()
        telecom.onDisconnect = { error("Adapter unavailable") }
        assertEquals(CallEndResult.UNAVAILABLE, telecom.end(call))
        telecom.onDisconnect = { it.state = CallEndState.ENDED; error("Call ended") }
        assertEquals(CallEndResult.ALREADY_ENDED, telecom.end(call))
        assertEquals(null, telecom.retry)
    }
}
