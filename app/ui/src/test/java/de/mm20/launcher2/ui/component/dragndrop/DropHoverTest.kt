package de.mm20.launcher2.ui.component.dragndrop

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DropHoverTest {
    @Test
    fun leavingAndReenteringTheSameTargetRestartsTheHold() = runBlocking {
        val hover = DropHover()
        val moves = mutableListOf<String>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            hover.enter("a") { moves.add("stale") }
        }
        hover.clear()
        hover.enter("a") { moves.add("current") }
        first.join()
        assertEquals(listOf("current"), moves)
    }

    @Test
    fun switchingTargetsCancelsTheOldMoveAndRepeatedEventsMoveOnlyOnce() = runBlocking {
        val hover = DropHover()
        val moves = mutableListOf<String>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            hover.enter("a") { moves.add("a") }
        }
        hover.enter("b") { moves.add("b") }
        hover.enter("b") { moves.add("duplicate") }
        first.join()
        assertEquals(listOf("b"), moves)
    }
}
