package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

internal class FitDuplicateBarcode : IllegalArgumentException()

internal fun personalBarcode(text: String): String? = text.trim().takeIf {
    it.length in setOf(8, 12, 13, 14) && it.all { ch -> ch in '0'..'9' }
}

/** GTIN check digit (EAN-8/UPC-A/EAN-13/GTIN-14 share the mod-10 scheme). */
internal fun validBarcodeChecksum(code: String): Boolean {
    if (personalBarcode(code) == null) return false
    val digits = code.map { it - '0' }
    val sum = digits.dropLast(1).reversed().mapIndexed { index, digit ->
        digit * if (index % 2 == 0) 3 else 1
    }.sum()
    return (10 - sum % 10) % 10 == digits.last()
}

// Older saved editor state can have fewer fields than the current form.
internal fun restoredFoodEditorValues(fields: List<String>, values: List<String>, known: Map<String, Float>, serving: Double): List<String> =
    fields.mapIndexed { index, id ->
        values.getOrNull(index) ?: known[id]?.let { FitServing.display(it * 100.0 / serving) }.orEmpty()
    }

internal fun personalFood(seed: LoggedMeal?, name: String, barcode: String?, serving: Double, per100: Map<String, Float>): LoggedMeal {
    val values = per100.mapValues { (_, value) -> (value * serving / 100).toFloat() }
    return FitNutritionFacts.fromPortion(
        LoggedMeal(
            id = seed?.id?.takeIf { seed.source == FoodSource.Personal.name } ?: UUID.randomUUID().toString(),
            name = name.trim(), calories = 0, protein = 0f, carbs = 0f, fat = 0f,
            category = "snack", source = FoodSource.Personal.name, catalogId = barcode,
        ),
        serving, values,
    )
}

@Composable
internal fun FitMyFoodsDialog(repository: FitJournalRepository, onDismiss: () -> Unit) {
    val foods by remember(repository) { repository.observePersonalFoods() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf(false) }
    val editing = foods.firstOrNull { it.id == editId }
    if (editId == "" || editing != null) {
        FitPersonalEditor(repository, editing, onDismiss = { editId = null }, onSaved = { editId = null })
        return
    }
    deleting?.let { id ->
        TelosDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(I18nR.string.hc_delete)) },
            text = { Text(foods.firstOrNull { it.id == id }?.name.orEmpty()) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        try { repository.removePersonalFood(id) } catch (e: CancellationException) { throw e }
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
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_my_foods)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilledTonalButton(onClick = { editId = "" }) { Text(stringResource(I18nR.string.hc_add)) }
                    if (error) Text(stringResource(I18nR.string.pdft_error_title))
                    if (foods.isEmpty()) Text(
                        stringResource(I18nR.string.fit_my_foods_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(foods, key = { it.id }) { food ->
                    Text(food.name, style = MaterialTheme.typography.titleSmall)
                    food.catalogId?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    FlowRow {
                        TextButton(onClick = { editId = food.id }) { Text(stringResource(I18nR.string.edit)) }
                        TextButton(onClick = { deleting = food.id }) { Text(stringResource(I18nR.string.hc_delete)) }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
internal fun FitPersonalEditor(
    repository: FitJournalRepository,
    seed: LoggedMeal?,
    onDismiss: () -> Unit,
    onSaved: (LoggedMeal) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val current = remember(seed) { seed?.let(FitNutritionFacts::known).orEmpty() }
    var name by rememberSaveable(seed?.id) { mutableStateOf(seed?.name.orEmpty()) }
    var barcode by rememberSaveable(seed?.id) { mutableStateOf(seed?.catalogId?.let(::personalBarcode).orEmpty()) }
    var grams by rememberSaveable(seed?.id) { mutableStateOf(FitServing.display(seed?.servingGrams ?: 100.0)) }
    val amount = FitServing.amount(grams)
    val fields = remember {
        listOf("kcal", "protein", "carbs", "fat", "fiber", "sugars", "salt", "sat") +
            NutrientTargets.adult.map { it.id }
    }
    var values by rememberSaveable(seed?.id) { mutableStateOf(ArrayList(fields.map { id ->
        current[id]?.let { FitServing.display(it * 100.0 / (seed?.servingGrams ?: 100.0)) }.orEmpty()
    })) }
    val fieldValues = restoredFoodEditorValues(fields, values, current, seed?.servingGrams ?: 100.0)
    var scanning by rememberSaveable(seed?.id) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var duplicate by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // An already-stored barcode stays editable; new/changed ones need a valid check digit.
    val validBarcode = barcode.isEmpty() || barcode == seed?.catalogId || validBarcodeChecksum(barcode)
    fun nutrient(input: String): Float? =
        input.trim().takeIf { it.matches(Regex("[0-9]+(?:[.,][0-9]+)?")) }
            ?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..1_000_000f }
    val valid = name.isNotBlank() && amount != null && validBarcode && fieldValues.all { it.isBlank() || nutrient(it) != null }
    if (scanning) {
        FitLabelScanDialog(onDismiss = { scanning = false }, onApply = { scanned ->
            // A scanned label replaces the form: nutrients the label did not
            // report are cleared, not silently kept from another product.
            values = ArrayList(fields.map { id ->
                scanned[id]?.let { FitServing.display(it.toDouble()) }.orEmpty()
            })
            scanning = false
        })
        return
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_my_foods)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(name, { name = it.take(160) }, label = { Text(stringResource(I18nR.string.au10_radio_name)) }, singleLine = true)
                    OutlinedTextField(barcode, { barcode = it.filter(Char::isDigit).take(14); duplicate = false }, label = {
                        Text(stringResource(I18nR.string.fit_barcode_label))
                    }, singleLine = true, isError = !validBarcode || duplicate,
                        supportingText = if (!validBarcode) {
                            { Text(stringResource(I18nR.string.fit_barcode_invalid)) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(grams, { grams = it.take(10) }, label = { Text(stringResource(I18nR.string.fit_serving_grams)) },
                        isError = amount == null, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    TextButton(onClick = { scanning = true }) { Text(stringResource(I18nR.string.fit_scan_nutrition_label)) }
                    Text(stringResource(I18nR.string.fit_label_per_100), style = MaterialTheme.typography.titleSmall)
                }
                fields.forEachIndexed { index, id ->
                    item(key = id) {
                        val value = fieldValues[index]
                        OutlinedTextField(value, { next ->
                            values = ArrayList(fieldValues).apply { set(index, next.take(12)) }
                        }, label = {
                            val unit = NutrientTargets.adult.firstOrNull { it.id == id }?.unit
                                ?: if (id == "kcal") "kcal" else "g"
                            Text(factLabel(id) + " ($unit)")
                        }, singleLine = true,
                            isError = value.isNotBlank() && nutrient(value) == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                }
                if (duplicate || failed) item { Text(stringResource(if (duplicate) I18nR.string.fit_barcode_exists else I18nR.string.od_save_failed)) }
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !saving, onClick = {
                val size = amount ?: return@TextButton
                val updated = current.mapValues { (_, value) -> (value * 100.0 / (seed?.servingGrams ?: 100.0)).toFloat() }.toMutableMap()
                fields.forEachIndexed { index, id ->
                    val value = nutrient(fieldValues[index])
                    if (value == null) updated.remove(id) else updated[id] = value
                }
                val food = personalFood(seed, name, personalBarcode(barcode), size, updated)
                saving = true
                scope.launch {
                    try { repository.savePersonalFood(food); onSaved(food) }
                    catch (e: CancellationException) { throw e }
                    catch (_: FitDuplicateBarcode) { duplicate = true }
                    catch (_: Exception) { failed = true }
                    finally { saving = false }
                }
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
