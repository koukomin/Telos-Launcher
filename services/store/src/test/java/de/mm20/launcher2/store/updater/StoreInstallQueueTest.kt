package de.mm20.launcher2.store.updater

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class StoreInstallQueueTest {
    private fun request(id: String, packageName: String? = "app.$id", launcher: Boolean = false) =
        StoreQueueEntry(id, packageName, id, launcher)

    @Test fun limitsSharedWorkAndRunsLauncherLast() = runBlocking {
        val queue = StoreInstallQueue({ true }, {}, {})
        val release = List(5) { CompletableDeferred<Unit>() }
        val started = mutableListOf<Int>()
        val jobs = (0..4).map { index ->
            async(start = CoroutineStart.UNDISPATCHED) {
                queue.run(request("$index", launcher = index == 4)) {
                    started += index
                    release[index].await()
                    index
                }
            }
        }
        withTimeout(2_000) {
            queue.state.first { it.entries.count { entry -> entry.phase == StoreQueuePhase.Downloading } == 3 }
        }
        // The worker is admitted before its body starts, so wait for all three actual bodies.
        withTimeout(2_000) { while (started.size < 3) kotlinx.coroutines.yield() }
        assertEquals(listOf(0, 1, 2), started)
        assertEquals(2, queue.state.value.entries.count { it.phase == StoreQueuePhase.Queued })
        release[0].complete(Unit)
        withTimeout(2_000) { while (3 !in started) kotlinx.coroutines.yield() }
        assertFalse(4 in started)
        release[1].complete(Unit); release[2].complete(Unit); release[3].complete(Unit)
        withTimeout(2_000) { while (4 !in started) kotlinx.coroutines.yield() }
        assertEquals(listOf(0, 1, 2, 3, 4), started)
        release[4].complete(Unit)
        assertEquals((0..4).toList(), jobs.awaitAll())
        assertTrue(queue.state.value.entries.isEmpty())
    }

    @Test fun serialModeDeduplicatesItemAndPackageAndCancelsQueuedWork() = runBlocking {
        val queue = StoreInstallQueue({ false }, {}, {})
        val active = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(request("a")) { active.await(); "a" }
        }
        withTimeout(2_000) { queue.state.first { it.entries.single().phase == StoreQueuePhase.Downloading } }
        assertNull(queue.run(request("a")) { error("duplicate item ran") })
        assertNull(queue.run(request("b", "app.a")) { error("duplicate package ran") })
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(request("c")) { error("cancelled queued task ran") }
        }
        assertEquals(StoreQueuePhase.Queued, queue.state.value.entries.last().phase)
        queue.cancel("c")
        assertNull(second.await())
        active.complete(Unit)
        assertEquals("a", first.await())
    }

    @Test fun pausesQueuedAndActiveWorkAndDoesNotCancelInstallationHandoff() = runBlocking {
        val paused = mutableSetOf<String>()
        val queue = StoreInstallQueue({ true }, { paused += it }, { paused -= it })
        val reachInstall = CompletableDeferred<Unit>()
        val terminal = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(request("a")) {
                reachInstall.await()
                assertTrue(queue.beginInstall("a", "app.a"))
                terminal.await()
                "installed"
            }
        }
        withTimeout(2_000) { queue.state.first { it.entries.single().phase == StoreQueuePhase.Downloading } }
        queue.pauseAll()
        assertTrue("a" in paused)
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(request("b")) { error("paused task unexpectedly admitted") }
        }
        reachInstall.complete(Unit)
        assertEquals(StoreQueuePhase.Queued, queue.state.value.entries.last().phase)
        queue.cancel("b")
        assertNull(second.await())
        queue.resumeAll()
        withTimeout(2_000) { queue.state.first { it.entries.single().phase == StoreQueuePhase.Installing } }
        assertFalse("a" in paused)
        queue.cancelAll()
        assertFalse(first.isCompleted)
        terminal.complete(Unit)
        assertEquals("installed", first.await())
    }

    @Test fun unknownPackageCannotClaimAlreadyReservedPackageAndNewProcessStartsEmpty() = runBlocking {
        val queue = StoreInstallQueue({ true }, {}, {})
        val terminal = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(request("a")) {
                assertTrue(queue.beginInstall("a", "app.a"))
                terminal.await()
                true
            }
        }
        withTimeout(2_000) { queue.state.first { it.entries.single().phase == StoreQueuePhase.Installing } }
        assertEquals(false, queue.run(request("unknown", null)) { queue.beginInstall("unknown", "app.a") })
        val recreated = StoreInstallQueue({ true }, {}, {})
        assertTrue(recreated.state.value.entries.isEmpty())
        assertFalse(recreated.state.value.paused)
        terminal.complete(Unit)
        assertEquals(true, first.await())
    }
    @Test fun cancelActiveThenExplicitRetryAndPauseBeforeFirstAdmission() = runBlocking {
        val queue = StoreInstallQueue({ false }, {}, {})
        queue.pauseAll()
        val entered = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        val task = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(request("retry")) {
                entered.complete(Unit)
                hold.await()
                true
            }
        }
        assertEquals(StoreQueuePhase.Queued, queue.state.value.entries.single().phase)
        assertFalse(entered.isCompleted)
        queue.resumeAll()
        withTimeout(2_000) { entered.await() }
        queue.cancelAll()
        assertNull(task.await())
        assertTrue(queue.state.value.entries.isEmpty())
        assertEquals(true, queue.run(request("retry")) { true })
    }
    @Test fun handedOffTimeoutKeepsReservationUntilMonitorActuallyResolves() = runBlocking {
        val queue = StoreInstallQueue({ true }, {}, {})
        val terminal = CompletableDeferred<Unit>()
        assertEquals("pending", queue.run(request("a")) {
            assertTrue(queue.beginInstall("a", "app.a"))
            queue.retainPending("a") { terminal.await() }
            "pending"
        })
        assertTrue(queue.state.value.entries.single().awaitingResult)
        queue.cancelAll()
        assertTrue(queue.state.value.entries.single().awaitingResult)
        assertNull(queue.run(request("a")) { error("duplicate item admitted") })
        assertNull(queue.run(request("other", "app.a")) { error("duplicate package admitted") })
        terminal.complete(Unit)
        withTimeout(2_000) { queue.state.first { it.entries.isEmpty() } }
        assertEquals("retry", queue.run(request("a")) { "retry" })
    }

    @Test fun matchesResultsByExactSessionOrExternalHandoffNotPackageOnly() {
        val session = de.mm20.launcher2.store.installer.InstallResult.Pending(sessionId = 12)
        val external = de.mm20.launcher2.store.installer.InstallResult.Pending(handoffId = "current")
        fun event(sessionId: Int? = null, handoffId: String? = null) =
            de.mm20.launcher2.store.installer.InstallEvent("app.a", true, "", sessionId, handoffId)
        assertFalse(event(13).matches(session))
        assertTrue(event(12).matches(session))
        assertFalse(event().matches(session))
        assertFalse(event(handoffId = "old").matches(external))
        assertTrue(event(handoffId = "current").matches(external))
    }
}
