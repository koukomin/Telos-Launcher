package de.mm20.launcher2.ui.media.youtube

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class YouTubePlaybackPreparationTest {
    @Test fun streamAndPlayerConnectionStartTogether() = runBlocking {
        withTimeout(2_000) {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val result = prepareYouTubePlayback(
                resolve = { started.await(); release.complete(Unit); "stream" },
                connect = { started.complete(Unit); release.await(); "player" },
            )
            assertEquals("stream" to "player", result)
        }
    }

    @Test fun cancelledWaiterDoesNotCauseAnotherConnection() = runBlocking {
        withTimeout(2_000) {
            val owner = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val gate = YouTubeConnectionGate<String>(owner)
                val started = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                var calls = 0
                val first = launch(start = CoroutineStart.UNDISPATCHED) {
                    gate.get { calls++; started.complete(Unit); release.await(); "player" }
                }
                started.await()
                first.cancelAndJoin()
                val second = async(start = CoroutineStart.UNDISPATCHED) { gate.get { calls++; "duplicate" } }
                release.complete(Unit)
                assertEquals("player", second.await())
                assertEquals(1, calls)
            } finally { owner.cancel() }
        }
    }

    @Test fun failedConnectionCanBeRetried() = runBlocking {
        withTimeout(2_000) {
            val owner = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val gate = YouTubeConnectionGate<String>(owner)
                assertNotNull(runCatching { gate.get { error("failed") } }.exceptionOrNull())
                assertEquals("player", gate.get { "player" })
            } finally { owner.cancel() }
        }
    }
}
