package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitNutritionPane(
    viewModel: FitViewModel,
    repository: FitJournalRepository,
    barcode: String,
    initialDay: String?,
    primaryAccent: Color,
    successAccent: Color,
    warningAccent: Color,
    onOpenActivity: () -> Unit,
    onError: () -> Unit,
) {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    val recipes by remember(repository) { repository.observeRecipes() }.collectAsStateWithLifecycle(emptyList())
    val recents by remember(repository) { repository.observeRecents() }.collectAsStateWithLifecycle(emptyList())
    val frequent by remember(repository) { repository.observeFrequent() }.collectAsStateWithLifecycle(emptyList())
    val library by remember(repository) { repository.observeLibrary() }.collectAsStateWithLifecycle(emptyList())
    val dailyCalories by remember(repository) { repository.observeDays() }.collectAsStateWithLifecycle(emptyMap())
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    var viewDay by rememberSaveable(initialDay) { mutableStateOf(initialDay ?: FitDiary.today()) }
    val today = FitDiary.today()
    val loadedDay by remember(repository, viewDay) { repository.observeDay(viewDay) }.collectAsStateWithLifecycle(emptyList())
    val dayMeals = remember(loadedDay, viewDay) { loadedDay.filter { it.day == viewDay } }
    val foods = remember(dayMeals) { dayMeals.filterNot { it.isSupplement } }
    val supplements = remember(dayMeals) { dayMeals.filter { it.isSupplement } }
    val totals = remember(dayMeals) { FitNutritionFacts.totals(dayMeals) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var showDayDetails by rememberSaveable { mutableStateOf(false) }
    val exerciseByDay by remember(repository, viewDay) { repository.observeExercise(viewDay) }.collectAsStateWithLifecycle(emptyList())
    val todayExercise = remember(exerciseByDay, viewDay) { exerciseByDay.filter { it.day == viewDay } }
    val foodKcal = dayMeals.sumOf { it.calories }
    val burned = todayExercise.sumOf { it.kcal }
    val caloriesComplete = remember(dayMeals) { FitNutritionFacts.caloriesComplete(dayMeals) }
    val remaining = (goals.calories - foodKcal + burned).takeIf { caloriesComplete }
    var showFood by rememberSaveable(barcode) { mutableStateOf(barcode.isNotBlank()) }
    var pendingBarcode by rememberSaveable(barcode) { mutableStateOf(barcode) }
    var showSupplement by rememberSaveable { mutableStateOf(false) }
    var showPlanner by rememberSaveable { mutableStateOf(false) }
    var showMoreActions by rememberSaveable { mutableStateOf(false) }
    var showExercise by rememberSaveable { mutableStateOf(false) }
    var exerciseEditing by rememberSaveable { mutableStateOf<String?>(null) }
    var showPersonalFoods by rememberSaveable { mutableStateOf(false) }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    var showPhotoMeal by rememberSaveable { mutableStateOf(false) }
    var showCsv by rememberSaveable { mutableStateOf(false) }
    var showGoals by remember { mutableStateOf(false) }
    var showBio by remember { mutableStateOf(false) }
    var showQuick by remember { mutableStateOf(false) }
    var addCategory by rememberSaveable { mutableStateOf(FitFoodDiary.defaultCategory(java.time.LocalTime.now().hour)) }
    var quickCategory by rememberSaveable { mutableStateOf(FitFoodDiary.defaultCategory(java.time.LocalTime.now().hour)) }
    var showDescribe by rememberSaveable { mutableStateOf(false) }
    var editPortion by rememberSaveable { mutableStateOf(false) }
    var recipeEditor by rememberSaveable { mutableStateOf<String?>(null) }
    var recipeLog by rememberSaveable { mutableStateOf<String?>(null) }
    var recipeCollections by remember(context) {
        mutableStateOf(FitRecipeCollectionsStore.load(context))
    }
    // null = all, "" = favorites, otherwise a collection name.
    var recipeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var recipeCollectionTarget by rememberSaveable { mutableStateOf<String?>(null) }
    fun updateRecipeCollections(next: FitYazio.RecipeCollections) {
        recipeCollections = next
        FitRecipeCollectionsStore.save(context, next)
        if (recipeFilter != null && recipeFilter != "" && recipeFilter !in next.collections) {
            recipeFilter = null
        }
    }
    var showInsights by rememberSaveable { mutableStateOf(false) }
    val useKj = goals.useKj
    fun energy(kcal: Int) = "${FitEnergy.toDisplay(kcal, useKj)} ${FitEnergy.unitLabel(useKj)}"
    val loggedDays = dailyCalories.keys
    val streak = remember(loggedDays, today) { FitEnergy.streak(loggedDays, today) }
    val dozen by viewModel.dozen.collectAsStateWithLifecycle()
    val bios by viewModel.bios.collectAsStateWithLifecycle()

    val week = remember(dailyCalories, today) {
        val end = runCatching { java.time.LocalDate.parse(today) }.getOrNull()
        if (end == null) emptyList() else (6L downTo 0L).map { offset ->
            val day = end.minusDays(offset).toString()
            day to (dailyCalories[day] ?: 0)
        }.filter { dailyCalories.isNotEmpty() }
    }
    val coverage = remember(dayMeals) { FitNutritionFacts.coverage(dayMeals) }
    val previousDay = remember(viewDay) {
        runCatching { java.time.LocalDate.parse(viewDay).minusDays(1).toString() }.getOrNull()
    }
    val previousMeals by remember(repository, previousDay) {
        if (previousDay == null) kotlinx.coroutines.flow.flowOf(emptyList())
        else repository.observeDay(previousDay)
    }.collectAsStateWithLifecycle(emptyList())
    val favoriteFoods = remember(library) { FitDiary.favorites(library).take(10) }
    val budget = remember(goals.calories, foodKcal, burned) {
        FitFoodDiary.calorieBudget(goals.calories, foodKcal, burned)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = primaryAccent),
                shape = MaterialTheme.shapes.largeIncreased,
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(stringResource(I18nR.string.fit_nutrition_hud), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { showFood = true }) { Text(stringResource(I18nR.string.fit_add_food)) }
                        FilledTonalButton(onClick = { backStack.add(FitScanRoute(viewDay)) }) { Text(stringResource(I18nR.string.fit_scan_barcode)) }
                        FilledTonalButton(onClick = { showPhotoMeal = true }) { Text(stringResource(I18nR.string.fit_photo_meal)) }
                        FilledTonalButton(onClick = onOpenActivity) { Text(stringResource(I18nR.string.fit_training)) }
                        TextButton(onClick = { showMoreActions = !showMoreActions }) { Text(stringResource(I18nR.string.action_more_actions)) }
                        if (showMoreActions) {
                            TextButton(onClick = { showPersonalFoods = true }) { Text(stringResource(I18nR.string.fit_my_foods)) }
                            TextButton(onClick = { showPlanner = true }) { Text(stringResource(I18nR.string.fit_meal_planner)) }
                            TextButton(onClick = { showGoals = true }) { Text(stringResource(I18nR.string.fit_goals)) }
                        }
                    }
                    val tdee = FitDiary.adaptiveExpenditure(
                        dailyCalories,
                        FitDiary.loadWeightLog(context),
                    )
                    // Calorie budget with exercise adjustment:
                    // goal + exercise = adjusted goal; adjusted - food = remaining.
                    Text(
                        stringResource(
                            I18nR.string.fit_budget_equation,
                            energy(budget.goalKcal), energy(budget.exerciseKcal),
                            energy(budget.adjustedGoalKcal), energy(budget.foodKcal),
                        ),
                        style = MaterialTheme.typography.bodySmall, color = primaryAccent,
                    )
                    Text("TDEE ${energy(tdee)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (streak > 0) Text(stringResource(I18nR.string.fit_streak, streak), style = MaterialTheme.typography.labelMedium, color = successAccent)
                    if (remaining != null) {
                        Text(
                            if (budget.remainingKcal >= 0) stringResource(
                                I18nR.string.fit_budget_remaining, energy(budget.remainingKcal), energy(budget.netKcal),
                            ) else stringResource(
                                I18nR.string.fit_budget_over, energy(budget.overKcal), energy(budget.netKcal),
                            ),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                            color = if (budget.remainingKcal >= 0) successAccent else MaterialTheme.colorScheme.error,
                        )
                        val budgetCd = stringResource(
                            I18nR.string.fit_budget_progress_cd,
                            energy(budget.foodKcal), energy(budget.adjustedGoalKcal),
                        )
                        LinearProgressIndicator(
                            progress = { budget.fraction },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                                .semantics { contentDescription = budgetCd },
                            color = if (budget.remainingKcal >= 0) successAccent else MaterialTheme.colorScheme.error,
                        )
                    } else {
                        FitCalorieUncertainty(coverage["kcal"] ?: 0, dayMeals.size)
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MacroProgressRow(stringResource(I18nR.string.fit_protein),
                            FitFoodDiary.macroProgress(dayMeals, "protein", goals.protein), successAccent)
                        MacroProgressRow(stringResource(I18nR.string.fit_carbs),
                            FitFoodDiary.macroProgress(dayMeals, "carbs", goals.carbs), primaryAccent)
                        MacroProgressRow(stringResource(I18nR.string.fit_fat),
                            FitFoodDiary.macroProgress(dayMeals, "fat", goals.fat), warningAccent)
                        val extras = listOf(
                            I18nR.string.fit_fiber to totals["fiber"],
                            I18nR.string.fit_sugars to totals["sugars"],
                            I18nR.string.fit_salt to totals["salt"],
                        ).filter { it.second != null }
                        if (extras.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            extras.forEach { (label, value) ->
                                Text(
                                    stringResource(label) + " " + "%.1f g".format(value),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showDayDetails = true }) { Text(stringResource(I18nR.string.dl_details)) }
                }
            }
        }
        item {
            val dayLabel = remember(viewDay) {
                runCatching {
                    java.time.LocalDate.parse(viewDay).format(
                        java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.getDefault()),
                    )
                }.getOrDefault(viewDay)
            }
            Text(dayLabel, style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val days = (0..13).map { d ->
                    val c = java.util.Calendar.getInstance()
                    c.add(java.util.Calendar.DAY_OF_YEAR, -d)
                    FitDiary.today(c.timeInMillis)
                }
                items(days, key = { it }) { day ->
                    TelosTechPill(
                        text = day.takeLast(5),
                        isSelected = viewDay == day,
                        onClick = { viewDay = day },
                        accentColor = telosAccentFor(0),
                    )
                }
            }
        }
        if (favoriteFoods.isNotEmpty() || frequent.isNotEmpty() || recents.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(I18nR.string.fit_add_to_meal), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FitFoodDiary.categories.forEach { category ->
                        FilterChip(
                            selected = quickCategory == category,
                            onClick = { quickCategory = category },
                            label = { Text(mealTypeLabel(category)) },
                        )
                    }
                }
            }
        }
        // Favorites, frequent and recent are separate sections; tapping a
        // food logs it into the meal selected above (not its old section).
        listOf(
            Triple("favorites", I18nR.string.fit_favorite_foods, favoriteFoods),
            Triple("frequent", I18nR.string.fit_frequent_foods, frequent),
            Triple("recent", I18nR.string.fit_recent_foods, recents),
        ).forEach { (section, label, sectionFoods) ->
            if (sectionFoods.isNotEmpty()) item(key = "fit-quick:$section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(sectionFoods, key = { section + ":" + (it.catalogId ?: it.name) }) { food ->
                            TelosTechPill(
                                text = food.name.take(30) + " · " + FitServing.display(food.servingGrams) + " g · " + energy(food.calories),
                                isSelected = false,
                                onClick = {
                                    viewModel.addMeal(
                                        food.copy(
                                            id = java.util.UUID.randomUUID().toString(),
                                            day = viewDay, category = quickCategory,
                                        ), context,
                                    )
                                },
                                accentColor = telosAccentFor(1),
                            )
                        }
                    }
                }
            }
        }
        FitFoodDiary.categories.forEach { category ->
            val summary = FitFoodDiary.mealSummary(category, foods, goals)
            val group = summary.entries
            item(key = "fit-category:$category") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        mealTypeLabel(category) + " · " + energy(summary.kcal) + " / " + energy(summary.targetKcal),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    )
                    if (group.isNotEmpty()) {
                        Text(
                            stringResource(
                                I18nR.string.fit_meal_macros,
                                summary.protein?.let { "%.0f".format(it) } ?: "—",
                                summary.carbs?.let { "%.0f".format(it) } ?: "—",
                                summary.fat?.let { "%.0f".format(it) } ?: "—",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val mealCd = stringResource(
                            I18nR.string.fit_meal_progress_cd, mealTypeLabel(category),
                            energy(summary.kcal), energy(summary.targetKcal),
                        )
                        LinearProgressIndicator(
                            progress = { summary.fraction },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = mealCd },
                            color = primaryAccent,
                        )
                    } else {
                        Text(
                            stringResource(I18nR.string.fit_meal_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { addCategory = category; showFood = true }) {
                            Text(stringResource(I18nR.string.fit_add_food))
                        }
                        TextButton(onClick = { quickCategory = category; showQuick = true }) {
                            Text(stringResource(I18nR.string.fit_quick_add))
                        }
                        val canCopyPrevious = previousMeals.any {
                            !it.isSupplement && FitFoodDiary.normalizeCategory(it.category) == category
                        }
                        if (canCopyPrevious) TextButton(
                            onClick = { viewModel.copyPreviousMeal(viewDay, category, context) },
                        ) { Text(stringResource(I18nR.string.fit_copy_previous_meal)) }
                    }
                }
            }
            items(group, key = { it.id }) { meal ->
                DiaryRow(
                    title = meal.name,
                    subtitle = "${FitServing.display(meal.servingGrams)} g",
                    trailing = if (meal.facts != null && "kcal" !in meal.facts) "—" else energy(meal.calories),
                    onDetails = { detailId = meal.id },
                    onDelete = { viewModel.removeMeal(meal.id, context) },
                    favorite = meal.favorite,
                    onFavorite = { viewModel.toggleFavorite(meal, context) },
                )
            }
        }
        item {
            DiaryHeader(stringResource(I18nR.string.fit_supplements), stringResource(I18nR.string.fit_add_supplement)) { showSupplement = true }
        }
        items(supplements, key = { it.id }) { item ->
            DiaryRow(
                title = item.name,
                subtitle = item.dose.ifBlank { if (item.facts?.isEmpty() == true) "—" else "${FitServing.display(item.servingGrams)} g" },
                trailing = if (item.calories > 0) "${item.calories} kcal" else item.dose,
                onDetails = { detailId = item.id },
                onDelete = { viewModel.removeMeal(item.id, context) },
            )
        }
        item {
            DiaryHeader(stringResource(I18nR.string.fit_exercise), stringResource(I18nR.string.fit_add_exercise)) {
                exerciseEditing = null
                showExercise = true
            }
        }
        items(todayExercise, key = { it.id }) { item ->
            DiaryRow(
                title = item.name,
                subtitle = "${item.minutes} min",
                trailing = "${item.kcal} kcal",
                onDelete = { viewModel.removeExercise(item.id, context) },
                confirmDelete = true,
                onDetails = { exerciseEditing = item.id; showExercise = true },
            )
        }
        item {
            Text(stringResource(I18nR.string.fit_recipes), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { recipeEditor = "" }) { Text(stringResource(I18nR.string.fit_create_recipe)) }
                if (viewDay == today && foods.isNotEmpty()) TextButton(onClick = { recipeEditor = "seed" }) {
                    Text(stringResource(I18nR.string.fit_save_recipe))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = recipeFilter == null, onClick = { recipeFilter = null },
                    label = { Text(stringResource(I18nR.string.fit_yazio_recipes_all)) },
                    modifier = Modifier.heightIn(min = 48.dp))
                FilterChip(selected = recipeFilter == "", onClick = { recipeFilter = "" },
                    label = { Text(stringResource(I18nR.string.fit_yazio_recipes_favorites)) },
                    modifier = Modifier.heightIn(min = 48.dp))
                recipeCollections.collections.keys.sorted().forEach { name ->
                    FilterChip(selected = recipeFilter == name, onClick = { recipeFilter = name },
                        label = { Text(name) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            if (FitYazio.filterRecipes(recipes, recipeCollections, recipeFilter).isEmpty() &&
                recipes.isNotEmpty()) Text(
                stringResource(I18nR.string.fit_yazio_recipes_none_in_filter),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(FitYazio.filterRecipes(recipes, recipeCollections, recipeFilter),
            key = { "recipe:${it.id}" }) { recipe ->
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(
                    role = androidx.compose.ui.semantics.Role.Button,
                ) { recipeLog = recipe.id },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                val recipeSummary = FitFoodDiary.recipeSummary(recipe)
                Column(Modifier.heightIn(min = 48.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(recipe.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(
                            I18nR.string.fit_recipe_per_serving,
                            energy(recipeSummary.perServingKcal),
                            recipeSummary.perServingProtein?.let { "%.0f".format(it) } ?: "—",
                            recipeSummary.perServingCarbs?.let { "%.0f".format(it) } ?: "—",
                            recipeSummary.perServingFat?.let { "%.0f".format(it) } ?: "—",
                            recipeSummary.servings, recipeSummary.ingredientCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val recipeRating = remember(recipe) { FitYazio.rating(recipe) }
                    if (recipeRating != null) {
                        val band = ratingBandLabel(recipeRating.band)
                        val ratingDescription = stringResource(
                            I18nR.string.fit_yazio_rating_description, recipeRating.score, band)
                        Text(
                            stringResource(I18nR.string.fit_yazio_rating_value, recipeRating.score, band),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.semantics { contentDescription = ratingDescription },
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isFavorite = recipe.id in recipeCollections.favoriteIds
                        val favoriteLabel = stringResource(
                            if (isFavorite) I18nR.string.fit_yazio_recipe_favorite_remove
                            else I18nR.string.fit_yazio_recipe_favorite_add, recipe.name)
                        TextButton(
                            onClick = {
                                updateRecipeCollections(recipeCollections.toggleFavorite(recipe.id))
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                                .semantics { contentDescription = favoriteLabel },
                        ) {
                            Text(
                                if (isFavorite) "★" else "☆",
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                        TextButton(
                            onClick = { recipeCollectionTarget = recipe.id },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(I18nR.string.fit_yazio_recipe_collections)) }
                    }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { showQuick = true }) { Text(stringResource(I18nR.string.fit_quick_add)) }
                TextButton(onClick = { showDescribe = true }) { Text(stringResource(I18nR.string.fit_describe_meal)) }
                TextButton(onClick = { viewModel.copyPreviousDay(viewDay, context) }) {
                    Text(stringResource(
                        if (viewDay == today) I18nR.string.fit_copy_yesterday
                        else I18nR.string.fit_copy_previous_day,
                    ))
                }
                TextButton(onClick = { showBackup = true }) { Text(stringResource(I18nR.string.preference_screen_backup)) }
                TextButton(onClick = { showCsv = true }) { Text(stringResource(I18nR.string.fit_csv_title)) }
                TextButton(onClick = { showInsights = !showInsights }) { Text(stringResource(I18nR.string.hc_more)) }
                TextButton(onClick = {
                    scope.launch {
                        try {
                            val text = viewModel.exportDiary(context, asCsv = true)
                            context.startActivity(android.content.Intent.createChooser(
                                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, text),
                                context.getString(I18nR.string.fit_export),
                            ))
                        } catch (e: CancellationException) { throw e }
                          catch (_: Exception) { onError() }
                    }
                }) { Text(stringResource(I18nR.string.fit_export)) }
            }
        }
        if (showInsights) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (viewDay != today) Text(stringResource(I18nR.string.fit_insights_today),
                    style = MaterialTheme.typography.bodySmall)
                if (week.isNotEmpty()) Text(stringResource(I18nR.string.fit_week_trend), style = MaterialTheme.typography.titleSmall)
                week.forEach { (day, kcal) -> Text("$day · ${energy(kcal)}", style = MaterialTheme.typography.bodySmall) }
                Text(stringResource(I18nR.string.fit_dozen_title, FitDozen.filled(dozen), FitDozen.items.size))
                Text(stringResource(I18nR.string.fit_dozen_summary), style = MaterialTheme.typography.bodySmall)
                FitDozen.items.forEach { item ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                        Text(dozenLabel(item.id) + " · " + "${dozen[item.id] ?: 0}/${item.target}")
                        val dozenName = dozenLabel(item.id)
                        val decreaseLabel = stringResource(I18nR.string.cfit_fit_dozen_decrease, dozenName)
                        val increaseLabel = stringResource(I18nR.string.cfit_fit_dozen_increase, dozenName)
                        TextButton(
                            enabled = viewDay == today,
                            onClick = { viewModel.bumpDozen(item.id, -1, context) },
                            modifier = Modifier.semantics { contentDescription = decreaseLabel },
                        ) { Text("−", modifier = Modifier.clearAndSetSemantics {}) }
                        TextButton(
                            enabled = viewDay == today,
                            onClick = { viewModel.bumpDozen(item.id, 1, context) },
                            modifier = Modifier.semantics { contentDescription = increaseLabel },
                        ) { Text("+", modifier = Modifier.clearAndSetSemantics {}) }
                    }
                }
                FitFastingCard(viewModel)
                FlowRow {
                    TextButton(onClick = { showBio = true }) { Text(stringResource(I18nR.string.fit_biometrics)) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    val detailedMeal = remember(detailId, dayMeals) { dayMeals.firstOrNull { it.id == detailId } }
    if (editPortion && detailedMeal != null) {
        FitEditPortionDialog(detailedMeal, onDismiss = { editPortion = false }, onSave = {
            viewModel.editMeal(it, context)
            editPortion = false
            detailId = null
        })
    } else if (showDayDetails || detailedMeal != null) {
        FitNutritionDetails(
            meal = detailedMeal,
            totals = detailedMeal?.let(FitNutritionFacts::known) ?: totals,
            coverage = coverage,
            entryCount = if (detailedMeal == null) dayMeals.size else 0,
            onEdit = detailedMeal?.let { { editPortion = true } },
            onDismiss = { detailId = null; showDayDetails = false },
        )
    }
    recipeEditor?.takeIf { key -> key.isBlank() || key == "seed" || recipes.any { it.id == key } }?.let { key ->
        FitRecipeBuilder(
            existing = recipes.firstOrNull { it.id == key },
            seed = if (key == "seed") foods else emptyList(),
            onDismiss = { recipeEditor = null },
            onSave = { viewModel.saveRecipe(it, context); recipeEditor = null },
        )
    }
    recipes.firstOrNull { it.id == recipeLog }?.let { recipe ->
        FitRecipeLogDialog(
            recipe = recipe, day = viewDay, onDismiss = { recipeLog = null },
            onEdit = { recipeEditor = recipe.id; recipeLog = null },
            onLog = { viewModel.addMeal(it, context); recipeLog = null },
            onLogLegacy = { viewModel.logLegacyRecipe(recipe, viewDay, context); recipeLog = null },
        )
    }
    if (showFood) {
        CatalogSearchDialog(
            initialQuery = pendingBarcode,
            remaining = remaining,
            supplements = false,
            initialCategory = addCategory,
            onDismiss = { showFood = false; pendingBarcode = "" },
            onSelect = {
                viewModel.logCatalogMeal(it.copy(day = viewDay), context)
                showFood = false
                pendingBarcode = ""
            },
        )
    }
    if (showSupplement) {
        CatalogSearchDialog(
            initialQuery = "",
            remaining = remaining,
            supplements = true,
            onDismiss = { showSupplement = false },
            onSelect = { viewModel.logCatalogMeal(it.copy(day = viewDay), context); showSupplement = false },
        )
    }
    if (showExercise) {
        val editedExercise = todayExercise.firstOrNull { it.id == exerciseEditing }
        if (exerciseEditing == null || editedExercise != null) ExerciseDialog(
            existing = editedExercise, day = viewDay,
            onDismiss = { showExercise = false },
            onSave = { viewModel.addExercise(it, context); showExercise = false },
        )
    }
    recipes.firstOrNull { it.id == recipeCollectionTarget }?.let { recipe ->
        FitRecipeCollectionDialog(
            recipe = recipe,
            state = recipeCollections,
            onChange = { updateRecipeCollections(it) },
            onDismiss = { recipeCollectionTarget = null },
        )
    }
    if (showPlanner) FitMealPlanner(repository, viewDay, foods, goals, { showPlanner = false }) { action ->
        action.added.firstOrNull()?.let { viewDay = it.day }
        showPlanner = false
        viewModel.showUndo(action)
    }
    if (showPersonalFoods) FitMyFoodsDialog(repository) { showPersonalFoods = false }
    if (showBackup) FitBackupDialog(
        repository = repository,
        onDismiss = { showBackup = false },
        onRestoreGoals = { viewModel.setGoals(it, context) },
        onRestoreHistory = { viewModel.restoreHistory(context, it) },
    )
    if (showPhotoMeal) FitPhotoMealDialog(
        day = viewDay,
        onDismiss = { showPhotoMeal = false },
        onLog = { viewModel.addMeal(it, context); showPhotoMeal = false },
    )
    if (showCsv) FitCsvDialog(repository = repository, onDismiss = { showCsv = false })
    if (showGoals) {
        GoalsDialog(
            goals = goals,
            weightKg = viewModel.weight.value,
            heightCm = viewModel.heightCm.value,
            onDismiss = { showGoals = false },
            onSave = { viewModel.setGoals(it, context); showGoals = false },
        )
    }
    if (showDescribe) {
        CatalogSearchDialog(
            initialQuery = "",
            remaining = remaining,
            supplements = false,
            describe = true,
            initialCategory = addCategory,
            onDismiss = { showDescribe = false },
            onSelect = { viewModel.logCatalogMeal(it.copy(day = viewDay), context); showDescribe = false },
        )
    }
    if (showQuick) {
        QuickAddDialog(
            useKj = useKj,
            initialCategory = quickCategory,
            onDismiss = { showQuick = false },
            onSave = { meal -> viewModel.addMeal(meal.copy(day = viewDay), context); showQuick = false },
        )
    }
    if (showBio) {
        val todayBio = bios.firstOrNull { it.day == today }
        BioDialog(
            initial = todayBio,
            onDismiss = { showBio = false },
            onSave = { viewModel.saveBio(it.copy(day = today), context); showBio = false },
        )
    }
}

@Composable
private fun DiaryHeader(title: String, action: String, onClick: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FilledTonalButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun DiaryRow(
    title: String,
    subtitle: String,
    trailing: String,
    onDelete: () -> Unit,
    favorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
    confirmDelete: Boolean = false,
) {
    var showDeleteConfirm by remember(title) { mutableStateOf(false) }
    val favoriteLabel = stringResource(I18nR.string.cfit_fit_favorite_for, title)
    val deleteLabel = stringResource(I18nR.string.cfit_fit_delete_for, title)
    val detailsLabel = stringResource(I18nR.string.cfit_fit_details_for, title)
    Surface(
        modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp)
                .then(if (onDetails != null) Modifier.clickable(
                    onClickLabel = detailsLabel,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = onDetails,
                ) else Modifier), verticalArrangement = Arrangement.Center) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (trailing.isNotBlank()) Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (onFavorite != null) {
                IconButton(onClick = onFavorite, modifier = Modifier.semantics {
                    contentDescription = favoriteLabel
                    selected = favorite
                }) {
                    Text(if (favorite) "★" else "☆",
                        color = if (favorite) telosAccentFor(3) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clearAndSetSemantics {})
                }
            }
            IconButton(onClick = { if (confirmDelete) showDeleteConfirm = true else onDelete() }) {
                Icon(painterResource(BaseR.drawable.delete_24px), deleteLabel)
            }
        }
    }
    if (showDeleteConfirm) {
        TelosDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
            title = { Text(stringResource(I18nR.string.cfit_fit_delete_entry_title, title)) },
            text = { Text(stringResource(I18nR.string.cfit_fit_delete_entry_body)) },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; onDelete() }) {
                    Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}

/** Whole fasting hours, never negative when the clock moved backwards. */
internal fun fitFastingElapsedHours(startMillis: Long, nowMillis: Long): Int =
    ((nowMillis - startMillis).coerceAtLeast(0L) / 3_600_000L).toInt()

@Composable
private fun dozenLabel(id: String): String = stringResource(
    when (id) {
        "beans" -> I18nR.string.fit_dozen_beans
        "berries" -> I18nR.string.fit_dozen_berries
        "fruits" -> I18nR.string.fit_dozen_fruits
        "cruciferous" -> I18nR.string.fit_dozen_cruciferous
        "greens" -> I18nR.string.fit_dozen_greens
        "vegetables" -> I18nR.string.fit_dozen_vegetables
        "flax" -> I18nR.string.fit_dozen_flax
        "nuts" -> I18nR.string.fit_dozen_nuts
        "spices" -> I18nR.string.fit_dozen_spices
        "grains" -> I18nR.string.fit_dozen_grains
        "beverages" -> I18nR.string.fit_dozen_beverages
        else -> I18nR.string.fit_dozen_exercise
    },
)

@Composable
internal fun mealTypeLabel(type: String): String {
    val res = when (type) {
        "breakfast" -> I18nR.string.fit_meal_breakfast
        "lunch" -> I18nR.string.fit_meal_lunch
        "dinner" -> I18nR.string.fit_meal_dinner
        "supplement" -> I18nR.string.fit_supplements
        else -> I18nR.string.fit_meal_snack
    }
    return stringResource(res)
}

@Composable
private fun MacroProgressRow(label: String, progress: FitFoodDiary.MacroProgress, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = color)
            Text(
                progress.consumed?.let { "%.1f g / %d g".format(it, progress.goal) } ?: "— / ${progress.goal} g",
                style = MaterialTheme.typography.bodySmall,
            )
            progress.remaining?.let { remaining ->
                Text(
                    if (remaining >= 0) stringResource(I18nR.string.fit_macro_remaining, "%.0f".format(remaining))
                    else stringResource(I18nR.string.fit_macro_over, "%.0f".format(-remaining)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (remaining >= 0) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                )
            }
            if (progress.entryCount > 0 && progress.reportedEntries < progress.entryCount) {
                Text(
                    stringResource(I18nR.string.fit_macro_partial, progress.reportedEntries, progress.entryCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val cd = stringResource(
            I18nR.string.fit_macro_progress_cd, label,
            progress.consumed?.let { "%.0f".format(it) } ?: "—", progress.goal,
        )
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = cd },
            color = color,
        )
    }
}

@Composable
internal fun FitCalorieUncertainty(reported: Int, entries: Int) {
    Column {
        Text(stringResource(I18nR.string.fit_facts_known), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(I18nR.string.fit_reported_entries, reported, entries), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ExerciseDialog(existing: LoggedExercise?, day: String, onDismiss: () -> Unit, onSave: (LoggedExercise) -> Unit) {
    var kind by rememberSaveable(existing?.id) { mutableStateOf(existing?.kind ?: "walk") }
    var minutesText by rememberSaveable(existing?.id) { mutableStateOf((existing?.minutes ?: 30).toString()) }
    val minutes = minutesText.toIntOrNull()?.takeIf { it in 1..600 } ?: 30
    val minutesValid = minutesText.toIntOrNull()?.let { it in 1..600 } == true
    val kcal = FitDiary.exercisePresetKcal(kind, minutes)
    val kindLabel = exerciseLabel(kind)
    TelosDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_add_exercise)) } },
        text = {
            Column {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("walk", "run", "cycle", "weights", "yoga", "swim"), key = { it }) { id ->
                        TelosTechPill(
                            text = exerciseLabel(id),
                            isSelected = kind == id,
                            onClick = { kind = id },
                            accentColor = telosAccentFor(3),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text(stringResource(I18nR.string.fit_exercise_minutes)) },
                    singleLine = true, isError = !minutesValid,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${kcal} kcal", modifier = Modifier.padding(top = 8.dp), color = telosAccentFor(3))
            }
        },
        confirmButton = {
            TextButton(enabled = minutesValid, onClick = {
                val exercise = existing ?: LoggedExercise(
                    name = kindLabel, minutes = minutes, kcal = kcal, day = day, kind = kind,
                    endedAt = if (day == FitDiary.today()) System.currentTimeMillis() else null,
                )
                onSave(exercise.copy(name = kindLabel, minutes = minutes, kcal = kcal, kind = kind))
            }) {
                Text(stringResource(if (existing == null) I18nR.string.fit_add_exercise else I18nR.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun exerciseLabel(kind: String): String = stringResource(
    when (kind) {
        "run" -> I18nR.string.fit_exercise_run
        "cycle" -> I18nR.string.fit_exercise_cycle
        "weights" -> I18nR.string.fit_exercise_weights
        "yoga" -> I18nR.string.fit_exercise_yoga
        "swim" -> I18nR.string.fit_exercise_swim
        else -> I18nR.string.fit_exercise_walk
    },
)

@Composable
private fun GoalsDialog(goals: FitGoals, weightKg: Float?, heightCm: Float?, onDismiss: () -> Unit, onSave: (FitGoals) -> Unit) {
    var cal by rememberSaveable { mutableStateOf(goals.calories.toString()) }
    var protein by rememberSaveable { mutableStateOf(goals.protein.toString()) }
    var carbs by rememberSaveable { mutableStateOf(goals.carbs.toString()) }
    var fat by rememberSaveable { mutableStateOf(goals.fat.toString()) }
    var water by rememberSaveable { mutableStateOf(goals.waterMl.toString()) }
    fun valid(text: String, range: IntRange) = text.toIntOrNull()?.let { it in range } == true
    val allValid = valid(cal, 800..6000) && valid(protein, 20..400) && valid(carbs, 40..600) &&
        valid(fat, 20..200) && valid(water, 500..6000)
    TelosDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_goals)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GoalField(cal, { cal = it }, I18nR.string.fit_goal_calories, valid(cal, 800..6000))
                GoalField(protein, { protein = it }, I18nR.string.fit_goal_protein, valid(protein, 20..400))
                GoalField(carbs, { carbs = it }, I18nR.string.fit_goal_carbs, valid(carbs, 40..600))
                GoalField(fat, { fat = it }, I18nR.string.fit_goal_fat, valid(fat, 20..200))
                GoalField(water, { water = it }, I18nR.string.fit_water_goal, valid(water, 500..6000))
                if (!allValid) Text(stringResource(I18nR.string.fit_check_values),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (weightKg != null && heightCm != null) TextButton(onClick = { cal = FitEnergy.suggestedKcal(weightKg, heightCm, goals.age, goals.female, goals.activity).toString() }) {
                    Text(stringResource(I18nR.string.fit_suggest_calories))
                }
                Text(stringResource(I18nR.string.fit_yazio_goal_presets),
                    style = MaterialTheme.typography.titleSmall)
                val tdee = if (weightKg != null && heightCm != null) {
                    FitEnergy.suggestedKcal(weightKg, heightCm, goals.age, goals.female, goals.activity)
                } else null
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FitYazio.GoalPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val presetGoals = FitYazio.presetGoals(
                                    tdee ?: goals.calories, preset, weightKg)
                                cal = presetGoals.calories.toString()
                                protein = presetGoals.protein.toString()
                                carbs = presetGoals.carbs.toString()
                                fat = presetGoals.fat.toString()
                            },
                            label = {
                                Text(stringResource(when (preset) {
                                    FitYazio.GoalPreset.Lose -> I18nR.string.fit_yazio_preset_lose
                                    FitYazio.GoalPreset.Maintain -> I18nR.string.fit_yazio_preset_maintain
                                    FitYazio.GoalPreset.Gain -> I18nR.string.fit_yazio_preset_gain
                                }))
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Text(
                    if (tdee != null) stringResource(I18nR.string.fit_yazio_preset_note_tdee, tdee)
                    else stringResource(I18nR.string.fit_yazio_preset_note_goal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = allValid, onClick = {
                onSave(goals.copy(
                    calories = cal.toInt(), protein = protein.toInt(), carbs = carbs.toInt(),
                    fat = fat.toInt(), waterMl = water.toInt(),
                ))
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun GoalField(value: String, onValue: (String) -> Unit, label: Int, valid: Boolean) {
    OutlinedTextField(value, { onValue(it.filter { ch -> ch.isDigit() }.take(6)) },
        label = { Text(stringResource(label)) }, singleLine = true, isError = !valid)
}

@Composable
internal fun nutrientLabel(id: String): String = stringResource(
    when (id) {
        "va" -> I18nR.string.fit_nutrient_va
        "vc" -> I18nR.string.fit_nutrient_vc
        "vd" -> I18nR.string.fit_nutrient_vd
        "ve" -> I18nR.string.fit_nutrient_ve
        "vk" -> I18nR.string.fit_nutrient_vk
        "b1" -> I18nR.string.fit_nutrient_b1
        "b2" -> I18nR.string.fit_nutrient_b2
        "b6" -> I18nR.string.fit_nutrient_b6
        "b9" -> I18nR.string.fit_nutrient_b9
        "b12" -> I18nR.string.fit_nutrient_b12
        "ca" -> I18nR.string.fit_nutrient_ca
        "fe" -> I18nR.string.fit_nutrient_fe
        "mg" -> I18nR.string.fit_nutrient_mg
        "k" -> I18nR.string.fit_nutrient_k
        "zn" -> I18nR.string.fit_nutrient_zn
        "p" -> I18nR.string.fit_nutrient_p
        "na" -> I18nR.string.fit_nutrient_na
        else -> I18nR.string.fit_nutrient_chol
    },
)

@Composable
private fun BioDialog(initial: BioEntry?, onDismiss: () -> Unit, onSave: (BioEntry) -> Unit) {
    var glucose by rememberSaveable { mutableStateOf(initial?.glucose?.toString().orEmpty()) }
    var sys by rememberSaveable { mutableStateOf(initial?.systolic?.toString().orEmpty()) }
    var dia by rememberSaveable { mutableStateOf(initial?.diastolic?.toString().orEmpty()) }
    var ket by rememberSaveable { mutableStateOf(initial?.ketones?.toString().orEmpty()) }
    var bf by rememberSaveable { mutableStateOf(initial?.bodyFat?.toString().orEmpty()) }
    var note by rememberSaveable { mutableStateOf(initial?.note.orEmpty()) }
    fun decimal(text: String): Float? =
        text.trim().takeIf { it.matches(Regex("[0-9]+(?:[.,][0-9]+)?")) }
            ?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() }
    fun validDecimal(text: String, max: Float) = text.isBlank() || decimal(text)?.let { it > 0f && it <= max } == true
    val sysValue = sys.toIntOrNull()
    val diaValue = dia.toIntOrNull()
    val allValid = validDecimal(glucose, 2000f) && validDecimal(ket, 30f) && validDecimal(bf, 100f) &&
        (sys.isBlank() || sysValue?.let { it in 40..300 } == true) &&
        (dia.isBlank() || diaValue?.let { it in 20..200 } == true) &&
        (sysValue == null || diaValue == null || diaValue < sysValue)
    TelosDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_biometrics)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(glucose, { glucose = it.take(10) }, label = { Text(stringResource(I18nR.string.fit_glucose)) },
                    singleLine = true, isError = !validDecimal(glucose, 2000f))
                OutlinedTextField(sys, { sys = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text(stringResource(I18nR.string.fit_bp_sys)) },
                    singleLine = true, isError = sys.isNotBlank() && sysValue?.let { it in 40..300 } != true)
                OutlinedTextField(dia, { dia = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text(stringResource(I18nR.string.fit_bp_dia)) },
                    singleLine = true, isError = dia.isNotBlank() &&
                        (diaValue?.let { it in 20..200 } != true || (sysValue != null && diaValue != null && diaValue >= sysValue)))
                OutlinedTextField(ket, { ket = it.take(10) }, label = { Text(stringResource(I18nR.string.fit_ketones)) },
                    singleLine = true, isError = !validDecimal(ket, 30f))
                OutlinedTextField(bf, { bf = it.take(10) }, label = { Text(stringResource(I18nR.string.fit_body_fat)) },
                    singleLine = true, isError = !validDecimal(bf, 100f))
                OutlinedTextField(note, { note = it.take(500) }, label = { Text(stringResource(I18nR.string.fit_bio_note)) })
                if (!allValid) Text(stringResource(I18nR.string.fit_check_values),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = allValid, onClick = {
                onSave(
                    BioEntry(
                        day = FitDiary.today(),
                        glucose = decimal(glucose),
                        systolic = sysValue,
                        diastolic = diaValue,
                        ketones = decimal(ket),
                        bodyFat = decimal(bf),
                        note = note.trim(),
                    ),
                )
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun QuickAddDialog(
    useKj: Boolean,
    initialCategory: String,
    onDismiss: () -> Unit,
    onSave: (LoggedMeal) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var kcalText by rememberSaveable { mutableStateOf("") }
    var proteinText by rememberSaveable { mutableStateOf("") }
    var carbsText by rememberSaveable { mutableStateOf("") }
    var fatText by rememberSaveable { mutableStateOf("") }
    var fiberText by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable(initialCategory) {
        mutableStateOf(FitFoodDiary.normalizeCategory(initialCategory))
    }
    val defaultName = stringResource(I18nR.string.fit_quick_add)
    val raw = kcalText.toIntOrNull()
    val kcalValid = kcalText.isEmpty() || (raw != null && raw in 0..(if (useKj) 80_000 else 20_000))
    // Blank macro = unknown (absent from facts); an explicit 0 is reported.
    fun macro(text: String): Float? =
        text.trim().takeIf { it.isNotEmpty() }
            ?.takeIf { it.matches(Regex("[0-9]+(?:[.,][0-9]+)?")) }
            ?.replace(',', '.')?.toFloatOrNull()
            ?.takeIf { it.isFinite() && it in 0f..2_000f }
    fun macroValid(text: String) = text.isBlank() || macro(text) != null
    val macrosValid = listOf(proteinText, carbsText, fatText, fiberText).all(::macroValid)
    val kcal = raw?.let { if (useKj) kotlin.math.round(it / 4.184f).toInt() else it } ?: 0
    val hasInput = kcal > 0 || listOf(proteinText, carbsText, fatText, fiberText).any { it.isNotBlank() }
    val canSave = kcalValid && macrosValid && hasInput
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_quick_add)) } },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FitFoodDiary.categories.forEach { type ->
                        FilterChip(
                            selected = category == type,
                            onClick = { category = type },
                            label = { Text(mealTypeLabel(type)) },
                        )
                    }
                }
                OutlinedTextField(name, { name = it.take(120) }, label = { Text(stringResource(I18nR.string.fit_food_search_hint)) }, singleLine = true)
                OutlinedTextField(
                    kcalText,
                    { kcalText = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text(FitEnergy.unitLabel(useKj)) },
                    singleLine = true, isError = !kcalValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text(
                    stringResource(I18nR.string.fit_quick_add_macros_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(proteinText, { v: String -> proteinText = v }, I18nR.string.fit_protein),
                        Triple(carbsText, { v: String -> carbsText = v }, I18nR.string.fit_carbs),
                        Triple(fatText, { v: String -> fatText = v }, I18nR.string.fit_fat),
                        Triple(fiberText, { v: String -> fiberText = v }, I18nR.string.fit_fiber),
                    ).forEach { (value, onValue, label) ->
                        OutlinedTextField(
                            value = value,
                            onValueChange = { onValue(it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(8)) },
                            label = { Text(stringResource(label) + " (g)") },
                            singleLine = true, isError = !macroValid(value),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                }
                if (!kcalValid || !macrosValid) Text(
                    stringResource(I18nR.string.fit_check_values),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = {
                FitFoodDiary.quickAddMeal(
                    name = name.ifBlank { defaultName },
                    kcal = kcal,
                    protein = macro(proteinText), carbs = macro(carbsText),
                    fat = macro(fatText), fiber = macro(fiberText),
                    category = category,
                )?.let(onSave)
            }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}
