package de.mm20.launcher2.ui.fit

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.*
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitStrengthCoach(repository: FitJournalRepository, onDismiss: () -> Unit, onWorkout: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workouts by remember(repository) { repository.observeTraining() }.collectAsStateWithLifecycle(emptyList())
    var move by rememberSaveable { mutableStateOf(FitMove.Push) }
    var continuous by rememberSaveable { mutableStateOf(false) }
    val prefs = remember(context) { FitDiary.prefs(context) }
    var baseline by rememberSaveable(move) { mutableStateOf(prefs.getString("coach-baseline-${move.name}", "").orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val entered = baseline.toIntOrNull()?.takeIf { it in 0..150 }
    val recent = remember(workouts, move) { workouts.mapNotNull {
        it.sets.filter { s -> s.moveKey == move.name }.map { s -> s.reps }.takeIf { reps -> reps.isNotEmpty() }
    }.take(2) }
    val plan = entered?.let { FitStrength.plan(it, recent) }
    val name = stringResource(move.label)
    val family = stringResource(if (move.pulling) I18nR.string.fit_pull else I18nR.string.fit_push)
    val title = if (move == FitMove.Push || move == FitMove.Pull) name else "$family · $name"
    val points = remember(workouts, move) { FitStrength.points(workouts, move.name) }
    val best = if (continuous) maxOf(entered ?: 0, points.maxOfOrNull { it.bestReps } ?: 0)
        else points.maxOfOrNull { it.totalReps } ?: 0

    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_coach)) },
        text = {
            LazyColumn(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!move.pulling, { move = FitMove.Push }, { Text(stringResource(I18nR.string.fit_push)) })
                        FilterChip(move.pulling, { move = FitMove.Pull }, { Text(stringResource(I18nR.string.fit_pull)) })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FitMove.entries.filter { it.pulling == move.pulling }.forEach { variant ->
                            FilterChip(move == variant, { move = variant }, { Text(stringResource(variant.label)) })
                        }
                    }
                }
                item {
                    androidx.compose.runtime.key(move) { FitFormDiagram(move) }
                    Text(stringResource(if (move.pulling) I18nR.string.fit_pull_form else I18nR.string.fit_push_form),
                        style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(move.muscles), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item {
                    Text(stringResource(I18nR.string.fit_goals), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!continuous, { continuous = false }, { Text(stringResource(I18nR.string.fit_goal_session)) })
                        FilterChip(continuous, { continuous = true }, { Text(stringResource(I18nR.string.fit_goal_single)) })
                    }
                    val goalLabel = stringResource(I18nR.string.fit_goals) + ": $best / 100"
                    Text(goalLabel)
                    LinearProgressIndicator(progress = { fitProgress(best, 100) },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = goalLabel })
                    OutlinedTextField(baseline, { raw ->
                        baseline = raw.filter { it in '0'..'9' }.take(3)
                        prefs.edit().putString("coach-baseline-${move.name}", baseline).apply()
                    }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(I18nR.string.fit_clean_reps)) },
                        isError = baseline.isNotBlank() && entered == null,
                        supportingText = if (baseline.isNotBlank() && entered == null) {
                            { Text(stringResource(I18nR.string.fit_clean_reps_range)) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (entered == 0) Text(stringResource(I18nR.string.fit_coach_zero),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (entered == 0 && !move.easier) {
                        TextButton(onClick = { move = if (move.pulling) FitMove.PullAssisted else FitMove.PushIncline }) {
                            Text(stringResource(if (move.pulling) I18nR.string.fit_assisted else I18nR.string.fit_incline))
                        }
                    }
                }
                if (plan != null) item {
                    Text("${plan.sets} × ${plan.reps} = ${plan.total} " + stringResource(I18nR.string.fit_reps),
                        style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(I18nR.string.fit_plan_hint, plan.restSeconds))
                    if (FitWorkoutDraftStore.load(context) != null) Text(stringResource(I18nR.string.fit_training) + " · " +
                        stringResource(I18nR.string.login_flow_continue), style = MaterialTheme.typography.bodySmall)
                }
                if (error) item { Text(stringResource(I18nR.string.od_save_failed), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            val active = FitWorkoutDraftStore.load(context)
            if (plan != null || active != null) Button(enabled = !saving, onClick = {
                if (active != null) { onWorkout(); return@Button }
                val next = plan ?: return@Button
                saving = true
                scope.launch {
                    try {
                        val routine = FitRoutine(id = "coach:${move.name}", title = title, moves = listOf(FitRoutineMove(title, next.sets, next.reps, 0.0, move.name)))
                        repository.saveRoutine(routine)
                        if (FitWorkoutDraftStore.load(context) == null) {
                            FitWorkoutDraftStore.save(context, FitWorkoutDraft.start(routine, workouts))
                        }
                        onWorkout()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { saving = false }
                }
            }) { Text(stringResource(if (active == null) I18nR.string.clock_start else I18nR.string.login_flow_continue)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun FitFormDiagram(move: FitMove) {
    var playing by rememberSaveable { mutableStateOf(false) }
    var position by rememberSaveable { mutableFloatStateOf(0f) }
    val phase by if (playing) {
        rememberInfiniteTransition(label = "form").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "rep",
        )
    } else rememberUpdatedState(position)
    val ink = MaterialTheme.colorScheme.onSurface
    val joint = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val k = min(size.width / 340f, size.height / 150f)
        val origin = Offset((size.width - 340f * k) / 2f, (size.height - 150f * k) / 2f)
        fun pt(x: Float, y: Float) = Offset(x, y)
        fun line(a: Offset, b: Offset, color: androidx.compose.ui.graphics.Color = ink, width: Float = 4f) =
            drawLine(color, origin + a * k, origin + b * k, width * k, StrokeCap.Round)
        fun dot(a: Offset, radius: Float = 4f) = drawCircle(joint, radius * k, origin + a * k)
        fun bend(a: Offset, b: Offset, bendSide: Float): Offset {
            val delta = b - a
            val d = delta.getDistance().coerceAtLeast(1f)
            val normal = Offset(-delta.y / d, delta.x / d)
            return (a + b) / 2f + normal * ((1f - d / 95f).coerceIn(0f, 1f) * 36f * bendSide)
        }
        if (move.pulling) {
            line(pt(56f, 27f), pt(284f, 27f), base, 7f)
            val grip = when (move) { FitMove.PullWide -> 73f; FitMove.PullNeutral -> 36f; FitMove.Chin -> 38f; else -> 50f }
            val y = 90f - 53f * phase
            val body = pt(170f, y)
            dot(body - pt(0f, 22f), 9f)
            for (direction in listOf(-1f, 1f)) {
                val shoulder = body + pt(direction * 23f, 2f)
                val wrist = pt(170f + direction * grip, 27f)
                val elbow = bend(wrist, shoulder, -direction)
                line(wrist, elbow); line(elbow, shoulder); line(shoulder, body); dot(wrist)
            }
            line(body, body + pt(0f, 23f))
            line(body + pt(0f, 23f), body + pt(-11f, 48f))
            line(body + pt(0f, 23f), body + pt(11f, 48f))
            if (move == FitMove.PullAssisted) {
                line(pt(170f, 27f), body + pt(0f, 49f), joint, 2f)
                line(body + pt(-17f, 49f), body + pt(17f, 49f), joint, 2f)
            }
        } else {
            line(pt(15f, 140f), pt(325f, 140f), base, 3f)
            val raisedHands = move == FitMove.PushIncline
            val raisedFeet = move == FitMove.PushDecline
            val toes = pt(49f, if (raisedFeet) 111f else 139f)
            val hand = pt(247f, if (raisedHands) 104f else 139f)
            if (raisedHands) { line(pt(220f, 104f), pt(290f, 104f), base); line(pt(280f, 104f), pt(280f, 140f), base) }
            if (raisedFeet) { line(pt(24f, 111f), pt(78f, 111f), base); line(pt(35f, 111f), pt(35f, 140f), base) }
            val shoulder = pt(230f + phase * 10f, hand.y - 65f + phase * 42f)
            val elbow = bend(shoulder, hand, 1f)
            line(toes, shoulder); line(shoulder, elbow); line(elbow, hand)
            dot(shoulder + pt(15f, -5f), 9f); dot(hand)
            if (move == FitMove.PushClose || move == FitMove.PushWide) {
                val spread = if (move == FitMove.PushClose) 12f else 37f
                line(pt(292f - spread, 42f), pt(292f + spread, 42f), base, 2f)
                dot(pt(292f - spread, 42f)); dot(pt(292f + spread, 42f))
            }
        }
    }
    Row {
        TextButton(onClick = { playing = !playing }) {
            Text(stringResource(if (playing) I18nR.string.music_widget_pause else I18nR.string.clock_start))
        }
    }
    val animationLabel = stringResource(I18nR.string.preference_category_animations)
    Slider(value = phase, onValueChange = { playing = false; position = it },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = animationLabel })
}
