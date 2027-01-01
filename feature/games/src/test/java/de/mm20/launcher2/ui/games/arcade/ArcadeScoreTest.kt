/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-manager
 */

package de.mm20.launcher2.ui.games.arcade

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class ArcadeScoreTest {
    private val saved = mutableListOf<Int>()
    private val score = GameScore(initialHighScore = 10, onHighScoreUpdated = { saved.add(it) })

    @Test
    fun `a record set in a round started over is kept`() {
        score.value = 15
        score.reset()

        assertEquals(0, score.value)
        assertEquals(15, score.high)
        assertEquals(listOf(15), saved)
    }

    @Test
    fun `a round that falls short of the record saves nothing`() {
        score.value = 10
        score.reset()

        assertEquals(10, score.high)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `a record saved halfway through still counts as the round's own`() {
        score.value = 12
        score.commit()
        score.value = 14

        assertTrue(score.isNewRecord)
        assertEquals(14, score.best)

        score.commit()
        assertEquals(listOf(12, 14), saved)
    }

    @Test
    fun `the next round measures itself against the record the last one set`() {
        score.value = 15
        score.reset()
        score.value = 12

        assertFalse(score.isNewRecord)
        assertEquals(15, score.best)
    }

    @Test
    fun `a 2048 record survives starting over before the board fills`() {
        val records = mutableListOf<Int>()
        val game = Game2048State(initialHighScore = 4, onHighScoreUpdated = { records.add(it) })

        fun mergeTwoTiles() {
            game.board.forEach { it.fill(0) }
            game.board[0][0] = 2
            game.board[0][1] = 2
            game.move(Direction.LEFT)
        }

        mergeTwoTiles()
        mergeTwoTiles()
        assertFalse(game.isGameOver)
        assertEquals(8, game.score)
        assertTrue(game.points.isNewRecord)

        game.restart()
        assertEquals(0, game.score)
        assertEquals(8, game.points.high)
        assertEquals(listOf(8), records)
    }

    @Test
    fun realTimeGamesPauseAfterPlayerStartsTheRound() {
        val snake = SnakeGameState().apply { swipe(SnakeDir.UP) }
        val flappy = FlappyGameState().apply { tap() }
        val dino = DinoGameState().apply { tap() }
        val bricks = BricksGameState().apply { launch() }
        val blocks = BlocksGameState().apply { start() }
        for (game in listOf(snake, flappy, dino, bricks, blocks)) {
            assertTrue(game.isPlaying)
            game.pause()
            assertTrue(game.isPaused)
            assertFalse(game.isPlaying)
            game.resume()
            assertTrue(game.isPlaying)
        }
    }

    @Test
    fun revealsAndFlipsRespectGameRules() {
        val miner = MinerGameState()
        miner.toggleFlag(0)
        miner.reveal(0)
        assertFalse(miner.isRevealed(0))
        miner.toggleFlag(0)
        miner.reveal(0)
        assertTrue(miner.score > 0)
        assertFalse(miner.isGameOver)

        val pairs = PairsGameState()
        val matching = pairs.cards.indices.first { it != 0 && pairs.cards[it] == pairs.cards[0] }
        pairs.flip(0)
        pairs.flip(matching)
        assertTrue(pairs.hasPendingPair)
        pairs.resolvePair()
        assertTrue(pairs.score > 0)
        assertTrue(pairs.isFaceUp(matching))
    }

    @Test
    fun pairsMismatchCostsAStrikeAndMatchedCardsStayUp() {
        val pairs = PairsGameState()
        val other = pairs.cards.indices.first { pairs.cards[it] != pairs.cards[0] }
        val strikesBefore = pairs.strikes
        pairs.flip(0)
        pairs.flip(other)
        pairs.resolvePair()
        assertEquals(strikesBefore - 1, pairs.strikes)
        assertFalse(pairs.isFaceUp(0))
        assertFalse(pairs.isGameOver)
    }

    @Test
    fun minerRestartClearsFlagsAndScore() {
        val miner = MinerGameState()
        miner.toggleFlag(0)
        miner.toggleFlag(1)
        assertEquals(2, miner.flagsPlaced)
        miner.restart()
        assertEquals(0, miner.flagsPlaced)
        assertEquals(0, miner.score)
        assertFalse(miner.isGameOver)
        assertFalse(miner.isFlagged(0))
    }
}
