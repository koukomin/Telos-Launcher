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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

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
        TelosDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { discardDraft = false },
            title = { Text(stringResource(I18nR.string.fit_discard_workout)) },
            text = { Text(stringResource(I18nR.string.fit_discard_workout_body)) },
            confirmButton = { TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = {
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
        TelosDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(I18nR.string.cfit_fit_delete_entry_title,
                routines.firstOrNull { it.id == id }?.title.orEmpty())) },
            text = { Text(stringResource(I18nR.string.fit_delete_routine_body)) },
            containerColor = virtualAppPopup(),
            confirmButton = {
                TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = {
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
    TelosDialog(
        scrollableBody = false,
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
                            FilterChip(selected = showHistory, onClick = { showHistory = !showHistory },
                                label = { Text(stringResource(I18nR.string.freeze_dashboard_history)) })
                        }
                        if (error) Text(stringResource(I18nR.string.fit_workouts_error),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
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
                        if (history.isEmpty()) item {
                            Text(stringResource(I18nR.string.fit_history_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(history, key = { "history:${it.id}" }) { workout ->
                            TextButton(onClick = { inspection = workout.id }) { Text("${workout.title} · ${workout.day}") }
                        }
                    } else {
                        if (routines.isEmpty() && savedDraft == null) item {
                            Text(stringResource(I18nR.string.fit_routine_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(routines, key = { it.id }) { routine ->
                            val startLabel = stringResource(I18nR.string.fit_start_for, routine.title)
                            val editLabel = stringResource(I18nR.string.fit_edit_for, routine.title)
                            val deleteLabel = stringResource(I18nR.string.cfit_fit_delete_for, routine.title)
                            Text(routine.title, style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.semantics { heading() })
                            FlowRow {
                                FilledTonalButton(enabled = savedDraft == null,
                                    modifier = Modifier.semantics { contentDescription = startLabel }, onClick = {
                                    val draft = FitWorkoutDraft.start(routine, history)
                                    FitWorkoutDraftStore.save(context, draft)
                                    savedDraft = draft
                                    sessionJson = FitWorkoutDraftStore.encode(draft)
                                }) { Text(stringResource(I18nR.string.clock_start)) }
                                TextButton(modifier = Modifier.semantics { contentDescription = editLabel },
                                    onClick = { editor = routine.id }) { Text(stringResource(I18nR.string.edit)) }
                                TextButton(modifier = Modifier.semantics { contentDescription = deleteLabel },
                                    onClick = { deleting = routine.id }) { Text(stringResource(I18nR.string.hc_delete)) }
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
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(if (existing == null) I18nR.string.fit_new_routine else I18nR.string.fit_edit_routine)) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(I18nR.string.au10_radio_name)) }, singleLine = true,
                        isError = title.isBlank())
                    if (!FitPlanningCodec.validRoutine(draft.copy(id = "draft"))) Text(
                        stringResource(I18nR.string.fit_routine_invalid), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (error) Text(stringResource(I18nR.string.od_save_failed),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                itemsIndexed(moves) { index, move ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(move.name, { change(index, move.copy(name = it.take(120), moveKey = null)) },
                            Modifier.fillMaxWidth(), label = { Text(stringResource(I18nR.string.fit_exercise)) },
                            singleLine = true, isError = move.name.isBlank())
                        WorkoutNumber(move.sets, { change(index, move.copy(sets = it)) }, stringResource(I18nR.string.fit_sets),
                            maxLength = 2, valid = move.sets.toIntOrNull()?.let { it in 1..10 } == true)
                        WorkoutNumber(move.reps, { change(index, move.copy(reps = it)) }, stringResource(I18nR.string.fit_reps),
                            maxLength = 3, valid = move.reps.toIntOrNull()?.let { it in 1..999 } == true)
                        WorkoutNumber(move.kg, { change(index, move.copy(kg = it)) }, "kg", decimal = true,
                            valid = workoutKg(move.kg) != null)
                        val exerciseLabel = stringResource(I18nR.string.fit_exercise)
                        val deleteMoveLabel = stringResource(I18nR.string.cfit_fit_delete_for,
                            move.name.ifBlank { exerciseLabel })
                        if (moves.size > 1) TextButton(
                            modifier = Modifier.semantics { contentDescription = deleteMoveLabel }, onClick = {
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
    var confirmFinish by rememberSaveable(draft.id) { mutableStateOf(false) }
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
    fun doSave() {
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
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!busy) close() },
        title = { Text(routine.title) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(I18nR.string.fit_rest_timer) + " · " + "${restLeft / 60}:${"%02d".format(restLeft % 60)}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(30, 60, 90, 120).forEach { seconds ->
                            FilterChip(selected = restSeconds == seconds, onClick = { restSeconds = seconds; persist(seconds = seconds) },
                                label = { Text(stringResource(I18nR.string.fit_rest_seconds, seconds)) })
                        }
                        if (restLeft > 0) TextButton(onClick = { restUntil = 0; persist(until = 0); FitWorkoutRest.cancel(context) }) { Text(stringResource(I18nR.string.hc_stop)) }
                    }
                    if (restLeft > 0) LinearProgressIndicator(
                        progress = { (restLeft.toFloat() / restSeconds.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = restNotifications, role = Role.Switch, onValueChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= 33 && !FitWorkoutRest.canNotify(context)) {
                                notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                restNotifications = enabled && FitWorkoutRest.canNotify(context)
                                FitWorkoutRest.setEnabled(context, restNotifications)
                                if (restNotifications && restUntil > System.currentTimeMillis()) FitWorkoutRest.schedule(context, restUntil)
                            }
                        }), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(I18nR.string.tweaks_cat_notifications), Modifier.weight(1f))
                        Switch(checked = restNotifications, onCheckedChange = null)
                    }
                    if (error) Text(stringResource(I18nR.string.od_save_failed),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                itemsIndexed(sets) { index, set ->
                    val canLog = set.reps.toIntOrNull()?.let { it in 1..999 } == true && workoutKg(set.kg) != null
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(set.name, style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() })
                        if (index == 0 || sets[index - 1].name != set.name) {
                            previous[set.name]?.takeIf { it.isNotEmpty() }?.let { last ->
                                Text(stringResource(I18nR.string.hc_previous) + " · " + last.joinToString(", ") {
                                    "${it.reps} × ${FitServing.display(it.kg)} kg"
                                }, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        WorkoutNumber(set.reps, { update(index, set.copy(reps = it, done = false)) },
                            stringResource(I18nR.string.fit_reps), maxLength = 3,
                            valid = set.reps.toIntOrNull()?.let { it in 1..999 } == true)
                        WorkoutNumber(set.kg, { update(index, set.copy(kg = it, done = false)) }, "kg",
                            decimal = true, valid = workoutKg(set.kg) != null)
                        val setNumber = sets.take(index + 1).count { it.name == set.name }
                        val setLabel = stringResource(I18nR.string.fit_set_complete_for, setNumber, set.name)
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .semantics { contentDescription = setLabel }
                            .toggleable(set.done, enabled = canLog, role = Role.Checkbox,
                            onValueChange = { next ->
                                update(index, set.copy(done = next))
                                if (next) {
                                    restUntil = System.currentTimeMillis() + 1_000L * restSeconds
                                    persist(updated = sets.mapIndexed { i, old -> if (i == index) set.copy(done = next) else old }, until = restUntil)
                                    FitWorkoutRest.schedule(context, restUntil)
                                } else if (restUntil > System.currentTimeMillis()) {
                                    restUntil = 0
                                    persist(updated = sets.mapIndexed { i, old -> if (i == index) set.copy(done = next) else old }, until = 0)
                                    FitWorkoutRest.cancel(context)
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
                if (completed.size < sets.size) confirmFinish = true else doSave()
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = ::close) { Text(stringResource(I18nR.string.close)) } },
    )
    if (confirmFinish) TelosDialog(
        onDismissRequest = { confirmFinish = false }, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_finish_partial_title)) },
        text = { Text(stringResource(I18nR.string.fit_finish_partial_body, completed.size, sets.size)) },
        confirmButton = { TextButton(enabled = !busy, onClick = { confirmFinish = false; doSave() }) {
            Text(stringResource(I18nR.string.save)) } },
        dismissButton = { TextButton(onClick = { confirmFinish = false }) {
            Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

private fun workoutKg(raw: String): Double? =
    raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..2000.0 }

@Composable
private fun WorkoutNumber(value: String, onValue: (String) -> Unit, label: String, decimal: Boolean = false,
    maxLength: Int = 8, valid: Boolean = true) {
    OutlinedTextField(
        value, { raw ->
            // One decimal separator only; "1.2.3" must not reach the parser as a silent invalid.
            var separatorSeen = false
            onValue(raw.filter { ch ->
                when {
                    ch in '0'..'9' -> true
                    decimal && ch in ".," && !separatorSeen -> { separatorSeen = true; true }
                    else -> false
                }
            }.take(maxLength))
        },
        Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = !valid,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
    )
}
