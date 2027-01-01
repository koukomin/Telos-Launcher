package de.mm20.launcher2.services.speech

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SpeechSessionCoordinatorTest {
    private class FakeModel(val language: String) {
        val closes = AtomicInteger()
        val closed = CompletableDeferred<Unit>()
        fun close() {
            closes.incrementAndGet()
            closed.complete(Unit)
        }
    }

    private fun workerScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test fun stopBeforeAdmissionCannotStartAQueuedRecording() = runBlocking {
        val sessions = SpeechSessionCoordinator<FakeModel>({ it.close() }, Dispatchers.Default)
        val scope = workerScope()
        try {
            val starts = AtomicInteger()
            val old = sessions.begin()
            sessions.stop()
            sessions.launch(old, scope) { starts.incrementAndGet() }
            val fresh = sessions.begin()
            val started = CompletableDeferred<Unit>()
            sessions.launch(fresh, scope) { starts.incrementAndGet(); started.complete(Unit) }
            withTimeout(2_000) { started.await() }
            assertEquals(1, starts.get())
        } finally { sessions.stop(releaseModel = true); scope.cancel() }
    }

    @Test fun alreadyCanceledRecordingScopeCannotLeaveStuckAdmission() = runBlocking {
        val sessions = SpeechSessionCoordinator<FakeModel>({ it.close() }, Dispatchers.Default)
        val canceled = CoroutineScope(Job().apply { cancel() } + Dispatchers.Default)
        val good = workerScope()
        try {
            val starts = AtomicInteger()
            sessions.launch(sessions.begin(), canceled) { starts.incrementAndGet() }
            val started = CompletableDeferred<Unit>()
            sessions.launch(sessions.begin(), good) { starts.incrementAndGet(); started.complete(Unit) }
            withTimeout(2_000) { started.await() }
            assertEquals(1, starts.get())
        } finally { sessions.stop(releaseModel = true); good.cancel() }
    }

    @Test fun releaseDoesNotCloseModelUntilWorkerFinallyClosesItsRecognizer() = runBlocking {
        val sessions = SpeechSessionCoordinator<FakeModel>({ it.close() }, Dispatchers.Default)
        val scope = workerScope()
        val started = CompletableDeferred<FakeModel>()
        val enteredCleanup = CompletableDeferred<Unit>()
        val finishCleanup = CompletableDeferred<Unit>()
        try {
            sessions.launch(sessions.begin(), scope) {
                val model = sessions.modelFor("el") { FakeModel("el") }
                started.complete(model)
                try { awaitCancellation() } finally {
                    withContext(NonCancellable) {
                        // Model is still in use during native recognizer cleanup.
                        assertEquals(0, model.closes.get())
                        enteredCleanup.complete(Unit)
                        finishCleanup.await()
                        assertEquals(0, model.closes.get())
                    }
                }
            }
            val model = withTimeout(2_000) { started.await() }
            sessions.stop(releaseModel = true)
            withTimeout(2_000) { enteredCleanup.await() }
            assertEquals(0, model.closes.get())
            finishCleanup.complete(Unit)
            withTimeout(2_000) { model.closed.await() }
            assertEquals(1, model.closes.get())
        } finally {
            finishCleanup.complete(Unit)
            sessions.stop(releaseModel = true)
            scope.cancel()
        }
    }

    @Test fun modelReusedForSameLanguageAndClosedBeforeDifferentLanguage() = runBlocking {
        val sessions = SpeechSessionCoordinator<FakeModel>({ it.close() }, Dispatchers.Default)
        val scope = workerScope()
        try {
            suspend fun record(lang: String): FakeModel {
                val model = CompletableDeferred<FakeModel>()
                sessions.launch(sessions.begin(), scope) {
                    model.complete(sessions.modelFor(lang) { FakeModel(lang) })
                }
                return withTimeout(2_000) { model.await() }
            }
            val greek = record("el")
            assertSame(greek, record("el"))
            assertEquals(0, greek.closes.get())
            val english = record("en")
            assertNotSame(greek, english)
            assertEquals("en", english.language)
            assertEquals(1, greek.closes.get())
            sessions.stop(releaseModel = true)
            withTimeout(2_000) { english.closed.await() }
            assertEquals(1, english.closes.get())
        } finally { sessions.stop(releaseModel = true); scope.cancel() }
    }

    @Test fun releaseDuringModelLoadingClosesOnlyAfterNativeWorkEnds() = runBlocking {
        val sessions = SpeechSessionCoordinator<FakeModel>({ it.close() }, Dispatchers.Default)
        val scope = workerScope()
        val loadStarted = CompletableDeferred<Unit>()
        val finishLoad = java.util.concurrent.CountDownLatch(1)
        val model = FakeModel("el")
        try {
            sessions.launch(sessions.begin(), scope) {
                try {
                    sessions.modelFor("el") {
                        loadStarted.complete(Unit)
                        // Model construction is a blocking native call.
                        finishLoad.await()
                        model
                    }
                } finally {
                    assertEquals(0, model.closes.get())
                }
            }
            withTimeout(2_000) { loadStarted.await() }
            sessions.stop(releaseModel = true)
            assertEquals(0, model.closes.get())
            finishLoad.countDown()
            withTimeout(2_000) { model.closed.await() }
            assertEquals(1, model.closes.get())
        } finally {
            finishLoad.countDown()
            sessions.stop(releaseModel = true)
            scope.cancel()
        }
    }

    @Test fun oldResultsCannotPublishAfterStopOrNewGeneration() {
        val sessions = SpeechSessionCoordinator<FakeModel>({ it.close() }, Dispatchers.Default)
        val results = mutableListOf<String>()
        val privateGeneration = sessions.begin()
        assertTrue(sessions.publishIfCurrent(privateGeneration) { results += "current" })
        sessions.stop()
        assertFalse(sessions.publishIfCurrent(privateGeneration) { results += "stale" })
        val next = sessions.begin()
        assertFalse(sessions.publishIfCurrent(privateGeneration) { results += "private-stale" })
        assertTrue(sessions.publishIfCurrent(next) { results += "next" })
        assertEquals(listOf("current", "next"), results)
    }
}
