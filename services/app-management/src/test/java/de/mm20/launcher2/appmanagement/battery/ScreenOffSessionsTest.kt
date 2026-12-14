package de.mm20.launcher2.appmanagement.battery

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenOffSessionsTest {
    @Test
    fun wakingDuringGracePeriodDoesNotApplyThePolicy() = runBlocking {
        var starts = 0
        collectScreenOffSessions(flowOf(true, false), 20_000L) { starts++ }
        assertEquals(0, starts)
    }

    @Test
    fun newScreenOffSessionWaitsForPreviousRestore() = runBlocking {
        withTimeout(5_000L) {
            val events = Channel<Boolean>(Channel.CONFLATED)
            val entered = Channel<Int>(Channel.UNLIMITED)
            val restoring = CompletableDeferred<Unit>()
            val finishRestore = CompletableDeferred<Unit>()
            var starts = 0
            val controller = launch {
                collectScreenOffSessions(events.receiveAsFlow(), 0) {
                    val session = ++starts
                    entered.send(session)
                    try {
                        awaitCancellation()
                    } finally {
                        if (session == 1) withContext(NonCancellable) {
                            restoring.complete(Unit)
                            finishRestore.await()
                        }
                    }
                }
            }
            try {
                events.send(true)
                assertEquals(1, entered.receive())
                events.send(false)
                restoring.await()
                events.send(true)
                assertEquals(1, starts)
                finishRestore.complete(Unit)
                assertEquals(2, entered.receive())
            } finally {
                finishRestore.complete(Unit)
                controller.cancelAndJoin()
            }
        }
    }
}
