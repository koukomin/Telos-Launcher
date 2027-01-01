package de.mm20.launcher2.ui.games

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.games.arcade.BlocksGame
import de.mm20.launcher2.ui.games.arcade.BlocksGameState
import de.mm20.launcher2.ui.games.arcade.BricksGame
import de.mm20.launcher2.ui.games.arcade.BricksGameState
import de.mm20.launcher2.ui.games.arcade.DinoGame
import de.mm20.launcher2.ui.games.arcade.DinoGameState
import de.mm20.launcher2.ui.games.arcade.FlappyBirdGame
import de.mm20.launcher2.ui.games.arcade.FlappyGameState
import de.mm20.launcher2.ui.games.arcade.Game2048Board
import de.mm20.launcher2.ui.games.arcade.Game2048State
import de.mm20.launcher2.ui.games.arcade.GameHaptic
import de.mm20.launcher2.ui.games.arcade.MinerGame
import de.mm20.launcher2.ui.games.arcade.MinerGameState
import de.mm20.launcher2.ui.games.arcade.MiniGame
import de.mm20.launcher2.ui.games.arcade.MiniGameState
import de.mm20.launcher2.ui.games.arcade.PairsGame
import de.mm20.launcher2.ui.games.arcade.PairsGameState
import de.mm20.launcher2.ui.games.arcade.SnakeGame
import de.mm20.launcher2.ui.games.arcade.SnakeGameState
import de.mm20.launcher2.ui.layout.UiSpacing
import kotlinx.serialization.Serializable

@Serializable
data class ArcadeRoute(val game: MiniGame) : NavKey

@Composable
fun ArcadeScreen(game: MiniGame) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val haptics = LocalHapticFeedback.current
    val state = remember(context, game) {
        MiniGameState(context.getSharedPreferences("telos_arcade_scores", Context.MODE_PRIVATE)).stateOf(game)
    }
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (game.realTime) state.pause()
                state.points.commit()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            state.points.commit()
        }
    }
    LaunchedEffect(state, haptics) {
        state.haptics.events.collect {
            haptics.performHapticFeedback(
                when (it) {
                    GameHaptic.Tick -> HapticFeedbackType.TextHandleMove
                    GameHaptic.Reward -> HapticFeedbackType.LongPress
                },
            )
        }
    }
    var confirmRestart by remember(game) { mutableStateOf(false) }
    var resumeAfterRestartCancel by remember(game) { mutableStateOf(false) }
    fun requestRestart() {
        if ((state.isPlaying || state.isPaused) && !state.isGameOver) {
            // A real-time round must not keep running behind the dialog.
            resumeAfterRestartCancel = state.isPlaying
            if (game.realTime) state.pause()
            confirmRestart = true
        } else {
            state.restart()
        }
    }
    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = {
                confirmRestart = false
                if (resumeAfterRestartCancel) state.resume()
            },
            title = { Text(stringResource(I18nR.string.cfit_games_restart_title)) },
            text = { Text(stringResource(I18nR.string.cfit_games_restart_body)) },
            confirmButton = {
                TextButton(onClick = { confirmRestart = false; state.restart() }) {
                    Text(stringResource(I18nR.string.telos_shizuku_card_restart))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmRestart = false
                    if (resumeAfterRestartCancel) state.resume()
                }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }
    PreferenceScreen(title = { Text(stringResource(game.titleRes)) }) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Content)) {
                Text(
                    stringResource(I18nR.string.mini_game_score, state.points.value),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(stringResource(I18nR.string.mini_game_best, state.points.best))
                for (stat in state.stats) {
                    val count = stat.of?.let { "${stat.value}/$it" } ?: stat.value.toString()
                    Text("${stringResource(stat.labelRes)}: $count")
                }
                if (state.isGameOver) {
                    Text(
                        stringResource(I18nR.string.mini_game_game_over),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                    if (game.realTime && !state.isGameOver) {
                        OutlinedButton(
                            enabled = state.isPlaying || state.isPaused,
                            onClick = { if (state.isPaused) state.resume() else state.pause() },
                        ) {
                            Text(stringResource(if (state.isPaused) I18nR.string.telos_store_resume else I18nR.string.telos_store_pause))
                        }
                    }
                    OutlinedButton(onClick = { requestRestart() }) {
                        Text(stringResource(I18nR.string.telos_shizuku_card_restart))
                    }
                }
            }
        }
        item {
            BoxWithConstraints(
                Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Content),
                contentAlignment = Alignment.Center,
            ) {
                val width = minOf(maxWidth, 400.dp * game.aspectRatio)
                Box(Modifier.size(width, width / game.aspectRatio)) {
                    when (state) {
                        is Game2048State -> Game2048Board(state)
                        is FlappyGameState -> FlappyBirdGame(state)
                        is SnakeGameState -> SnakeGame(state)
                        is DinoGameState -> DinoGame(state)
                        is BlocksGameState -> BlocksGame(state)
                        is BricksGameState -> BricksGame(state)
                        is MinerGameState -> MinerGame(state)
                        is PairsGameState -> PairsGame(state)
                    }
                    if (state.isPaused || state.isGameOver) {
                        val action = if (state.isGameOver) state::restart else state::resume
                        val label = if (state.isGameOver) I18nR.string.au3_sysa_try_again else I18nR.string.telos_store_resume
                        val overlayLabel = stringResource(label)
                        Box(
                            modifier = Modifier.matchParentSize()
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
                                .semantics {
                                    contentDescription = overlayLabel
                                    role = Role.Button
                                }
                                .clickable(onClick = action),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = overlayLabel,
                                color = androidx.compose.ui.graphics.Color.White,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(UiSpacing.Content).clearAndSetSemantics {},
                            )
                        }
                    }
                }
            }
        }
    }
}
