package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitMealPlanner(
    repository: FitJournalRepository,
    initialDay: String,
    dayFoods: List<LoggedMeal>,
    goals: FitGoals,
    onDismiss: () -> Unit,
    onLogged: (FitUndo) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val templates by remember(repository) { repository.observeTemplates() }.collectAsStateWithLifecycle(emptyList())
    val recipes by remember(repository) { repository.observeRecipes() }.collectAsStateWithLifecycle(emptyList())
    var selectedDay by rememberSaveable(initialDay) { mutableStateOf(initialDay) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var addingFood by rememberSaveable { mutableStateOf(false) }
    var addingRecipe by rememberSaveable { mutableStateOf(false) }
    var recipeServings by rememberSaveable { mutableStateOf(1.0) }
    var showShopping by rememberSaveable { mutableStateOf(false) }
    var shoppingWeek by rememberSaveable { mutableStateOf(true) }
    var checkedShopping by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("snack") }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var removingTemplate by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val selected = remember(selectedDay) { runCatching { LocalDate.parse(selectedDay) }.getOrDefault(today) }
    val week = remember(selected) { selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val weekEnd = week.plusDays(6)
    val plans by remember(repository, week, weekEnd) { repository.observePlans(week.toString(), weekEnd.toString()) }
        .collectAsStateWithLifecycle(emptyList())
    val planned = remember(plans, selectedDay) { plans.filter { it.day == selectedDay } }
    val daySummary = remember(planned, goals.calories) { FitYazio.planSummary(planned, goals.calories) }
    val weekSummary = remember(plans, goals.calories) { FitYazio.planSummary(plans, goals.calories * 7) }
    val shoppingItems = remember(plans, planned, shoppingWeek) {
        FitYazio.shoppingList(if (shoppingWeek) plans else planned)
    }
    val checkedKeys = remember(checkedShopping) {
        checkedShopping.split('\n').filter { it.isNotEmpty() }.toSet()
    }
    fun energy(kcal: Int) = "${FitEnergy.toDisplay(kcal, goals.useKj)} ${FitEnergy.unitLabel(goals.useKj)}"
    fun macroText(value: Float?) = value?.let { "%.0f".format(it) } ?: "—"
    val edited = templates.firstOrNull { it.id == editor }
    val formatted = remember { DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()) }

    fun write(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }

    if (addingFood) {
        CatalogSearchDialog("", remaining = null, supplements = false, ingredient = true,
            initialCategory = category, onDismiss = { addingFood = false },
            onSelect = { food ->
                addingFood = false
                write { repository.savePlan(FitYazio.planFromFood(food, selectedDay, category)) }
            })
        return
    }
    if (editor == "" || edited != null) {
        FitTemplateEditor(existing = edited, suggestions = dayFoods, repository = repository, onDismiss = { editor = null })
        return
    }
    removing?.let { id ->
        val title = if (removingTemplate) templates.firstOrNull { it.id == id }?.title else planned.firstOrNull { it.id == id }?.title
        TelosDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(I18nR.string.hc_delete)) },
            text = { Text(title.orEmpty()) },
            containerColor = virtualAppPopup(),
            confirmButton = {
                TextButton(onClick = {
                    val template = removingTemplate
                    removing = null
                    write { if (template) repository.removeTemplate(id) else repository.removePlan(id) }
                }) { Text(stringResource(I18nR.string.hc_delete)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
        return
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_meal_planner)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { selectedDay = selected.minusWeeks(1).toString() }) { Text(stringResource(I18nR.string.hc_previous)) }
                        TextButton(onClick = { selectedDay = today.toString() }) { Text(stringResource(I18nR.string.date_today)) }
                        TextButton(onClick = { selectedDay = selected.plusWeeks(1).toString() }) { Text(stringResource(I18nR.string.hc_next)) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0L..6L).forEach { offset ->
                            val day = week.plusDays(offset)
                            FilterChip(selected = day == selected, onClick = { selectedDay = day.toString() },
                                label = { Text(day.format(formatted)) })
                        }
                    }
                }
                item {
                    val summaryText = stringResource(
                        if (daySummary.remainingKcal >= 0) I18nR.string.fit_yazio_plan_day_summary
                        else I18nR.string.fit_yazio_plan_day_over,
                        energy(daySummary.kcal), energy(daySummary.goalKcal),
                        energy(kotlin.math.abs(daySummary.remainingKcal)),
                    )
                    Text(summaryText, style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { contentDescription = summaryText })
                    LinearProgressIndicator(progress = { daySummary.fraction },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = summaryText })
                    Text(stringResource(I18nR.string.fit_yazio_plan_macros,
                        macroText(daySummary.protein), macroText(daySummary.carbs), macroText(daySummary.fat)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(I18nR.string.fit_yazio_plan_week_summary,
                        energy(weekSummary.kcal), energy(weekSummary.goalKcal)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (daySummary.entryCount > 0 && daySummary.reportedKcalEntries < daySummary.entryCount) Text(
                        stringResource(I18nR.string.fit_yazio_plan_partial_kcal,
                            daySummary.reportedKcalEntries, daySummary.entryCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("breakfast", "lunch", "dinner", "snack").forEach { type ->
                            FilterChip(selected = category == type, onClick = { category = type },
                                label = { Text(mealTypeLabel(type)) })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(enabled = !busy, onClick = { addingFood = true }) {
                            Text(stringResource(I18nR.string.fit_yazio_plan_add_food))
                        }
                        FilledTonalButton(enabled = !busy && recipes.isNotEmpty(),
                            onClick = { addingRecipe = !addingRecipe }) {
                            Text(stringResource(I18nR.string.fit_yazio_plan_add_recipe))
                        }
                        TextButton(onClick = { showShopping = !showShopping }) {
                            Text(stringResource(I18nR.string.fit_yazio_shopping_list))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !busy && planned.isNotEmpty(), onClick = {
                            write { repository.savePlans(FitYazio.copyPlans(planned, 1)) }
                        }) { Text(stringResource(I18nR.string.fit_yazio_plan_copy_day)) }
                        TextButton(enabled = !busy && plans.isNotEmpty(), onClick = {
                            write { repository.savePlans(FitYazio.copyPlans(plans, 7)) }
                        }) { Text(stringResource(I18nR.string.fit_yazio_plan_copy_week)) }
                    }
                }
                if (addingRecipe) item {
                    Text(stringResource(I18nR.string.fit_yazio_plan_servings),
                        style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.5, 1.0, 2.0).forEach { servings ->
                            FilterChip(selected = recipeServings == servings,
                                onClick = { recipeServings = servings },
                                label = { Text(FitServing.display(servings)) })
                        }
                    }
                }
                if (addingRecipe) items(recipes, key = { "plan-recipe:${it.id}" }) { recipe ->
                    val rating = remember(recipe) { FitYazio.rating(recipe) }
                    Text(recipe.name + (rating?.let { " · ${it.score}/100" } ?: ""),
                        style = MaterialTheme.typography.titleSmall)
                    TextButton(enabled = !busy, onClick = {
                        FitYazio.planFromRecipe(recipe, selectedDay, category, recipeServings)?.let { plan ->
                            write { repository.savePlan(plan); addingRecipe = false }
                        }
                    }) { Text(stringResource(I18nR.string.fit_plan_meal)) }
                    HorizontalDivider()
                }
                if (showShopping) item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !shoppingWeek, onClick = { shoppingWeek = false },
                            label = { Text(stringResource(I18nR.string.fit_yazio_shopping_day)) })
                        FilterChip(selected = shoppingWeek, onClick = { shoppingWeek = true },
                            label = { Text(stringResource(I18nR.string.fit_yazio_shopping_week)) })
                    }
                    if (shoppingItems.isEmpty()) Text(
                        stringResource(I18nR.string.fit_yazio_shopping_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    shoppingItems.forEach { shoppingItem ->
                        FitShoppingRow(shoppingItem, shoppingItem.key in checkedKeys) { checked ->
                            val next = if (checked) checkedKeys + shoppingItem.key
                                else checkedKeys - shoppingItem.key
                            checkedShopping = next.joinToString("\n")
                        }
                    }
                    if (shoppingItems.isNotEmpty()) {
                        val shoppingTitle = stringResource(I18nR.string.fit_yazio_shopping_title)
                        TextButton(onClick = {
                            val text = FitYazio.shoppingText(shoppingItems, shoppingTitle)
                            context.startActivity(android.content.Intent.createChooser(
                                android.content.Intent(android.content.Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, text),
                                shoppingTitle,
                            ))
                        }) { Text(stringResource(I18nR.string.fit_yazio_shopping_share)) }
                    }
                }
                if (planned.isEmpty()) item {
                    Text(stringResource(I18nR.string.fit_planner_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(planned, key = { "plan:${it.id}" }) { plan ->
                    Text(plan.title + " · " + mealTypeLabel(plan.category), style = MaterialTheme.typography.titleSmall)
                    val planTotals = FitYazio.planSummary(listOf(plan), goals.calories)
                    Text(energy(planTotals.kcal) + " · " + stringResource(I18nR.string.fit_yazio_plan_macros,
                        macroText(planTotals.protein), macroText(planTotals.carbs), macroText(planTotals.fat)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(plan.meals.joinToString(", ") { meal ->
                        "${meal.name} (${FitServing.display(meal.servingGrams)} g)"
                    }, style = MaterialTheme.typography.bodySmall, maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (plan.loggedIds.isEmpty()) {
                            TextButton(enabled = !busy && selected <= today, onClick = {
                                write { repository.logPlan(plan.id)?.let(onLogged) }
                            }) { Text(stringResource(I18nR.string.fit_mark_eaten)) }
                        } else Text(stringResource(I18nR.string.fit_eaten), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { removingTemplate = false; removing = plan.id }) { Text(stringResource(I18nR.string.hc_delete)) }
                    }
                    HorizontalDivider()
                }
                item {
                    if (error) Text(stringResource(I18nR.string.pdft_error_title))
                    FlowRow {
                        FilledTonalButton(enabled = templates.isNotEmpty(), onClick = { choosing = !choosing }) {
                            Text(stringResource(I18nR.string.fit_plan_meal))
                        }
                        TextButton(onClick = { editor = "" }) { Text(stringResource(I18nR.string.fit_meal_template)) }
                    }
                }
                if (templates.isEmpty()) item {
                    Text(stringResource(I18nR.string.fit_templates_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(templates, key = { "template:${it.id}" }) { template ->
                    Text(template.title, style = MaterialTheme.typography.titleSmall)
                    FlowRow {
                        if (choosing) TextButton(enabled = !busy, onClick = {
                            val plan = FitPlannedMeal(day = selectedDay, title = template.title, category = category, meals = template.meals)
                            write { repository.savePlan(plan); choosing = false }
                        }) { Text(stringResource(I18nR.string.fit_plan_meal)) }
                        TextButton(onClick = { editor = template.id }) { Text(stringResource(I18nR.string.edit)) }
                        TextButton(onClick = { removingTemplate = true; removing = template.id }) { Text(stringResource(I18nR.string.hc_delete)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun FitTemplateEditor(
    existing: FitMealTemplate?,
    suggestions: List<LoggedMeal>,
    repository: FitJournalRepository,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var encoded by rememberSaveable(existing?.id) { mutableStateOf(FitDiary.encodeMeals(existing?.meals.orEmpty())) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val meals = remember(encoded) { FitDiary.decodeMeals(encoded) }
    if (picking) {
        CatalogSearchDialog("", remaining = 0, supplements = false, ingredient = true, onDismiss = { picking = false },
            onSelect = { encoded = FitDiary.encodeMeals(meals + it); picking = false })
        return
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_meal_template)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(title, { title = it.take(120) }, label = { Text(stringResource(I18nR.string.au10_radio_name)) },
                        singleLine = true)
                    if (error) Text(stringResource(I18nR.string.od_save_failed))
                }
                items(meals, key = { it.id }) { meal ->
                    Text("${meal.name} · ${FitServing.display(meal.servingGrams)} g")
                    TextButton(onClick = { encoded = FitDiary.encodeMeals(meals.filterNot { it.id == meal.id }) }) {
                        Text(stringResource(I18nR.string.menu_remove))
                    }
                }
                if (meals.size < 100) item {
                    FilledTonalButton(onClick = { picking = true }) { Text(stringResource(I18nR.string.fit_add_food)) }
                }
                items(suggestions.filterNot { item -> meals.any { it.id == item.id } }.take(20), key = { "suggestion:${it.id}" }) { item ->
                    TextButton(enabled = meals.size < 100, onClick = { encoded = FitDiary.encodeMeals(meals + item) }) { Text("+ ${item.name}") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && title.isNotBlank() && meals.isNotEmpty(), onClick = {
                busy = true
                val template = existing?.copy(title = title.trim(), meals = meals) ?: FitMealTemplate(title = title.trim(), meals = meals)
                scope.launch {
                    try { repository.saveTemplate(template); onDismiss() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text(stringResource(I18nR.string.save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
