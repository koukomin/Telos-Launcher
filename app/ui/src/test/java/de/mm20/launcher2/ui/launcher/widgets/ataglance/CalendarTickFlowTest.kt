package de.mm20.launcher2.ui.launcher.widgets.ataglance

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarTickFlowTest {
    @Test fun tickerRunsOnlyWhileAnEventIsPresent() = runBlocking {
        val events = MutableStateFlow<String?>(null)
        val ticks = MutableSharedFlow<Unit>()
        val values = Channel<String?>(Channel.UNLIMITED)
        var started = 0
        var stopped = 0
        val job = launch {
            events.withTicksWhilePresent {
                flow {
                    started++
                    try {
                        emit(Unit)
                        ticks.collect { emit(Unit) }
                    } finally { stopped++ }
                }
            }.collect { values.send(it) }
        }
        try {
            withTimeout(5_000) {
                assertNull(values.receive())
                assertEquals(0, started)
                events.value = "meeting"
                assertEquals("meeting", values.receive())
                ticks.subscriptionCount.first { it > 0 }
                ticks.emit(Unit)
                assertEquals("meeting", values.receive())
                events.value = null
                assertNull(values.receive())
                assertEquals(1, started)
                assertEquals(1, stopped)
            }
        } finally { job.cancel(); values.close() }
    }
}
