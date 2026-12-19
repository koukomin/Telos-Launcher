package de.mm20.launcher2.ui.component.dragndrop

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DragHoverTest {
    @Test fun leavingAndReenteringStartsAFreshHover() = runBlocking {
        val hover = DragHover()
        val moves = mutableListOf<String>()
        launch(start = CoroutineStart.UNDISPATCHED) {
            hover.over("a") { moves.add("stale") }
        }
        hover.leave()
        hover.over("a") { moves.add("fresh") }
        hover.over("a") { moves.add("duplicate") }
        assertEquals(listOf("fresh"), moves)
    }

    @Test fun switchingTargetsCancelsOnlyThisContainer() = runBlocking {
        val first = DragHover()
        val second = DragHover()
        val moves = mutableListOf<String>()
        val jobs = listOf(first, second).mapIndexed { index, hover ->
            launch(start = CoroutineStart.UNDISPATCHED) {
                hover.over("a") { moves.add("a$index") }
            }
        }
        first.over("b") { moves.add("b") }
        jobs.forEach { it.join() }
        assertEquals(listOf("a1", "b"), moves.sorted())
    }
}
