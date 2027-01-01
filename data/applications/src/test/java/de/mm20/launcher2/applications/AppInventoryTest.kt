package de.mm20.launcher2.applications

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class AppInventoryTest {
    private data class App(val user: Int, val pkg: String, val component: String, val label: String = component)
    private fun key(app: App) = app.user to (app.pkg to app.component)

    @Test fun repeatedPackageCallbacksReplaceRowsWithoutConflatingProfilesOrComponents() {
        val personal = App(0, "package", "Main")
        val secondary = App(0, "package", "Other")
        val work = App(10, "package", "Main")
        val different = App(0, "different", "Main")
        val newer = personal.copy(label = "New label")
        val matches: (App) -> Boolean = { it.user == 0 && it.pkg == "package" }
        val updated = replaceInventoryRows(listOf(personal, personal, work, different), matches, listOf(newer, secondary, newer), ::key)
        assertEquals(listOf(work, different, newer, secondary), updated)
        assertEquals(updated, replaceInventoryRows(updated, matches, listOf(newer, secondary), ::key))
        assertEquals(listOf(work, different), replaceInventoryRows(updated, matches, emptyList(), ::key))
    }

    @Test fun snapshotsRemoveProfilesAndReplaceEarlyCallbackRowsEvenWithEmptyProfiles() = runBlocking {
        val personal = App(0, "package", "Main")
        val work = App(10, "package", "Main")
        val clone = App(999, "clone", "Main")
        val initial = reconcileInventoryProfiles(
            listOf(personal, work, work), emptySet(), setOf(0, 10, 11),
            App::user, { user -> when (user) { 0 -> listOf(personal); 10 -> listOf(work); else -> emptyList() } }, ::key,
        )
        assertEquals(listOf(personal, work), initial)
        val loaded = mutableListOf<Int>()
        val after = reconcileInventoryProfiles(initial, setOf(0, 10, 11), setOf(0, 11, 999), App::user,
            { user -> loaded += user; listOf(clone) }, ::key)
        assertEquals(listOf(999), loaded)
        assertEquals(listOf(personal, clone), after)
    }

    @Test fun eventsWaitForEarlierQueryAndContinueAfterFailure() = runBlocking {
        val worker = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val errors = mutableListOf<Exception>()
            val queue = OrderedInventoryEvents(worker) { errors += it }
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val done = CompletableDeferred<Unit>()
            val observed = mutableListOf<String>()
            queue.enqueue { started.complete(Unit); release.await(); observed += "add" }
            queue.enqueue { observed += "remove" }
            queue.enqueue { throw IllegalStateException("profile vanished") }
            queue.enqueue { observed += "snapshot"; done.complete(Unit) }
            withTimeout(2000) { started.await() }
            assertTrue(observed.isEmpty())
            release.complete(Unit)
            withTimeout(2000) { done.await() }
            assertEquals(listOf("add", "remove", "snapshot"), observed)
            assertEquals(1, errors.size)
        } finally {
            worker.cancel()
        }
    }
}
