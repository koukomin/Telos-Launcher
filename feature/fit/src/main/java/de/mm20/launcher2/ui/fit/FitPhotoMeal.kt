package de.mm20.launcher2.ui.fit

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.services.speech.DocumentScanEngine
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One food a recognizer believes is in the photo. Never logged without user confirmation. */
internal data class FitPhotoCandidate(
    val name: String,
    val confidence: Float? = null,
    val suggestedGrams: Double? = null,
)

internal sealed interface FitPhotoRecognition {
    /** No recognizer is bundled/configured; the UI must say so instead of guessing. */
    data object Unavailable : FitPhotoRecognition
    data class Candidates(val items: List<FitPhotoCandidate>) : FitPhotoRecognition
    data object Failed : FitPhotoRecognition
}

/**
 * Extension point for food photo recognition.
 *
 * Telos currently bundles no food-recognition model (no TFLite/ONNX/ML Kit
 * model in the app) and holds no cloud vision API key, so the default
 * recognizer honestly reports [FitPhotoRecognition.Unavailable]. A future
 * on-device model or a user-supplied API key plugs in here; the dialog
 * already handles candidates by only pre-filling the form, so recognition
 * can never write to the diary on its own.
 */
internal interface FitFoodPhotoRecognizer {
    suspend fun recognize(context: Context, photo: Uri): FitPhotoRecognition
}

internal object UnavailableFitFoodPhotoRecognizer : FitFoodPhotoRecognizer {
    override suspend fun recognize(context: Context, photo: Uri): FitPhotoRecognition =
        FitPhotoRecognition.Unavailable
}

internal object FitPhotoRecognitionRegistry {
    @Volatile
    var recognizer: FitFoodPhotoRecognizer = UnavailableFitFoodPhotoRecognizer
}

/**
 * Name hints read from text visible in the photo (packaging, menu) with the
 * existing on-device OCR. This is text extraction, not food recognition:
 * hints only pre-fill the name field for the user to confirm or replace.
 */
internal object FitPhotoTextHints {
    private val nutrientWords = setOf(
        "energy", "calories", "kcal", "protein", "carbohydrate", "carbohydrates", "fat", "sugars",
        "salt", "sodium", "fiber", "fibre", "ingredients", "nutrition", "per", "serving",
        "ενέργεια", "θερμίδες", "πρωτεΐνες", "πρωτεΐνη", "υδατάνθρακες", "λιπαρά", "σάκχαρα",
        "αλάτι", "νάτριο", "ίνες", "συστατικά", "διατροφική", "δήλωση",
    )

    fun extract(text: String, limit: Int = 6): List<String> {
        val seen = mutableSetOf<String>()
        return text.lineSequence()
            .map { it.trim().trim('-', '•', '·', ':', ';') }
            .filter { line ->
                line.length in 3..60 &&
                    line.count(Char::isLetter) >= 3 &&
                    line.count(Char::isDigit) * 5 <= line.length * 2 &&
                    line.lowercase().split(Regex("[^\\p{L}]+")).none { it in nutrientWords }
            }
            .filter { seen.add(it.lowercase()) }
            .take(limit)
            .toList()
    }
}

/** Builds the diary entry from the confirmed form; null while the form is invalid. */
internal fun photoMeal(
    name: String,
    category: String,
    day: String,
    gramsText: String,
    kcalText: String,
    proteinText: String,
    carbsText: String,
    fatText: String,
): LoggedMeal? {
    val cleanName = name.trim().takeIf { it.length in 1..600 } ?: return null
    val grams = FitServing.amount(gramsText) ?: return null
    fun value(text: String, max: Double): Float? = when {
        text.isBlank() -> null
        // An explicit zero is a reported value, distinct from blank/unknown.
        text.trim().replace(',', '.').toDoubleOrNull() == 0.0 -> 0f
        else -> FitServing.amount(text, max)?.toFloat()
    }
    val kcal = value(kcalText, 100_000.0)
    if (kcalText.isNotBlank() && kcal == null) return null
    val protein = value(proteinText, 10_000.0)
    if (proteinText.isNotBlank() && protein == null) return null
    val carbs = value(carbsText, 10_000.0)
    if (carbsText.isNotBlank() && carbs == null) return null
    val fat = value(fatText, 10_000.0)
    if (fatText.isNotBlank() && fat == null) return null
    // Blank fields stay unknown (absent facts), matching the rest of the diary.
    val facts = buildMap {
        kcal?.let { put("kcal", it) }
        protein?.let { put("protein", it) }
        carbs?.let { put("carbs", it) }
        fat?.let { put("fat", it) }
    }
    return FitNutritionFacts.fromPortion(
        LoggedMeal(
            name = cleanName, calories = 0, protein = 0f, carbs = 0f, fat = 0f,
            category = category.takeIf { it in setOf("breakfast", "lunch", "dinner", "snack") } ?: "snack",
            day = day, source = "photo",
        ),
        grams, facts,
    )
}

/**
 * Photo meal log: take or pick a photo, then confirm name/portion/values by
 * hand. OCR text hints and (future) recognizer candidates only pre-fill the
 * form. The photo itself is a cache file and is deleted on dismiss; it is
 * not stored with the diary entry.
 */
@Composable
internal fun FitPhotoMealDialog(day: String, onDismiss: () -> Unit, onLog: (LoggedMeal) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var ownedFile by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var recognition by remember(photo) { mutableStateOf<FitPhotoRecognition?>(null) }
    var hints by remember(photo) { mutableStateOf<List<String>>(emptyList()) }
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("snack") }
    var grams by rememberSaveable { mutableStateOf("100") }
    var kcal by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    val meal = photoMeal(name, category, day, grams, kcal, protein, carbs, fat)

    fun removeOwned() {
        val path = ownedFile ?: return
        ownedFile = null
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable + Dispatchers.IO) { File(context.cacheDir, path).delete() }
        }
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) photo = pendingCapture else { photo = null; removeOwned() }
        pendingCapture = null
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { removeOwned(); photo = uri.toString() }
    }
    LaunchedEffect(photo) {
        val uri = photo?.let(Uri::parse) ?: return@LaunchedEffect
        busy = true
        failed = false
        try {
            recognition = FitPhotoRecognitionRegistry.recognizer
                .recognize(context.applicationContext, uri)
            val text = runCatching {
                DocumentScanEngine.recognizeText(context.applicationContext, uri).take(12_000)
            }.getOrDefault("")
            hints = FitPhotoTextHints.extract(text)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { busy = false }
    }

    AlertDialog(
        onDismissRequest = { removeOwned(); onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_photo_meal)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(I18nR.string.fit_photo_note), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(enabled = pendingCapture == null && !busy, onClick = {
                            removeOwned()
                            photo = null
                            scope.launch {
                                try {
                                    val file = withContext(Dispatchers.IO) {
                                        File.createTempFile("fit-meal-", ".jpg", context.cacheDir)
                                    }
                                    val uri = FileProvider.getUriForFile(
                                        context, "${context.packageName}.fileprovider", file,
                                    )
                                    ownedFile = file.name
                                    pendingCapture = uri.toString()
                                    capture.launch(uri)
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) {
                                    failed = true; photo = null; pendingCapture = null; removeOwned()
                                }
                            }
                        }) { Text(stringResource(I18nR.string.camera_native_capture)) }
                        TextButton(enabled = pendingCapture == null && !busy, onClick = { choose.launch("image/*") }) {
                            Text(stringResource(I18nR.string.fit_choose_meal_photo))
                        }
                    }
                }
                photo?.let { source ->
                    item {
                        AsyncImage(
                            model = Uri.parse(source),
                            contentDescription = stringResource(I18nR.string.fit_photo_meal),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                        )
                    }
                }
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (failed) item { Text(stringResource(I18nR.string.pdft_error_title), color = MaterialTheme.colorScheme.error) }
                when (val result = recognition) {
                    FitPhotoRecognition.Unavailable -> item {
                        Text(stringResource(I18nR.string.fit_photo_no_recognition), style = MaterialTheme.typography.bodySmall)
                    }
                    FitPhotoRecognition.Failed -> item {
                        Text(stringResource(I18nR.string.fit_photo_recognition_failed), style = MaterialTheme.typography.bodySmall)
                    }
                    is FitPhotoRecognition.Candidates -> item {
                        Text(stringResource(I18nR.string.fit_photo_candidates), style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            result.items.forEach { candidate ->
                                FilterChip(
                                    selected = name == candidate.name,
                                    onClick = {
                                        name = candidate.name
                                        candidate.suggestedGrams?.let { grams = FitServing.display(it) }
                                    },
                                    label = { Text(candidate.name) },
                                )
                            }
                        }
                    }
                    null -> Unit
                }
                if (hints.isNotEmpty()) item {
                    Text(stringResource(I18nR.string.fit_photo_text_hints), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        hints.forEach { hint ->
                            FilterChip(selected = name == hint, onClick = { name = hint }, label = { Text(hint) })
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        name, { name = it.take(160) }, singleLine = true,
                        label = { Text(stringResource(I18nR.string.fit_photo_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("breakfast", "lunch", "dinner", "snack").forEach { type ->
                            FilterChip(
                                selected = category == type,
                                onClick = { category = type },
                                label = { Text(mealTypeLabel(type)) },
                            )
                        }
                    }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PhotoNumberField(grams, { grams = it }, I18nR.string.fit_label_mass)
                        PhotoNumberField(kcal, { kcal = it }, I18nR.string.fit_photo_kcal)
                        PhotoNumberField(protein, { protein = it }, I18nR.string.fit_protein)
                        PhotoNumberField(carbs, { carbs = it }, I18nR.string.fit_carbs)
                        PhotoNumberField(fat, { fat = it }, I18nR.string.fit_fat)
                    }
                    Text(stringResource(I18nR.string.fit_photo_confirm_note), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = meal != null && !busy, onClick = {
                meal?.let(onLog)
                removeOwned()
            }) { Text(stringResource(I18nR.string.fit_add_food)) }
        },
        dismissButton = {
            TextButton(onClick = { removeOwned(); onDismiss() }) { Text(stringResource(I18nR.string.hc_cancel)) }
        },
    )
}

@Composable
private fun PhotoNumberField(value: String, onChange: (String) -> Unit, labelRes: Int) {
    OutlinedTextField(
        value,
        { onChange(it.filter { ch -> ch in '0'..'9' || ch == ',' || ch == '.' }.take(10)) },
        singleLine = true,
        label = { Text(stringResource(labelRes)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(0.46f),
    )
}
