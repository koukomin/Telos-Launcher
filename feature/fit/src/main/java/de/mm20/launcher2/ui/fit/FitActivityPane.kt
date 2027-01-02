package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitDaySnapshot

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitActivityPane(
    repository: FitJournalRepository,
    today: LocalDate,
    health: FitDaySnapshot,
    steps: Int,
    stepGoal: Int,
    onSaveStepGoal: (Int) -> Unit,
    onSaveExercise: (LoggedExercise) -> Unit,
    onOpenSteps: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0] ?: java.util.Locale.getDefault()
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dayFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    var editingGoal by rememberSaveable { mutableStateOf(false) }
    var logExercise by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var routines by rememberSaveable { mutableStateOf(false) }
    var coach by rememberSaveable { mutableStateOf(false) }
    var progress by rememberSaveable { mutableStateOf(false) }
    var gps by rememberSaveable { mutableStateOf(false) }
    var routeId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var routeError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val gpsState by FitGpsControl.state.collectAsStateWithLifecycle()
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var retryKey by remember { mutableIntStateOf(0) }
    var queryError by remember(today, weekOffset, retryKey) { mutableStateOf(false) }
    val end = today.minusWeeks(weekOffset.toLong())
    val start = end.minusDays(6)
    val journal by remember(repository, start, end, retryKey) {
        repository.observeExerciseRange(start.toString(), end.toString()).catch { e ->
            if (e is CancellationException) throw e
            queryError = true
            emit(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = null)
    val ordered = remember(journal, start, end) {
        // Sort explicitly instead of assuming repository order.
        journal.orEmpty()
            .filter { it.day >= start.toString() && it.day <= end.toString() }
            .sortedByDescending { it.day }
    }
    val editing = ordered.firstOrNull { it.id == editId }
    val routes by remember(repository, start, end) { repository.observeGpsRange(start.toString(), end.toString()).catch {
        if (it is CancellationException) throw it
        emit(emptyMap())
    } }.collectAsStateWithLifecycle(emptyMap())
    val loadedRoute by remember(repository, routeId) {
        (routeId?.let(repository::observeGpsRoute) ?: flowOf(null)).catch {
            if (it is CancellationException) throw it
            routeError = true
            emit(null)
        }
    }.collectAsStateWithLifecycle(null)
    val route = loadedRoute?.takeIf { it.id == routeId }
    val displaySteps = steps.takeIf { steps > 0 || health.steps != null }
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
    LazyColumn(
        Modifier.fillMaxHeight().widthIn(max = 840.dp).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(I18nR.string.fit_exercise), style = MaterialTheme.typography.headlineLarge)
        }
        item {
            FitSummaryCard(I18nR.string.date_today, telosAccentFor(1)) {
                Text(
                    stringResource(I18nR.string.fit_steps) + " · " +
                        (displaySteps?.let(number::format) ?: "—") + " / " + number.format(stepGoal),
                    style = MaterialTheme.typography.headlineSmall,
                )
                val stepsDescription = stringResource(
                    I18nR.string.fit_progress_description,
                    stringResource(I18nR.string.fit_steps),
                    displaySteps?.let(number::format) ?: "—", number.format(stepGoal),
                )
                LinearProgressIndicator(
                    progress = { fitProgress(displaySteps, stepGoal) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = stepsDescription },
                )
                FitSummaryValue(I18nR.string.fit_active_time, health.exerciseMinutes?.let { fitMinutesText(it) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { editingGoal = true }) { Text(stringResource(I18nR.string.fit_goals)) }
                    TextButton(onClick = onOpenSteps) { Text(stringResource(I18nR.string.fit_trends)) }
                }
            }
        }
        item {
            FitSummaryCard(I18nR.string.fit_training, telosAccentFor(0)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { routines = true }) { Text(stringResource(I18nR.string.fit_training)) }
                    OutlinedButton(onClick = { logExercise = true }) { Text(stringResource(I18nR.string.fit_add_exercise)) }
                    FilledTonalButton(onClick = { gps = true }) {
                        Text(stringResource(if (gpsState.track == null) I18nR.string.fit_gps_workout else I18nR.string.login_flow_continue))
                    }
                    FilledTonalButton(onClick = { coach = true }) { Text(stringResource(I18nR.string.fit_coach)) }
                    TextButton(onClick = { progress = true }) { Text(stringResource(I18nR.string.fit_trends)) }
                }
            }
        }
        item {
            FitSummaryCard(I18nR.string.freeze_dashboard_history, telosAccentFor(3)) {
                Text(start.format(dayFormat) + " – " + end.format(dayFormat))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val previousLabel = stringResource(I18nR.string.fit_previous_week)
                    val nextLabel = stringResource(I18nR.string.fit_next_week)
                    TextButton(
                        onClick = { weekOffset++ }, enabled = weekOffset < 520,
                        modifier = Modifier.semantics { contentDescription = previousLabel },
                    ) { Text(stringResource(I18nR.string.hc_previous)) }
                    TextButton(onClick = { weekOffset = 0 }, enabled = weekOffset > 0) { Text(stringResource(I18nR.string.date_today)) }
                    TextButton(
                        onClick = { weekOffset-- }, enabled = weekOffset > 0,
                        modifier = Modifier.semantics { contentDescription = nextLabel },
                    ) { Text(stringResource(I18nR.string.hc_next)) }
                }
                if (queryError) {
                    Text(stringResource(I18nR.string.pdft_error_title), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { retryKey++ }) { Text(stringResource(I18nR.string.dl_retry)) }
                }
                else if (journal == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (ordered.isEmpty()) Text(stringResource(I18nR.string.at_a_glance_no_data))
                else FitSummaryValue(I18nR.string.fit_exercise_minutes, fitMinutesText(ordered.sumOf { it.minutes.toLong() }))
            }
        }
        items(ordered, key = { it.id }) { exercise ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                    // A malformed stored day must not crash the whole pane.
                    Text(
                        runCatching { LocalDate.parse(exercise.day).format(dayFormat) }
                            .getOrDefault(exercise.day),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FitSummaryValue(I18nR.string.fit_exercise_minutes, fitMinutesText(exercise.minutes.toLong()))
                    if (exercise.kcal > 0) FitSummaryValue(
                        I18nR.string.fit_calories, number.format(exercise.kcal) + " kcal",
                    )
                    // Strength routines retain their set history and are managed separately.
                    if (exercise.id in routes) {
                        TextButton(onClick = { routeId = exercise.id; confirmDelete = false; routeError = false }) {
                            Text(stringResource(I18nR.string.dl_details))
                        }
                    } else if (exercise.kind != "weights" || exercise.kcal > 0) {
                        TextButton(onClick = { editId = exercise.id }) { Text(stringResource(I18nR.string.edit)) }
                    }
                }
            }
        }
    }
    }
    if (routines) FitWorkoutsDialog(repository) { routines = false }
    if (coach) FitStrengthCoach(repository, onDismiss = { coach = false }, onWorkout = { coach = false; routines = true })
    if (progress) FitStrengthProgress(repository) { progress = false }
    if (gps) FitGpsPane { gps = false }
    if (route != null) {
        TelosDialog(
            scrollableBody = false,
            onDismissRequest = { routeId = null }, containerColor = virtualAppPopup(),
            title = { Text(stringResource(I18nR.string.fit_gps_workout)) },
            text = {
                LazyColumn {
                    item { FitRouteReadout(route) }
                    if (routeError) item { Text(stringResource(I18nR.string.od_save_failed)) }
                }
            },
            confirmButton = { TextButton(onClick = { routeId = null }) { Text(stringResource(I18nR.string.close)) } },
            dismissButton = if (route.points.isEmpty()) null else {
                { TextButton(onClick = { confirmDelete = true }) { Text(stringResource(I18nR.string.fit_delete_route)) } }
            },
        )
        if (confirmDelete) TelosDialog(
            onDismissRequest = { confirmDelete = false }, containerColor = virtualAppPopup(),
            title = { Text(stringResource(I18nR.string.fit_delete_route)) },
            confirmButton = { TextButton(onClick = {
                confirmDelete = false
                scope.launch {
                    try { repository.deleteGpsRoute(route.id) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { routeError = true }
                }
            }) { Text(stringResource(I18nR.string.hc_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
    }
    if (logExercise) ExerciseDialog(null, today.toString(), onDismiss = { logExercise = false }) {
        onSaveExercise(it)
        weekOffset = 0
        logExercise = false
    }
    if (editing != null) ExerciseDialog(editing, editing.day, onDismiss = { editId = null }) {
        onSaveExercise(it)
        editId = null
    }
    if (editingGoal) FitStepGoalDialog(stepGoal, { editingGoal = false }) {
        onSaveStepGoal(it)
        editingGoal = false
    }
}

@Composable
internal fun FitStepGoalDialog(initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by rememberSaveable(initial) { mutableStateOf(initial.toString()) }
    val value = text.toIntOrNull()?.takeIf { it in 500..100_000 }
    TelosDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_goals)) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it.filter { ch -> ch in '0'..'9' }.take(6) },
                label = { Text(stringResource(I18nR.string.fit_steps)) },
                supportingText = {
                    val numbers = java.text.NumberFormat.getIntegerInstance(
                        LocalConfiguration.current.locales[0] ?: java.util.Locale.getDefault()
                    )
                    Text(numbers.format(500) + " – " + numbers.format(100_000))
                },
                isError = value == null, modifier = Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(onClick = { value?.let(onSave) }, enabled = value != null) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
