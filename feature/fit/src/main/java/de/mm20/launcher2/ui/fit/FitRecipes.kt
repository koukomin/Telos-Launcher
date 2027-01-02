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
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.util.UUID
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitRecipeBuilder(
    existing: SavedRecipe?,
    seed: List<LoggedMeal>,
    onDismiss: () -> Unit,
    onSave: (SavedRecipe) -> Unit,
) {
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var yieldText by rememberSaveable(existing?.id) { mutableStateOf(existing?.yieldGrams?.let { FitServing.display(it) }.orEmpty()) }
    var count by rememberSaveable(existing?.id) { mutableStateOf((existing?.servings ?: 1).toString()) }
    var encoded by rememberSaveable(existing?.id) { mutableStateOf(FitDiary.encodeMeals(existing?.items ?: seed)) }
    val ingredients = remember(encoded) { FitDiary.decodeMeals(encoded) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val edited = ingredients.firstOrNull { it.id == editingId }
    val yieldGrams = FitServing.amount(yieldText, max = 50_000.0)
    val servings = count.toIntOrNull()?.takeIf { it in 1..100 }
    if (adding) {
        CatalogSearchDialog(
            initialQuery = "", remaining = 0, supplements = false, ingredient = true,
            onDismiss = { adding = false },
            onSelect = {
                encoded = FitDiary.encodeMeals(ingredients + it)
                adding = false
            },
        )
    } else if (edited != null) {
        FitEditPortionDialog(edited, onDismiss = { editingId = null }, onSave = { meal ->
            encoded = FitDiary.encodeMeals(ingredients.map { if (it.id == meal.id) meal else it })
            editingId = null
        })
    } else TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) I18nR.string.fit_create_recipe else I18nR.string.edit)) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(120) },
                        singleLine = true, label = { Text(stringResource(I18nR.string.fit_recipe_name)) },
                    )
                }
                item {
                    OutlinedTextField(
                        value = yieldText,
                        onValueChange = { yieldText = it.filter { ch -> ch in '0'..'9' || ch == ',' || ch == '.' }.take(10) },
                        singleLine = true, isError = yieldGrams == null,
                        label = { Text(stringResource(I18nR.string.fit_cooked_yield)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                item {
                    OutlinedTextField(
                        value = count, onValueChange = { count = it.filter { ch -> ch in '0'..'9' }.take(3) },
                        singleLine = true, isError = servings == null,
                        label = { Text(stringResource(I18nR.string.fit_recipe_servings)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                item {
                    FilledTonalButton(onClick = { adding = true }) { Text(stringResource(I18nR.string.fit_add_ingredient)) }
                }
                items(ingredients, key = { it.id }) { ingredient ->
                    Column {
                        Text("${ingredient.name} · ${FitServing.display(ingredient.servingGrams)} g")
                        FlowRow {
                            TextButton(onClick = { editingId = ingredient.id }) { Text(stringResource(I18nR.string.edit)) }
                            TextButton(onClick = {
                                encoded = FitDiary.encodeMeals(ingredients.filterNot { it.id == ingredient.id })
                            }) { Text(stringResource(I18nR.string.hc_delete)) }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && yieldGrams != null && servings != null && ingredients.isNotEmpty(), onClick = {
                val cooked = yieldGrams ?: return@TextButton
                val portions = servings ?: return@TextButton
                onSave(SavedRecipe(existing?.id ?: UUID.randomUUID().toString(), name.trim(), ingredients, cooked, portions))
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

@Composable
internal fun FitRecipeLogDialog(
    recipe: SavedRecipe,
    day: String,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onLog: (LoggedMeal) -> Unit,
    onLogLegacy: () -> Unit,
) {
    var amount by rememberSaveable(recipe.id) { mutableStateOf("1") }
    var category by rememberSaveable(recipe.id) { mutableStateOf("snack") }
    val servingCount = FitServing.amount(amount, max = 100.0)
    val portion = remember(recipe, day, category, servingCount) {
        servingCount?.let { FitServing.recipeMeal(recipe, it, day, category) }
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        title = { Text(recipe.name) },
        containerColor = virtualAppPopup(),
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recipe.yieldGrams != null) {
                    item {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it.filter { ch -> ch in '0'..'9' || ch == ',' || ch == '.' }.take(8) },
                            singleLine = true,
                            label = { Text(stringResource(I18nR.string.fit_recipe_servings)) },
                            isError = portion == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("breakfast", "lunch", "dinner", "snack").forEach { type ->
                                FilterChip(selected = category == type, onClick = { category = type },
                                    label = { Text(mealTypeLabel(type)) })
                            }
                        }
                    }
                    if (portion != null) item { NutritionFactList(FitNutritionFacts.known(portion)) }
                } else {
                    items(recipe.items, key = { it.id }) { Text(it.name) }
                }
                item { TextButton(onClick = onEdit) { Text(stringResource(I18nR.string.edit)) } }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
        confirmButton = {
            TextButton(enabled = portion != null || (recipe.yieldGrams == null && recipe.items.isNotEmpty()), onClick = {
                if (recipe.yieldGrams == null) onLogLegacy() else portion?.let(onLog)
            }) { Text(stringResource(I18nR.string.fit_add_food)) }
        },
    )
}
