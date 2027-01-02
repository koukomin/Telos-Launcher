package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitPortionFields(
    quantity: String,
    onQuantity: (String) -> Unit,
    household: FitHouseholdServing?,
    useHousehold: Boolean,
    onToggle: (Boolean) -> Unit,
    valid: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val servingLabel = household?.name?.ifBlank { stringResource(I18nR.string.fit_recipe_servings) }
        if (household != null && servingLabel != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !useHousehold, onClick = { if (useHousehold) onToggle(false) }, label = { Text("g") })
                FilterChip(selected = useHousehold, onClick = { if (!useHousehold) onToggle(true) },
                    label = { Text("$servingLabel · ${FitServing.display(household.grams)} g") })
            }
        }
        OutlinedTextField(
            value = quantity,
            onValueChange = { onQuantity(it.filter { ch -> ch in '0'..'9' || ch == ',' || ch == '.' }.take(10)) },
            label = { Text(if (useHousehold && servingLabel != null) servingLabel else stringResource(I18nR.string.fit_serving_grams)) },
            singleLine = true,
            isError = !valid,
            supportingText = if (!valid) {
                { Text(stringResource(I18nR.string.fit_check_values)) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun FitEditPortionDialog(meal: LoggedMeal, onDismiss: () -> Unit, onSave: (LoggedMeal) -> Unit) {
    var quantity by rememberSaveable(meal.id) { mutableStateOf(FitServing.display(meal.servingGrams)) }
    var household by rememberSaveable(meal.id) { mutableStateOf(false) }
    val grams = FitServing.amount(quantity)?.let { it * if (household) meal.household?.grams ?: 0.0 else 1.0 }
        ?.takeIf { it in 0.001..5000.0 }
    val adjusted = remember(meal, grams) { grams?.let { FitNutritionFacts.resize(meal, it, meal.category, keepId = true) } }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_edit_portion)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(meal.name, style = MaterialTheme.typography.titleMedium)
                    FitPortionFields(quantity, { quantity = it }, meal.household, household, {
                        household = it
                        // Keep the same mass when switching units, not reset to 1.
                        quantity = if (it) FitServing.display((grams ?: meal.servingGrams) / (meal.household?.grams ?: 1.0))
                            else FitServing.display(grams ?: meal.servingGrams)
                    }, adjusted != null)
                }
                if (adjusted != null) item { NutritionFactList(FitNutritionFacts.known(adjusted)) }
            }
        },
        confirmButton = {
            TextButton(enabled = adjusted != null, onClick = { adjusted?.let(onSave) }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
