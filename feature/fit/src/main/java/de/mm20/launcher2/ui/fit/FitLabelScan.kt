package de.mm20.launcher2.ui.fit

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

internal enum class FitLabelBasis { Grams, Milliliters, Serving }

internal object FitLabelParser {
    private val accents = Regex("\\p{M}+")
    private val quantity = Regex("""(?<![\d.,])([0-9]+(?:[.,][0-9]+)?)\s*(kcal|kj|mcg|mg|μg|µg|ug|g|κκαλ|γρ)(?![\p{L}\p{N}_])""")
    private val plainCalories = Regex("""^\s*calories\s+([0-9]+(?:[.,][0-9]+)?)(?:\s+([0-9]+(?:[.,][0-9]+)?))?\s*$""")
    private val rows = linkedMapOf(
        "kcal" to Regex("""^\s*(energy|ενεργεια|θερμιδεσ|calories|valeur energetique|energia|energie)(?![\p{L}\p{N}_])"""),
        "sat" to Regex("""^\s*[-–•]?[ \t]*(?:of which\s+|εκ των οποιων\s+)?(saturates|saturated|κορεσμενα|saturados|acides gras satures)(?![\p{L}\p{N}_])"""),
        "sugars" to Regex("""^\s*[-–•]?[ \t]*(?:of which\s+|εκ των οποιων\s+)?(sugars|total sugars|σακχαρα|azucares|sucres|zucker)(?![\p{L}\p{N}_])"""),
        "fat" to Regex("""^\s*(fat|total fat|λιπαρα|λιποσ|grasas|matieres grasses|fett)(?![\p{L}\p{N}_])"""),
        "carbs" to Regex("""^\s*(carbohydrates?|total carbohydrate|υδατανθρακεσ|hidratos de carbono|glucides|kohlenhydrate)(?![\p{L}\p{N}_])"""),
        "protein" to Regex("""^\s*(protein|πρωτεινεσ|πρωτεινη|proteinas|proteines|eiweiß)(?![\p{L}\p{N}_])"""),
        "fiber" to Regex("""^\s*(fiber|fibre|dietary fiber|φυτικεσ ινεσ|ινεσ|fibres|ballaststoffe)(?![\p{L}\p{N}_])"""),
        "salt" to Regex("""^\s*(salt|αλατι|sal|sel|salz)(?![\p{L}\p{N}_])"""),
        "va" to Regex("""^\s*(vitamin\s*a|βιταμινη\s*[aα])(?![\p{L}\p{N}_])"""),
        "vc" to Regex("""^\s*(vitamin\s*c|βιταμινη\s*[cσ])(?![\p{L}\p{N}_])"""),
        "vd" to Regex("""^\s*(vitamin\s*d|βιταμινη\s*[dδ])(?![\p{L}\p{N}_])"""),
        "ve" to Regex("""^\s*(vitamin\s*e|βιταμινη\s*[eε])(?![\p{L}\p{N}_])"""),
        "vk" to Regex("""^\s*(vitamin\s*k|βιταμινη\s*[kκ])(?![\p{L}\p{N}_])"""),
        "b1" to Regex("""^\s*(vitamin\s*b1|βιταμινη\s*[bβ]1|thiamin|θειαμινη)(?![\p{L}\p{N}_])"""),
        "b2" to Regex("""^\s*(vitamin\s*b2|βιταμινη\s*[bβ]2|riboflavin|ριβοφλαβινη)(?![\p{L}\p{N}_])"""),
        "b6" to Regex("""^\s*(vitamin\s*b6|βιταμινη\s*[bβ]6)(?![\p{L}\p{N}_])"""),
        "b9" to Regex("""^\s*(vitamin\s*b9|βιταμινη\s*[bβ]9|folate|folic acid|φυλλικο οξυ)(?![\p{L}\p{N}_])"""),
        "b12" to Regex("""^\s*(vitamin\s*b12|βιταμινη\s*[bβ]12)(?![\p{L}\p{N}_])"""),
        "ca" to Regex("""^\s*(calcium|ασβεστιο)(?![\p{L}\p{N}_])"""),
        "fe" to Regex("""^\s*(iron|σιδηροσ)(?![\p{L}\p{N}_])"""),
        "mg" to Regex("""^\s*(magnesium|μαγνησιο)(?![\p{L}\p{N}_])"""),
        "k" to Regex("""^\s*(potassium|καλιο)(?![\p{L}\p{N}_])"""),
        "zn" to Regex("""^\s*(zinc|ψευδαργυροσ)(?![\p{L}\p{N}_])"""),
        "p" to Regex("""^\s*(phosphorus|φωσφοροσ)(?![\p{L}\p{N}_])"""),
        "na" to Regex("""^\s*(sodium|νατριο)(?![\p{L}\p{N}_])"""),
        "chol" to Regex("""^\s*(cholesterol|χοληστερολη)(?![\p{L}\p{N}_])"""),
    )

    /** Parse candidates for one column only. A word boundary keeps salt and sodium separate. */
    fun read(text: String, column: Int): Map<String, Float> = buildMap {
        if (column !in 0..1) return@buildMap
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "")
            .lowercase(Locale.ROOT).replace('ς', 'σ')
        normalized.lineSequence().forEach { line ->
            val id = rows.entries.firstOrNull { it.value.containsMatchIn(line) }?.key ?: return@forEach
            if (containsKey(id)) return@forEach
            val amounts = quantity.findAll(line).mapNotNull { match ->
                match.groupValues[1].replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }
                    ?.let { it to match.groupValues[2] }
            }.toList()
            val amount = if (id == "kcal") {
                val calories = amounts.filter { (_, unit) -> unit == "kcal" || unit == "κκαλ" }
                if (calories.isNotEmpty()) calories.getOrNull(column)?.first
                else amounts.filter { it.second == "kj" }.getOrNull(column)?.first?.div(4.184f)
                    ?: plainCalories.matchEntire(line)?.groupValues?.getOrNull(column + 1)
                        ?.replace(',', '.')?.toFloatOrNull()?.takeIf(Float::isFinite)
            } else amounts.filter { (_, unit) -> unit in setOf("g", "γρ", "mg", "μg", "µg", "ug", "mcg") }.getOrNull(column)
                ?.let { (value, unit) ->
                    // Convert the label unit to the stable display unit for this nutrient.
                    val grams = when (unit) {
                        "mg" -> value / 1000f
                        "μg", "µg", "ug", "mcg" -> value / 1_000_000f
                        else -> value
                    }
                    when (NutrientTargets.adult.firstOrNull { it.id == id }?.unit) {
                        "mg" -> grams * 1000f
                        "µg" -> grams * 1_000_000f
                        else -> grams
                    }
                }
            amount?.let { put(id, it) }
        }
    }

    // INVARIANT: A serving or a volume becomes a mass only when the user supplies the label weight.
    fun per100(values: Map<String, Float>, basis: FitLabelBasis, referenceMass: Double?): Map<String, Float>? {
        val mass = if (basis == FitLabelBasis.Grams) 100.0 else referenceMass?.takeIf { it.isFinite() && it in 0.001..5000.0 }
            ?: return null
        return values.filterValues { it.isFinite() && it >= 0f }
            .mapValues { (_, value) -> (value * 100.0 / mass).toFloat() }
            .filter { (key, value) ->
                value <= when {
                    key == "kcal" -> 1000f
                    key in FitNutritionFacts.grams -> 100f
                    else -> 1_000_000f
                }
            }
    }
}

@Composable
internal fun FitLabelScanDialog(onDismiss: () -> Unit, onApply: (Map<String, Float>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var ownedFile by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }
    var text by remember(photo) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var basis by rememberSaveable(photo) { mutableStateOf<FitLabelBasis?>(null) }
    var column by rememberSaveable(photo) { mutableIntStateOf(0) }
    var mass by rememberSaveable(photo) { mutableStateOf("") }
    val parsed = remember(text, column) { FitLabelParser.read(text, column) }
    val values = remember(parsed, basis, mass) { basis?.let { FitLabelParser.per100(parsed, it, FitServing.amount(mass)) } }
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
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            context.cacheDir.listFiles { file -> file.name.startsWith("fit-label-") && file.name != ownedFile }
                ?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }
    }
    LaunchedEffect(photo) {
        val uri = photo?.let(Uri::parse) ?: return@LaunchedEffect
        failed = false
        busy = true
        try { text = DocumentScanEngine.recognizeText(context.applicationContext, uri).take(12_000); failed = text.isBlank() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { busy = false }
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { removeOwned(); onDismiss() },
        title = { Text(stringResource(I18nR.string.fit_scan_nutrition_label)) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(enabled = pendingCapture == null, onClick = {
                            removeOwned()
                            photo = null
                            scope.launch {
                                try {
                                    val file = withContext(Dispatchers.IO) { File.createTempFile("fit-label-", ".jpg", context.cacheDir) }
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    ownedFile = file.name
                                    pendingCapture = uri.toString()
                                    capture.launch(uri)
                                } catch (e: CancellationException) { throw e }
                                  catch (_: Exception) { failed = true; photo = null; pendingCapture = null; removeOwned() }
                            }
                        }) { Text(stringResource(I18nR.string.camera_native_capture)) }
                        TextButton(enabled = pendingCapture == null && !busy,
                            onClick = { choose.launch("image/*") }) { Text(stringResource(I18nR.string.fit_choose_label_photo)) }
                    }
                }
                photo?.let { source ->
                    item {
                        AsyncImage(model = Uri.parse(source), contentDescription = stringResource(I18nR.string.fit_scan_nutrition_label),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp))
                    }
                }
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (failed) item { Text(stringResource(I18nR.string.pdft_error_title)) }
                if (text.isNotBlank()) {
                    item {
                        Text(stringResource(I18nR.string.fit_label_review))
                        if (basis == null) Text(stringResource(I18nR.string.fit_label_choose_basis),
                            style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(I18nR.string.fit_label_apply_note),
                            style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FitLabelBasis.entries.forEach { option ->
                                val label = when (option) {
                                    FitLabelBasis.Grams -> "100 g"
                                    FitLabelBasis.Milliliters -> "100 mL"
                                    FitLabelBasis.Serving -> stringResource(I18nR.string.fit_recipe_servings)
                                }
                                FilterChip(selected = basis == option, onClick = { basis = option }, label = { Text(label) })
                            }
                        }
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0, 1).forEach { index ->
                                FilterChip(selected = column == index, onClick = { column = index },
                                    label = { Text(stringResource(I18nR.string.fit_label_column, index + 1)) })
                            }
                        }
                        if (basis == FitLabelBasis.Milliliters || basis == FitLabelBasis.Serving) {
                            OutlinedTextField(mass,
                                { mass = it.filter { ch -> ch in '0'..'9' || ch == ',' || ch == '.' }.take(10) },
                                singleLine = true, isError = FitServing.amount(mass) == null,
                                label = { Text(stringResource(I18nR.string.fit_label_mass)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        }
                    }
                    if (basis != null && values.isNullOrEmpty() && parsed.isEmpty()) item {
                        Text(stringResource(I18nR.string.fit_label_no_values))
                    }
                    values?.takeIf { it.isNotEmpty() }?.let { reviewed -> item {
                        NutritionFactList(reviewed)
                        Text(stringResource(I18nR.string.fit_facts_known), style = MaterialTheme.typography.bodySmall)
                        (listOf("kcal", "protein", "carbs", "fat", "fiber", "sugars", "salt", "sat") +
                            NutrientTargets.adult.map { it.id }).filterNot { it in reviewed }.forEach { id ->
                            Text(factLabel(id) + " · —", style = MaterialTheme.typography.bodySmall)
                        }
                    } }
                    item { Text(text.take(1700), style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && !values.isNullOrEmpty(), onClick = {
                values?.let(onApply)
                removeOwned()
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = { removeOwned(); onDismiss() }) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
