package de.mm20.launcher2.ui.fit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

internal data class FitBackup(
    val meals: List<LoggedMeal> = emptyList(),
    val exercises: List<LoggedExercise> = emptyList(),
    val saved: List<LoggedMeal> = emptyList(),
    val foods: List<LoggedMeal> = emptyList(),
    val recipes: List<SavedRecipe> = emptyList(),
    val water: Map<String, Int> = emptyMap(),
    val goals: FitGoals? = null,
    val medicationHistory: List<FitMedEvent> = emptyList(),
    val templates: List<FitMealTemplate> = emptyList(),
    val plans: List<FitPlannedMeal> = emptyList(),
    val routines: List<FitRoutine> = emptyList(),
    val training: List<FitTraining> = emptyList(),
)

internal data class FitRestoreCount(val added: Int, val skipped: Int)

internal object FitBackupCodec {
    private const val FORMAT = "telos-fit"
    private const val VERSION = 1
    private const val maxBytes = FitBackupEncryption.MAX_PLAINTEXT_BYTES

    fun encode(backup: FitBackup): String = JSONObject()
        .put("format", FORMAT).put("version", VERSION)
        .put("meals", JSONArray(FitDiary.encodeMeals(backup.meals)))
        .put("exercises", JSONArray(FitDiary.encodeExercises(backup.exercises)))
        .put("saved", JSONArray(FitDiary.encodeMeals(backup.saved)))
        .put("foods", JSONArray(FitDiary.encodeMeals(backup.foods)))
        .put("recipes", JSONArray(FitDiary.encodeRecipes(backup.recipes)))
        .put("water", JSONObject(backup.water))
        .put("templates", JSONArray(backup.templates.map { JSONObject(FitPlanningCodec.encodeTemplate(it)) }))
        .put("plans", JSONArray(backup.plans.map { JSONObject(FitPlanningCodec.encodePlan(it)) }))
        .put("routines", JSONArray(backup.routines.map { JSONObject(FitPlanningCodec.encodeRoutine(it)) }))
        .put("training", JSONArray(backup.training.map { JSONObject(FitPlanningCodec.encodeTraining(it)) }))
        .apply {
            backup.goals?.let { put("goals", JSONObject(Json.encodeToString(FitGoals.serializer(), it))) }
            if (backup.medicationHistory.isNotEmpty()) put("medicationHistory", JSONArray(FitDiary.encodeMedEvents(backup.medicationHistory)))
        }.toString()

    fun decode(text: String): FitBackup {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT && root.optInt("version") == VERSION)
        // Require stable IDs in the file itself. Legacy DB decoders generate IDs for old records,
        // which would make repeated imports of a malformed backup create duplicate rows.
        fun <T> decodeRows(key: String, idKey: String = "id", decoder: (String) -> List<T>): List<T> {
            if (!root.has(key)) return emptyList()
            val array = root.getJSONArray(key)
            require(array.length() <= 100_000)
            repeat(array.length()) { index ->
                val id = array.getJSONObject(index).getString(idKey)
                require(id.isNotBlank() && id.length <= 300)
            }
            return decoder(array.toString()).also { require(it.size == array.length()) }
        }
        fun validDay(day: String): Boolean = runCatching {
            LocalDate.parse(day).toString() == day && day.length == 10
        }.getOrDefault(false)
        fun validMeal(meal: LoggedMeal): Boolean =
            validDay(meal.day) && meal.name.length in 1..600 && meal.servingGrams in 0.001..50_000.0 &&
                meal.calories >= 0 && listOf(meal.protein, meal.carbs, meal.fat, meal.fiber, meal.sugars, meal.salt)
                    .all { it.isFinite() && it >= 0 } &&
                meal.facts.orEmpty().values.all { it.isFinite() && it >= 0 } &&
                NutrientTargets.adult.all { target -> NutrientTargets.amount(meal.micros, target.id).let { it.isFinite() && it >= 0 } }
        val meals = decodeRows("meals", decoder = FitDiary::decodeMeals)
        val saved = decodeRows("saved", decoder = FitDiary::decodeMeals)
        val foods = decodeRows("foods", decoder = FitDiary::decodeMeals)
        val recipes = decodeRows("recipes", decoder = FitDiary::decodeRecipes)
        val exercises = decodeRows("exercises", decoder = FitDiary::decodeExercises)
        val history = decodeRows("medicationHistory", idKey = "medicationId", decoder = FitDiary::decodeMedEvents)
        require((meals + saved + foods).all(::validMeal))
        require(foods.all { it.catalogId == null || personalBarcode(it.catalogId) != null })
        require(recipes.all {
            it.name.isNotBlank() && it.items.size <= 2000 && it.servings in 1..100 &&
                (it.yieldGrams == null || (it.yieldGrams.isFinite() && it.yieldGrams in 0.001..50_000.0)) &&
                it.items.all(::validMeal)
        })
        require(exercises.all {
            validDay(it.day) && it.name.length <= 300 && it.minutes in 1..1440 && it.kcal in 0..100_000
        })
        require(history.all { validDay(it.day) && it.name.isNotBlank() && it.name.length <= 300 })
        val goals = root.optJSONObject("goals")?.let { Json.decodeFromString(FitGoals.serializer(), it.toString()) }
        require(goals == null || (goals.calories in 800..6000 && goals.protein in 20..400 &&
            goals.carbs in 40..600 && goals.fat in 20..200 && goals.waterMl in 500..6000))
        val water = root.optJSONObject("water")?.let { amounts ->
            require(amounts.length() <= 100_000)
            amounts.keys().asSequence().associateWith { day ->
                require(validDay(day))
                amounts.getInt(day).also { require(it in 0..100_000) }
            }
        }.orEmpty()
        fun <T> readExtensions(key: String, decode: (String) -> T): List<T> =
            decodeRows(key) { raw -> JSONArray(raw).let { rows -> (0 until rows.length()).map { decode(rows.getJSONObject(it).toString()) } } }
        val templates = readExtensions("templates", FitPlanningCodec::decodeTemplate)
        val plans = readExtensions("plans", FitPlanningCodec::decodePlan)
        val routines = readExtensions("routines", FitPlanningCodec::decodeRoutine)
        val training = readExtensions("training", FitPlanningCodec::decodeTraining)
        require(templates.all { it.meals.all(::validMeal) } && plans.all { it.meals.all(::validMeal) })
        return FitBackup(meals, exercises, saved, foods, recipes, water, goals, history, templates, plans, routines, training)
    }

    fun read(input: InputStream): FitBackup = decode(readDocument(input, maxBytes))

    fun readDocument(input: InputStream, limit: Int = FitBackupEncryption.MAX_DOCUMENT_BYTES): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(bytes.size() + count <= limit)
            bytes.write(buffer, 0, count)
        }
        return bytes.toString(Charsets.UTF_8.name())
    }
}

@Composable
internal fun FitBackupDialog(
    repository: FitJournalRepository,
    onDismiss: () -> Unit,
    onRestoreGoals: (FitGoals) -> Unit,
    onRestoreHistory: suspend (List<FitMedEvent>) -> Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var includeHistory by rememberSaveable { mutableStateOf(false) }
    var encrypt by rememberSaveable { mutableStateOf(false) }
    var encryptDestination by rememberSaveable { mutableStateOf<String?>(null) }
    var lockedFile by remember { mutableStateOf<String?>(null) }
    // Passphrases must not enter SavedState, preferences or the ActivityResult payload.
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var restoreHistory by rememberSaveable { mutableStateOf(false) }
    var restoreGoals by rememberSaveable { mutableStateOf(false) }
    var document by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<FitRestoreCount?>(null) }
    var exported by remember { mutableStateOf(false) }
    var backup by remember { mutableStateOf<FitBackup?>(null) }
    var preview by remember { mutableStateOf<FitRestoreCount?>(null) }
    var existingMedicationKeys by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }

    fun launchSafAction(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            error = false
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    suspend fun writeBackup(uri: android.net.Uri, password: CharArray?, optedIn: Boolean) {
        try {
            withContext(Dispatchers.IO) {
                val data = repository.backupSnapshot().copy(
                    goals = FitDiary.loadGoals(context),
                    medicationHistory = if (optedIn) FitDiary.loadMedEvents(context) else emptyList(),
                )
                val plain = FitBackupCodec.encode(data)
                val output = if (password != null) FitBackupEncryption.encrypt(plain, password) else plain
                require(output.encodeToByteArray().size <= if (password == null) FitBackupEncryption.MAX_PLAINTEXT_BYTES
                    else FitBackupEncryption.MAX_DOCUMENT_BYTES)
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use {
                    it.write(output)
                }
            }
        } finally { password?.fill('\u0000') }
    }

    suspend fun review(parsed: FitBackup) {
        preview = repository.restoreBackup(parsed, apply = false)
        existingMedicationKeys = withContext(Dispatchers.IO) {
            FitDiary.loadMedEvents(context).mapTo(hashSetOf()) { it.medicationId to it.day }
        }
        backup = parsed
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            if (encrypt) {
                passphrase = ""
                confirmPassphrase = ""
                encryptDestination = uri.toString()
            } else {
                val optedIn = includeHistory
                launchSafAction { writeBackup(uri, null, optedIn); FitExportStatus.record(context); exported = true }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            backup = null
            preview = null
            result = null
            restoreGoals = false
            restoreHistory = false
            document = uri.toString()
        }
    }
    LaunchedEffect(document) {
        val uri = document?.let(android.net.Uri::parse) ?: return@LaunchedEffect
        busy = true
        error = false
        try {
            val text = withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openInputStream(uri)).use { FitBackupCodec.readDocument(it) }
            }
            passphrase = ""
            if (FitBackupEncryption.isEncrypted(text)) lockedFile = text
            else {
                lockedFile = null
                require(text.encodeToByteArray().size <= FitBackupEncryption.MAX_PLAINTEXT_BYTES)
                review(withContext(Dispatchers.Default) { FitBackupCodec.decode(text) })
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { busy = false }
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.preference_screen_backup)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (error) item { Text(stringResource(I18nR.string.pdft_error_title)) }
                result?.let { count -> item { Text(stringResource(I18nR.string.fit_backup_counts, count.added, count.skipped)) } }
                if (exported) item { Text(stringResource(I18nR.string.fit_backup_exported)) }
                val incoming = backup
                val destination = encryptDestination
                val locked = lockedFile
                if (destination != null || locked != null) {
                    item {
                        OutlinedTextField(
                            passphrase, { passphrase = it.take(256) }, singleLine = true,
                            label = { Text(stringResource(I18nR.string.hc_password)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                        if (destination != null) {
                            Text(stringResource(I18nR.string.fit_backup_password_note))
                            OutlinedTextField(
                                confirmPassphrase, { confirmPassphrase = it.take(256) }, singleLine = true,
                                label = { Text(stringResource(I18nR.string.fit_confirm_password)) },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            )
                        }
                        if (destination != null && confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase) {
                            Text(stringResource(I18nR.string.fit_password_mismatch),
                                color = MaterialTheme.colorScheme.error)
                        }
                        val enabled = if (destination != null) passphrase.length >= 8 && passphrase == confirmPassphrase else passphrase.isNotEmpty()
                        FilledTonalButton(enabled = !busy && enabled, onClick = {
                            val password = passphrase.toCharArray()
                            passphrase = ""
                            confirmPassphrase = ""
                            val history = includeHistory
                            launchSafAction {
                                try {
                                    if (destination != null) {
                                        writeBackup(android.net.Uri.parse(destination), password, history)
                                        encryptDestination = null
                                        FitExportStatus.record(context)
                                        exported = true
                                    } else if (locked != null) {
                                        val parsed = withContext(Dispatchers.Default) {
                                            FitBackupCodec.decode(FitBackupEncryption.decrypt(locked, password))
                                        }
                                        review(parsed)
                                        lockedFile = null
                                    }
                                } finally { password.fill('\u0000') }
                            }
                        }) { Text(stringResource(if (destination != null) I18nR.string.preference_backup else I18nR.string.preference_restore)) }
                        TextButton(enabled = !busy, onClick = {
                            // Abandon a stale destination/locked file (e.g. its
                            // SAF grant did not survive process death).
                            encryptDestination = null
                            lockedFile = null
                            document = null
                            passphrase = ""
                            confirmPassphrase = ""
                        }) { Text(stringResource(I18nR.string.hc_cancel)) }
                    }
                } else if (incoming == null) {
                    item {
                        Text(stringResource(I18nR.string.fit_backup_contents), style = MaterialTheme.typography.bodySmall)
                        if (!encrypt) Text(stringResource(I18nR.string.fit_backup_private))
                        FitBackupOption(stringResource(I18nR.string.dl_t_set_enc), encrypt) { encrypt = it }
                        FitBackupOption(stringResource(I18nR.string.fit_med_history), includeHistory) { includeHistory = it }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(enabled = !busy, onClick = { create.launch("telos-fit-${FitDiary.today()}${if (encrypt) "-encrypted" else ""}.json") }) {
                                Text(stringResource(I18nR.string.preference_backup))
                            }
                            OutlinedButton(enabled = !busy, onClick = {
                                document = null
                                open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                            }) {
                                Text(stringResource(I18nR.string.preference_restore))
                            }
                        }
                    }
                } else {
                    item {
                        preview?.let {
                            val events = if (restoreHistory) incoming.medicationHistory else emptyList()
                            val additions = events.distinctBy { event -> event.medicationId to event.day }
                                .count { event -> (event.medicationId to event.day) !in existingMedicationKeys }
                            Text(stringResource(I18nR.string.fit_backup_preview,
                                it.added + additions, it.skipped + events.size - additions))
                        }
                        if (incoming.goals != null) FitBackupOption(stringResource(I18nR.string.fit_goals), restoreGoals) { restoreGoals = it }
                        if (incoming.medicationHistory.isNotEmpty()) FitBackupOption(stringResource(I18nR.string.fit_med_history), restoreHistory) {
                            restoreHistory = it
                        }
                        FilledTonalButton(enabled = !busy, onClick = {
                            val useGoals = restoreGoals
                            val useHistory = restoreHistory
                            launchSafAction {
                                val journal = repository.restoreBackup(incoming, apply = true)
                                val historyCount = if (useHistory) onRestoreHistory(incoming.medicationHistory) else 0
                                if (useGoals) incoming.goals?.let(onRestoreGoals)
                                result = FitRestoreCount(
                                    journal.added + historyCount,
                                    journal.skipped + if (useHistory) incoming.medicationHistory.size - historyCount else 0,
                                )
                                document = null
                                backup = null
                            }
                        }) { Text(stringResource(I18nR.string.preference_restore)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.close)) }
        },
    )
}

@Composable
private fun FitBackupOption(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked,
            modifier = Modifier.semantics { contentDescription = label })
    }
}
