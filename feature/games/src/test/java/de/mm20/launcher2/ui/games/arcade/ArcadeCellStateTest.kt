package de.mm20.launcher2.ui.games.arcade

import org.junit.Assert.assertEquals
import org.junit.Test

class ArcadeCellStateTest {

    @Test
    fun `hidden miner cell never announces a mine`() {
        assertEquals(MinerCellState.Hidden, minerCellState(revealed = false, flagged = false, mine = true, count = 0))
        assertEquals(MinerCellState.Hidden, minerCellState(revealed = false, flagged = false, mine = false, count = 3))
        assertEquals(MinerCellState.Flagged, minerCellState(revealed = false, flagged = true, mine = true, count = 0))
    }

    @Test
    fun `revealed miner cell announces mine empty or number`() {
        assertEquals(MinerCellState.Mine, minerCellState(revealed = true, flagged = false, mine = true, count = 0))
        assertEquals(MinerCellState.Empty, minerCellState(revealed = true, flagged = false, mine = false, count = 0))
        assertEquals(MinerCellState.Number, minerCellState(revealed = true, flagged = false, mine = false, count = 4))
    }
}
