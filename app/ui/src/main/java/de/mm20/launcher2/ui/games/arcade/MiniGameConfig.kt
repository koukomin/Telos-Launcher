/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-manager
 */

package de.mm20.launcher2.ui.games.arcade

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

internal val ArcadeBlue = Color(0xFF608AFE)
internal val ArcadeTeal = Color(0xFF35B9BB)
internal val ArcadeCorner = 12.dp
internal val ArcadeCellGap = 4.dp

enum class MiniGame(
    @StringRes val titleRes: Int,
    val aspectRatio: Float = 1f,
    val realTime: Boolean = true,
) {
    GAME_2048(R.string.mini_game_2048, realTime = false),
    FLAPPY(R.string.mini_game_flappy),
    SNAKE(R.string.mini_game_snake),
    DINO(R.string.mini_game_dino),
    BLOCKS(R.string.mini_game_blocks, BLOCKS_ASPECT_RATIO),
    BRICKS(R.string.mini_game_bricks),
    MINER(R.string.mini_game_miner, realTime = false),
    PAIRS(R.string.mini_game_pairs, realTime = false),
}

/** Common state contract for all mini-games, exposes only what the shared UI layer needs. */
interface MiniGameStateBase {
    /** The round's score and the record it is measured against. */
    val points: GameScore

    val score: Int get() = points.value

    /** True while a round is being played: started, not over and not paused. */
    val isPlaying: Boolean

    val isGameOver: Boolean
    val isPaused: Boolean

    /** What the game counts besides its score, shown beside it while the round runs. */
    val stats: List<GameStat> get() = emptyList()

    /** Moments of a round the player feels, played by the arcade screen. */
    val haptics: GameHaptics

    fun restart()

    /** Pauses a running round. A game that is over, or not started yet, is left alone. */
    fun pause()

    fun resume()
}

/**
 * A game whose round starts with the player's first move and runs until it is lost. Holds the
 * started, over and paused flags such a round moves through, while the game keeps its own board
 * and resets it in [restart] beside [resetRound].
 */
@Stable
abstract class RoundGameState(
    initialHighScore: Int,
    onHighScoreUpdated: (Int) -> Unit
) : MiniGameStateBase {
    final override val points = GameScore(initialHighScore, onHighScoreUpdated)
    final override val haptics = GameHaptics()
    final override var isGameOver by mutableStateOf(false)
        protected set
    var isStarted by mutableStateOf(false)
        protected set
    final override var isPaused by mutableStateOf(false)
        private set

    final override val isPlaying get() = isStarted && !isGameOver && !isPaused

    final override fun pause() { if (isStarted && !isGameOver) isPaused = true }
    override fun resume() { isPaused = false }

    /** Scores from zero again with a round that has not started yet, part of every [restart]. */
    protected fun resetRound() {
        points.reset()
        isGameOver = false
        isStarted = false
        isPaused = false
    }
}

/**
 * A count a game keeps besides its score, such as the lines Blocks has cleared.
 *
 * @param of The most [value] can reach, such as the mines a Miner field holds, shown after it.
 */
@Immutable
data class GameStat(@param:StringRes val labelRes: Int, val value: Int, val of: Int? = null)

/**
 * A game's running score and the record it is measured against.
 *
 * Games keep it instead of two loose counters so the rule for beating a record, and saving it,
 * lives in one place: a game that can be lost in more than one way cannot commit the score on
 * some of those paths and forget it on the others.
 */
@Stable
class GameScore(initialHighScore: Int, private val onHighScoreUpdated: (Int) -> Unit) {
    var value by mutableIntStateOf(0)

    /** The record as saved, which the round's score is only taken into by [commit]. */
    var high by mutableIntStateOf(initialHighScore)
        private set

    // The record the round set out to beat, which a commit halfway through leaves in place
    private var roundStartHigh by mutableIntStateOf(initialHighScore)

    /** The record as it stands, the round's score included before it is saved. */
    val best: Int get() = maxOf(high, value)

    /** Whether the round has beaten the record it started against. */
    val isNewRecord: Boolean get() = value > roundStartHigh

    /**
     * Takes the round's score as the new record if it beats the old one. Called when a round
     * ends, and whenever one is left unfinished, so a record never depends on losing the round.
     */
    fun commit() {
        if (value > high) {
            high = value
            onHighScoreUpdated(high)
        }
    }

    /** Starts the score over, keeping a record the round set before it is thrown away. */
    fun reset() {
        commit()
        value = 0
        roundStartHigh = high
    }
}

/** How strongly a moment of a round is felt. */
enum class GameHaptic {
    /** Something small went right: a pipe passed, a brick broken, a pair matched. */
    Tick,

    /** A milestone: lines cleared, a wave or a board finished. */
    Reward
}

/**
 * Moments a game marks for the player to feel.
 *
 * Kept apart from the score, which also moves on things too frequent to feel, such as every row
 * of a soft drop in Blocks or every frame of the run in Dino.
 */
@Stable
class GameHaptics {
    private val _events = MutableSharedFlow<GameHaptic>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<GameHaptic> = _events.asSharedFlow()

    fun tick() {
        _events.tryEmit(GameHaptic.Tick)
    }

    fun reward() {
        _events.tryEmit(GameHaptic.Reward)
    }
}

@Stable
class MiniGameState(private val preferences: SharedPreferences) {
    private val games = mutableMapOf<MiniGame, MiniGameStateBase>()

    fun stateOf(game: MiniGame): MiniGameStateBase = games.getOrPut(game) {
        val key = game.name
        val highScore = preferences.getInt(key, 0)
        val save: (Int) -> Unit = { best ->
            if (best > preferences.getInt(key, 0)) {
                preferences.edit().putInt(key, best).apply()
            }
        }
        when (game) {
            MiniGame.GAME_2048 -> Game2048State(highScore, save)
            MiniGame.FLAPPY -> FlappyGameState(highScore, save)
            MiniGame.SNAKE -> SnakeGameState(highScore, save)
            MiniGame.DINO -> DinoGameState(highScore, save)
            MiniGame.BLOCKS -> BlocksGameState(highScore, save)
            MiniGame.BRICKS -> BricksGameState(highScore, save)
            MiniGame.MINER -> MinerGameState(highScore, save)
            MiniGame.PAIRS -> PairsGameState(highScore, save)
        }
    }
}
