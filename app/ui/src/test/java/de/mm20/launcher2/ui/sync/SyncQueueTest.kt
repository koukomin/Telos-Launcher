package de.mm20.launcher2.ui.sync

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test

class SyncQueueTest {
    @Test fun manualAndScheduledTriggersDoNotOverlap() = runBlocking {
        val first = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val manual = launch {
            SyncStore.lock.withLock {
                first.complete(Unit)
                release.await()
                order.add("manual")
            }
        }
        first.await()
        val scheduled = launch(start = CoroutineStart.UNDISPATCHED) { SyncStore.lock.withLock { order.add("scheduled") } }
        assertTrue(order.isEmpty())
        release.complete(Unit)
        joinAll(manual, scheduled)
        assertEquals(listOf("manual", "scheduled"), order)
    }

    @Test fun setupImportPreservesConfigAndPoliciesButRequiresFreshListings() {
        val setup = Setup(
            jobs = listOf(SyncJob(name = "Photos", local = "/storage/emulated/0/DCIM", remote = "vault:photos",
                direction = Direction.BOTH, initialized = true, retention = Retention(90), versioningEnabled = true,
                maxVersions = 10, maxAgeDays = 7, quotaMb = 128)),
            global = Retention(14),
        ).configured("[vault]\ntype = local\n")
        val bundle = SyncStore.export(setup, "fixture password")
        val restored = SyncStore.restore(Setup(), bundle, "fixture password")
        assertEquals(setup.copy(jobs = setup.jobs.map { it.copy(initialized = false) }), restored)
        assertEquals(setup.plain(), restored.plain())
        assertThrows(javax.crypto.AEADBadTagException::class.java) { SyncStore.restore(Setup(), bundle, "wrong password") }
    }
}
