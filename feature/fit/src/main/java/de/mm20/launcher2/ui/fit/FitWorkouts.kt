package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitHealthSharing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

@Composable
internal fun FitWorkoutsDialog(repository: FitJournalRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val routines by remember(repository) { repository.observeRoutines() }.collectAsStateWithLifecycle(emptyList())
    val history by remember(repository) { repository.observeTraining() }.collectAsStateWithLifecycle(emptyList())
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var sessionJson by rememberSaveable { mutableStateOf<String?>(null) }
    var savedDraft by remember { mutableStateOf(FitWorkoutDraftStore.load(context)) }
    var discardDraft by rememberSaveable { mutableStateOf(false) }
    var inspection by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val editing = routines.firstOrNull { it.id == editor }
    val active = FitWorkoutDraftStore.decode(sessionJson)
    val inspected = history.firstOrNull { it.id == inspection }

    if (editor == "" || editing != null) {
        FitRoutineEditor(editing, repository) { editor = null }
        return
    }
    if (active != null) {
        FitTrainingSession(active, history, repository, onDismiss = {
            sessionJson = null
            savedDraft = FitWorkoutDraftStore.load(context)
        }, onComplete = {
            FitWorkoutDraftStore.clear(context, active.id)
            FitWorkoutRest.cancel(context)
            savedDraft = null
            sessionJson = null
            showHistory = true
            scope.launch { FitHealthSharing.tryFlush(context.applicationContext, repository) }
        })
        return
    }
    if (discardDraft && savedDraft != null) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { discardDraft = false },
            title = { Text(stringResource(I18nR.string.fit_discard_workout)) },
            confirmButton = { TextButton(onClick = {
                savedDraft?.let { FitWorkoutDraftStore.clear(context, it.id) }
                FitWorkoutRest.cancel(context)
                savedDraft = null
                discardDraft = false
            }) { Text(stringResource(I18nR.string.hc_delete)) } },
            dismissButton = { TextButton(onClick = { discardDraft = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
        return
    }
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(I18nR.string.hc_delete)) },
            text = { Text(routines.firstOrNull { it.id == id }?.title.orEmpty()) },
            containerColor = virtualAppPopup(),
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        try { repository.removeRoutine(id) } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = true }
                    }
                }) { Text(stringResource(I18nR.string.hc_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (inspection == null) onDismiss() else inspection = null },
        title = { Text(inspected?.title ?: stringResource(I18nR.string.fit_training)) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (inspected != null) {
                    item { Text(inspected.day) }
                    itemsIndexed(inspected.sets) { index, set ->
                        Text("${index + 1}. ${set.name} · ${set.reps} × ${FitServing.display(set.kg)} kg")
                    }
                } else {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { editor = "" }) { Text(stringResource(I18nR.string.fit_new_routine)) }
                            TextButton(onClick = { showHistory = !showHistory }) { Text(stringResource(I18nR.string.freeze_dashboard_history)) }
                        }
                        if (error) Text(stringResource(I18nR.string.pdft_error_title))
                    }
                    savedDraft?.let { draft ->
                        item {
                            FitWorkoutResumeCard(draft.routine.title,
                                onResume = { sessionJson = FitWorkoutDraftStore.encode(draft) },
                                onDiscard = { discardDraft = true })
                            HorizontalDivider()
                        }
                    }
                    if (showHistory) {
                        items(history, key = { "history:${it.id}" }) { workout ->
                            TextButton(onClick = { inspection = workout.id }) { Text("${workout.title} · ${workout.day}") }
                        }
                    } else {
                        items(routines, key = { it.id }) { routine ->
                            Text(routine.title, style = MaterialTheme.typography.titleMedium)
                            FlowRow {
                                FilledTonalButton(enabled = savedDraft == null, onClick = {
                                    val draft = FitWorkoutDraft.start(routine, history)
                                    FitWorkoutDraftStore.save(context, draft)
                                    savedDraft = draft
                                    sessionJson = FitWorkoutDraftStore.encode(draft)
                                }) { Text(stringResource(I18nR.string.clock_start)) }
                                TextButton(onClick = { editor = routine.id }) { Text(stringResource(I18nR.string.edit)) }
                                TextButton(onClick = { deleting = routine.id }) { Text(stringResource(I18nR.string.hc_delete)) }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (inspection == null) onDismiss() else inspection = null }) {
                Text(stringResource(I18nR.string.close))
            }
        },
    )
}

@Composable
internal fun FitWorkoutResumeCard(title: String, onResume: () -> Unit, onDiscard: () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    FlowRow {
        FilledTonalButton(onClick = onResume) { Text(stringResource(I18nR.string.login_flow_continue)) }
        TextButton(onClick = onDiscard) { Text(stringResource(I18nR.string.hc_delete)) }
    }
}

@Serializable
private data class FitDraftMove(val name: String = "", val sets: String = "3", val reps: String = "10", val kg: String = "0", val moveKey: String? = null)

@Composable
private fun FitRoutineEditor(existing: FitRoutine?, repository: FitJournalRepository, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val codec = remember { ListSerializer(FitDraftMove.serializer()) }
    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var encodedMoves by rememberSaveable(existing?.id) {
        mutableStateOf(Json.encodeToString(codec, existing?.moves?.map {
            FitDraftMove(it.name, it.sets.toString(), it.reps.toString(), FitServing.display(it.kg), it.moveKey)
        } ?: listOf(FitDraftMove())))
    }
    val moves = remember(encodedMoves) { Json.decodeFromString(codec, encodedMoves) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val updated = moves.map { move ->
        FitRoutineMove(move.name.trim(), move.sets.toIntOrNull() ?: 0, move.reps.toIntOrNull() ?: 0, workoutKg(move.kg) ?: -1.0, move.moveKey)
    }
    val draft = FitRoutine(existing?.id ?: "", title.trim(), updated)
    fun change(index: Int, move: FitDraftMove) {
        encodedMoves = Json.encodeToString(codec, moves.mapIndexed { i, old -> if (i == index) move else old })
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(I18nR.string.fit_new_routine)) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(title, { title = it.take(120) }, label = { Text(stringResource(I18nR.string.au10_radio_name)) }, singleLine = true)
                    if (error) Text(stringResource(I18nR.string.od_save_failed))
                }
                itemsIndexed(moves) { index, move ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(move.name, { change(index, move.copy(name = it.take(120), moveKey = null)) },
                            label = { Text(stringResource(I18nR.string.fit_exercise)) }, singleLine = true)
                        WorkoutNumber(move.sets, { change(index, move.copy(sets = it)) }, stringResource(I18nR.string.fit_sets))
                        WorkoutNumber(move.reps, { change(index, move.copy(reps = it)) }, stringResource(I18nR.string.fit_reps))
                        WorkoutNumber(move.kg, { change(index, move.copy(kg = it)) }, "kg", decimal = true)
                        if (moves.size > 1) TextButton(onClick = {
                            encodedMoves = Json.encodeToString(codec, moves.filterIndexed { i, _ -> i != index })
                        }) { Text(stringResource(I18nR.string.hc_delete)) }
                    }
                    HorizontalDivider()
                }
                if (moves.size < 20) item {
                    TextButton(onClick = { encodedMoves = Json.encodeToString(codec, moves + FitDraftMove()) }) {
                        Text(stringResource(I18nR.string.fit_add_exercise))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && FitPlanningCodec.validRoutine(draft.copy(id = "draft")), onClick = {
                busy = true
                scope.launch {
                    try { repository.saveRoutine(draft.copy(id = existing?.id ?: UUID.randomUUID().toString())); onDismiss() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

@Composable
private fun FitTrainingSession(
    draft: FitWorkoutDraft,
    history: List<FitTraining>,
    repository: FitJournalRepository,
    onDismiss: () -> Unit,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    val routine = draft.routine
    val scope = rememberCoroutineScope()
    val codec = remember { ListSerializer(FitDraftSet.serializer()) }
    val previous = remember(routine, history) { routine.moves.associate { it.name to FitPlanningCodec.previousSets(history, it.name, it.moveKey) } }
    var encoded by rememberSaveable(draft.id) { mutableStateOf(Json.encodeToString(codec, draft.sets)) }
    val sets = remember(encoded) { Json.decodeFromString(codec, encoded) }
    val startedAt = draft.startedAt
    val workoutId = draft.id
    var restSeconds by rememberSaveable(draft.id) { mutableIntStateOf(draft.restSeconds) }
    var restUntil by rememberSaveable(draft.id) { mutableLongStateOf(draft.restUntil) }
    var restLeft by remember { mutableLongStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var restNotifications by remember { mutableStateOf(FitWorkoutRest.enabled(context)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        restNotifications = granted && FitWorkoutRest.canNotify(context)
        FitWorkoutRest.setEnabled(context, restNotifications)
        if (restNotifications && restUntil > System.currentTimeMillis()) FitWorkoutRest.schedule(context, restUntil)
    }

    fun persist(updated: List<FitDraftSet> = sets, seconds: Int = restSeconds, until: Long = restUntil) {
        FitWorkoutDraftStore.save(context, draft.copy(sets = updated, restSeconds = seconds, restUntil = until))
    }
    fun close() { onDismiss() }

    LaunchedEffect(restUntil) {
        do {
            restLeft = ((restUntil - System.currentTimeMillis() + 999) / 1000).coerceIn(0, 120)
            if (restLeft > 0) delay(200)
        } while (restLeft > 0)
    }
    val completed = sets.filter { it.done }.mapNotNull { set ->
        val reps = set.reps.toIntOrNull()?.takeIf { it in 1..999 }
        val kg = workoutKg(set.kg)
        if (reps != null && kg != null) FitTrainingSet(set.name, reps, kg, set.moveKey) else null
    }
    fun update(index: Int, set: FitDraftSet) {
        val updated = sets.mapIndexed { i, old -> if (index == i) set else old }
        encoded = Json.encodeToString(codec, updated)
        persist(updated)
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(routine.title) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(I18nR.string.fit_rest_timer) + " · " + "${restLeft / 60}:${"%02d".format(restLeft % 60)}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(30, 60, 90, 120).forEach { seconds ->
                            FilterChip(selected = restSeconds == seconds, onClick = { restSeconds = seconds; persist(seconds = seconds) },
                                label = { Text("${seconds}s") })
                        }
                        if (restLeft > 0) TextButton(onClick = { restUntil = 0; persist(until = 0); FitWorkoutRest.cancel(context) }) { Text(stringResource(I18nR.string.hc_stop)) }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(I18nR.string.tweaks_cat_notifications), Modifier.weight(1f))
                        Switch(checked = restNotifications, onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= 33 && !FitWorkoutRest.canNotify(context)) {
                                notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                restNotifications = enabled && FitWorkoutRest.canNotify(context)
                                FitWorkoutRest.setEnabled(context, restNotifications)
                                if (restNotifications && restUntil > System.currentTimeMillis()) FitWorkoutRest.schedule(context, restUntil)
                            }
                        })
                    }
                    if (error) Text(stringResource(I18nR.string.od_save_failed))
                }
                itemsIndexed(sets) { index, set ->
                    val canLog = set.reps.toIntOrNull()?.let { it in 1..999 } == true && workoutKg(set.kg) != null
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(set.name, style = MaterialTheme.typography.titleSmall)
                        if (index == 0 || sets[index - 1].name != set.name) {
                            previous[set.name]?.takeIf { it.isNotEmpty() }?.let { last ->
                                Text(stringResource(I18nR.string.hc_previous) + " · " + last.joinToString(", ") {
                                    "${it.reps} × ${FitServing.display(it.kg)} kg"
                                }, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        WorkoutNumber(set.reps, { update(index, set.copy(reps = it, done = false)) }, stringResource(I18nR.string.fit_reps))
                        WorkoutNumber(set.kg, { update(index, set.copy(kg = it, done = false)) }, "kg", decimal = true)
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(set.done, enabled = canLog, role = Role.Checkbox,
                            onValueChange = { next ->
                                update(index, set.copy(done = next))
                                if (next) {
                                    restUntil = System.currentTimeMillis() + 1_000L * restSeconds
                                    persist(updated = sets.mapIndexed { i, old -> if (i == index) set.copy(done = next) else old }, until = restUntil)
                                    FitWorkoutRest.schedule(context, restUntil)
                                }
                            }), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(set.done, onCheckedChange = null, enabled = canLog)
                            Text(stringResource(I18nR.string.fit_set_complete))
                        }
                        if (sets.size < 200 && (index == sets.lastIndex || sets[index + 1].name != set.name)) {
                            TextButton(onClick = {
                                val updated = sets.toMutableList().apply { add(index + 1, set.copy(done = false)) }
                                encoded = Json.encodeToString(codec, updated)
                                persist(updated)
                            }) { Text(stringResource(I18nR.string.fit_add_set)) }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            TextButton(enabled = completed.isNotEmpty() && !busy, onClick = {
                val end = System.currentTimeMillis()
                val minutes = ((end - startedAt + 59_999L) / 60_000L).coerceIn(1L, 1440L).toInt()
                val workout = FitTraining(workoutId, routine.title, FitDiary.today(end), completed, routine.id)
                busy = true
                scope.launch {
                    try { repository.saveTraining(workout, minutes, end); onComplete() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = ::close) { Text(stringResource(I18nR.string.close)) } },
    )
}

private fun workoutKg(raw: String): Double? =
    raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..2000.0 }

@Composable
private fun WorkoutNumber(value: String, onValue: (String) -> Unit, label: String, decimal: Boolean = false) {
    OutlinedTextField(
        value, { onValue(it.filter { ch -> ch in '0'..'9' || (decimal && ch in ".,") }.take(8)) },
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
    )
}
