package de.mm20.launcher2.ui.component.dragndrop

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DropHoverTest {
    private data class Item(val key: String, val index: Int)

    private val source = Item("source", 0)
    private val first = Item("first", 1)
    private val second = Item("second", 2)
    private var visible = listOf(source, first, second)
    private val moves = mutableListOf<Pair<Int, Int>>()
    private val hover = DropHover({ visible }, Item::key) { from, to ->
        moves.add(from.index to to.index)
    }

    @Test
    fun leavingCancelsPendingMoveAndAllowsReentry() = runBlocking {
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { hover.enter(source, first) }
        hover.clear()
        pending.join()
        assertTrue(moves.isEmpty())
        hover.enter(source, first)
        assertEquals(listOf(0 to 1), moves)
    }

    @Test
    fun switchingTargetsMovesOnceWithFreshIndices() = runBlocking {
        launch(start = CoroutineStart.UNDISPATCHED) { hover.enter(source, first) }
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { hover.enter(source, second) }
        visible = listOf(second.copy(index = 0), source.copy(index = 1))
        hover.enter(source, second)
        pending.join()
        assertEquals(listOf(1 to 0), moves)
    }

    @Test
    fun removedTargetCannotMoveItsReplacement() = runBlocking {
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { hover.enter(source, first) }
        visible = listOf(source, second.copy(index = 1))
        pending.join()
        assertTrue(moves.isEmpty())
    }
}
