package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun FitNutritionPane(
    viewModel: FitViewModel,
    barcode: String,
    neonCyan: Color,
    neonGreen: Color,
    neonOrange: Color,
) {
    val context = LocalContext.current
    val meals by viewModel.loggedMeals.collectAsStateWithLifecycle()
    val library by remember(context) { FitDiary.libraryChanges(context.applicationContext) }
        .collectAsState(initial = emptyList())
    val exercises by viewModel.exercises.collectAsStateWithLifecycle()
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val today by remember(context) { FitDiary.dayChanges(context.applicationContext) }
        .collectAsState(initial = FitDiary.today())
    var viewDay by remember { mutableStateOf(today) }
    var lastToday by remember { mutableStateOf(today) }
    LaunchedEffect(today) {
        viewDay = fitDayAfterDateChange(viewDay, lastToday, today)
        lastToday = today
    }
    val foods = meals.filter { it.day == viewDay && !it.isSupplement }
    val supplements = meals.filter { it.day == viewDay && it.isSupplement }
    val todayExercise = exercises.filter { it.day == viewDay }
    val foodKcal = foods.sumOf { it.calories }
    val burned = todayExercise.sumOf { it.kcal }
    val remaining = goals.calories - foodKcal + burned
    var showFood by remember(barcode) { mutableStateOf(barcode.isNotBlank()) }
    var showSupplement by remember { mutableStateOf(false) }
    var showExercise by remember { mutableStateOf(false) }
    var showGoals by remember { mutableStateOf(false) }
    var showBio by remember { mutableStateOf(false) }
    var showQuick by remember { mutableStateOf(false) }
    var showDescribe by remember { mutableStateOf(false) }
    var showFastWarn by remember { mutableStateOf(false) }
    var recipeName by remember { mutableStateOf("") }
    val useKj = goals.useKj
    fun energy(kcal: Int) = "${FitEnergy.toDisplay(kcal, useKj)} ${FitEnergy.unitLabel(useKj)}"
    val loggedDays = remember(meals) { meals.map { it.day }.toSet() }
    val streak = remember(loggedDays, today) { FitEnergy.streak(loggedDays, today) }
    val fastingStart by viewModel.fastingStart.collectAsStateWithLifecycle()
    val dozen by viewModel.dozen.collectAsStateWithLifecycle()
    val bios by viewModel.bios.collectAsStateWithLifecycle()
    val micros = remember(foods, supplements) {
        (foods + supplements).fold(NutrientAmounts()) { acc, m -> acc + m.micros }
    }
    val week = remember(meals) {
        meals.filter { !it.isSupplement }.groupBy { it.day }.mapValues { e -> e.value.sumOf { it.calories } }
            .toList().sortedByDescending { it.first }.take(7)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = neonCyan),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(I18nR.string.fit_nutrition_hud), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { showGoals = true }) { Text(stringResource(I18nR.string.fit_goals)) }
                    }
                    val tdee = FitDiary.adaptiveExpenditure(
                        meals.filter { !it.isSupplement }.groupBy { it.day }.mapValues { e -> e.value.sumOf { it.calories } },
                        FitDiary.loadWeightLog(context),
                    )
                    Text("${energy(foodKcal)} / ${energy(goals.calories)} · TDEE ${energy(tdee)}", style = MaterialTheme.typography.bodySmall, color = neonCyan)
                    if (streak > 0) Text(stringResource(I18nR.string.fit_streak, streak), fontSize = 12.sp, color = neonGreen)
                    Text(
                        stringResource(I18nR.string.fit_net_calories, remaining, burned),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MacroBadge(stringResource(I18nR.string.fit_protein), "${foods.sumOf { it.protein.toDouble() }.toInt()} / ${goals.protein}g", neonGreen)
                        MacroBadge(stringResource(I18nR.string.fit_carbs), "${foods.sumOf { it.carbs.toDouble() }.toInt()} / ${goals.carbs}g", neonCyan)
                        MacroBadge(stringResource(I18nR.string.fit_fat), "${foods.sumOf { it.fat.toDouble() }.toInt()} / ${goals.fat}g", neonOrange)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${stringResource(I18nR.string.fit_fiber)} ${foods.sumOf { it.fiber.toDouble() }.toInt()}g · " +
                            "${stringResource(I18nR.string.fit_sugars)} ${foods.sumOf { it.sugars.toDouble() }.toInt()}g · " +
                            "${stringResource(I18nR.string.fit_salt)} ${"%.1f".format(foods.sumOf { it.salt.toDouble() })}g",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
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
                        accentColor = TelosCyber.NeonCyan,
                    )
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { viewModel.copyYesterday(context) }) { Text(stringResource(I18nR.string.fit_copy_yesterday)) }
                FilledTonalButton(onClick = { showQuick = true }) { Text(stringResource(I18nR.string.fit_quick_add)) }
                FilledTonalButton(onClick = { showDescribe = true }) { Text(stringResource(I18nR.string.fit_describe_meal)) }
                FilledTonalButton(onClick = {
                    if (fastingStart == 0L) showFastWarn = true else viewModel.toggleFasting(context)
                }) {
                    Text(
                        if (fastingStart == 0L) stringResource(I18nR.string.fit_fast_start)
                        else stringResource(I18nR.string.fit_fast_elapsed, ((System.currentTimeMillis() - fastingStart) / 3600000L).toInt()),
                    )
                }
                FilledTonalButton(onClick = { showBio = true }) { Text(stringResource(I18nR.string.fit_biometrics)) }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = neonGreen),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(I18nR.string.fit_micronutrients), fontWeight = FontWeight.Bold)
                    NutrientTargets.adult.forEach { target ->
                        val value = NutrientTargets.amount(micros, target.id)
                        val pct = if (target.rda <= 0f) 0f else (value / target.rda).coerceIn(0f, 1.5f)
                        val label = nutrientLabel(target.id)
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, fontSize = 12.sp)
                                Text("${"%.1f".format(value)} / ${target.rda.toInt()} ${target.unit}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(
                                progress = pct.coerceAtMost(1f),
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = when {
                                    target.cap && pct > 1f -> MaterialTheme.colorScheme.error
                                    pct >= 1f -> neonGreen
                                    pct >= 0.5f -> neonCyan
                                    else -> neonOrange
                                },
                            )
                        }
                    }
                }
            }
        }
        if (week.isNotEmpty()) {
            item {
                Text(stringResource(I18nR.string.fit_week_trend), fontWeight = FontWeight.Bold)
                week.forEach { (day, kcal) ->
                    Text("$day  $kcal kcal", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = neonGreen),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(I18nR.string.fit_dozen_title, FitDozen.filled(dozen), FitDozen.items.size),
                        fontWeight = FontWeight.Bold,
                    )
                    Text(stringResource(I18nR.string.fit_dozen_summary), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FitDozen.items.forEach { item ->
                        val count = dozen[item.id] ?: 0
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(dozenLabel(item.id), fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { viewModel.bumpDozen(item.id, -1, context) }) { Text("−") }
                                Text("$count/${item.target}", fontWeight = FontWeight.Bold)
                                TextButton(onClick = { viewModel.bumpDozen(item.id, 1, context) }) { Text("+") }
                            }
                        }
                    }
                }
            }
        }
        item {
            val shortcuts = FitDiary.savedMealShortcuts(meals, library)
            if (shortcuts.isNotEmpty()) {
                Text(stringResource(I18nR.string.fit_saved_meals), fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shortcuts, key = { it.id }) { meal ->
                        TelosTechPill(
                            text = meal.name.take(18),
                            isSelected = false,
                            onClick = { viewModel.addMeal(meal.copy(id = java.util.UUID.randomUUID().toString(), day = viewDay), context) },
                            accentColor = TelosCyber.NeonGreen,
                        )
                    }
                }
            }
        }
        item {
            val share = foods.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.calories } }
            DiaryHeader(
                "${stringResource(I18nR.string.fit_meals)}  ${energy(foods.sumOf { it.calories })}",
                stringResource(I18nR.string.fit_add_food),
            ) { showFood = true }
            Text(
                "${mealTypeLabel("breakfast")} ${energy(share["breakfast"] ?: 0)}/${energy(goals.calories * goals.breakfastShare / 100)} · " +
                    "${mealTypeLabel("lunch")} ${energy(share["lunch"] ?: 0)}/${energy(goals.calories * goals.lunchShare / 100)}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(foods, key = { it.id }) { meal ->
            DiaryRow(
                title = meal.name,
                subtitle = "${mealTypeLabel(meal.category)} • ${meal.grams} g • P ${meal.protein.toInt()} C ${meal.carbs.toInt()} F ${meal.fat.toInt()}",
                trailing = "${meal.calories} kcal",
                accent = neonCyan,
                onDelete = { viewModel.removeMeal(meal.id, context) },
                onFavorite = { viewModel.toggleFavorite(meal.name, context) },
            )
        }
        item {
            DiaryHeader(stringResource(I18nR.string.fit_supplements), stringResource(I18nR.string.fit_add_supplement)) { showSupplement = true }
        }
        items(supplements, key = { it.id }) { item ->
            DiaryRow(
                title = item.name,
                subtitle = item.dose.ifBlank { "${item.grams} g" },
                trailing = if (item.calories > 0) "${item.calories} kcal" else item.dose,
                accent = neonGreen,
                onDelete = { viewModel.removeMeal(item.id, context) },
            )
        }
        item {
            DiaryHeader(stringResource(I18nR.string.fit_exercise), stringResource(I18nR.string.fit_add_exercise)) { showExercise = true }
        }
        items(todayExercise, key = { it.id }) { item ->
            DiaryRow(
                title = item.name,
                subtitle = "${item.minutes} min",
                trailing = "${item.kcal} kcal",
                accent = neonOrange,
                onDelete = { viewModel.removeExercise(item.id, context) },
            )
        }
        item {
            Text(stringResource(I18nR.string.fit_recipes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = recipeName,
                    onValueChange = { recipeName = it },
                    label = { Text(stringResource(I18nR.string.fit_recipe_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = {
                        viewModel.saveRecipe(recipeName, context)
                        recipeName = ""
                    }) { Text(stringResource(I18nR.string.fit_save_recipe)) }
                    FilledTonalButton(onClick = {
                        val text = viewModel.exportDiary(asCsv = true)
                        context.startActivity(
                            android.content.Intent.createChooser(
                                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv").putExtra(android.content.Intent.EXTRA_TEXT, text),
                                context.getString(I18nR.string.fit_export),
                            ),
                        )
                    }) { Text(stringResource(I18nR.string.fit_export)) }
                }
            }
        }
        items(recipes, key = { it.id }) { recipe ->
            Surface(
                modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = MaterialTheme.colorScheme.outlineVariant)
                    .clickable { viewModel.applyRecipe(recipe, context, day = viewDay) },
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(recipe.name, modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Bold)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (showFood) {
        CatalogSearchDialog(
            initialQuery = barcode,
            remaining = remaining,
            supplements = false,
            onDismiss = { showFood = false },
            onSelect = { viewModel.addMeal(it.copy(day = viewDay), context); showFood = false },
        )
    }
    if (showSupplement) {
        CatalogSearchDialog(
            initialQuery = "",
            remaining = remaining,
            supplements = true,
            onDismiss = { showSupplement = false },
            onSelect = { viewModel.addMeal(it.copy(day = viewDay, isSupplement = true, category = "supplement"), context); showSupplement = false },
        )
    }
    if (showExercise) {
        ExerciseDialog(
            onDismiss = { showExercise = false },
            onSave = { viewModel.addExercise(it.copy(day = viewDay), context); showExercise = false },
        )
    }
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
        DescribeMealDialog(
            remaining = remaining,
            onDismiss = { showDescribe = false },
            onSave = { viewModel.addMeal(it.copy(day = viewDay), context); showDescribe = false },
        )
    }
    if (showQuick) {
        QuickAddDialog(
            useKj = useKj,
            onDismiss = { showQuick = false },
            onSave = { meal -> viewModel.addMeal(meal.copy(day = viewDay), context); showQuick = false },
        )
    }
    if (showFastWarn) {
        AlertDialog(
            onDismissRequest = { showFastWarn = false },
            containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
            title = { Text(stringResource(I18nR.string.fit_fast_warning_title)) },
            text = { Text(stringResource(I18nR.string.fit_fast_warning_body)) },
            confirmButton = {
                TextButton(onClick = { showFastWarn = false; viewModel.toggleFasting(context) }) {
                    Text(stringResource(I18nR.string.fit_fast_start))
                }
            },
            dismissButton = {
                TextButton(onClick = { showFastWarn = false }) { Text(stringResource(I18nR.string.fit_fast_not_for_me)) }
            },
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
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FilledTonalButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun DiaryRow(title: String, subtitle: String, trailing: String, accent: Color, onDelete: () -> Unit, onFavorite: (() -> Unit)? = null) {
    Surface(
        modifier = Modifier.fillMaxWidth().telosTechCard(borderColor = MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(trailing, fontWeight = FontWeight.Bold, color = accent)
            if (onFavorite != null) {
                IconButton(onClick = onFavorite) {
                    Text("★", color = TelosCyber.NeonOrange)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(painterResource(BaseR.drawable.delete_24px), stringResource(I18nR.string.fit_remove_food))
            }
        }
    }
}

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
private fun MacroBadge(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogSearchDialog(
    initialQuery: String,
    remaining: Int,
    supplements: Boolean,
    onDismiss: () -> Unit,
    onSelect: (LoggedMeal) -> Unit,
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<FoodProduct>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var mealType by remember { mutableStateOf(if (supplements) "supplement" else "snack") }
    var gramsText by remember { mutableStateOf(if (supplements) "1" else "100") }
    val grams = gramsText.toIntOrNull()?.coerceIn(1, 5000) ?: if (supplements) 1 else 100
    val context = LocalContext.current

    LaunchedEffect(query, supplements) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        delay(350)
        val catalog = OpenFoodFactsApi.search(trimmed, supplements = supplements)
        val library = FitDiary.loadLibrary(context).filter {
            it.name.contains(trimmed, ignoreCase = true) && it.isSupplement == supplements
        }
        results = (library.map {
            FoodProduct(
                code = "lib:${it.id}",
                product_name = it.name,
                nutriments = Nutriments(
                    energyKcal100g = it.calories * 100f / it.grams.coerceAtLeast(1),
                    proteins100g = it.protein * 100f / it.grams.coerceAtLeast(1),
                    carbohydrates100g = it.carbs * 100f / it.grams.coerceAtLeast(1),
                    fat100g = it.fat * 100f / it.grams.coerceAtLeast(1),
                ),
            )
        } + catalog).distinctBy { it.displayName().lowercase() }
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = {
            TelosCyberHeading {
                Text(stringResource(if (supplements) I18nR.string.fit_search_supplement else I18nR.string.fit_food_search_title))
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(if (supplements) I18nR.string.fit_search_supplement else I18nR.string.fit_food_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!supplements) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("breakfast", "lunch", "dinner", "snack"), key = { it }) { type ->
                            TelosTechPill(
                                text = mealTypeLabel(type),
                                isSelected = mealType == type,
                                onClick = { mealType = type },
                                accentColor = TelosCyber.NeonCyan,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = gramsText,
                    onValueChange = { gramsText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text(stringResource(if (supplements) I18nR.string.fit_dose else I18nR.string.fit_serving_grams)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                if (isLoading) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(32.dp))
                    }
                } else {
                    // INVARIANT: the inner results list stays height-bounded inside the scrolling form.
                    LazyColumn(Modifier.fillMaxWidth().height(200.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(results, key = { it.code ?: it.displayName() }) { product ->
                            val name = product.displayName().ifBlank { stringResource(I18nR.string.fit_unknown_food) }
                            val n = product.nutriments
                            val scale = grams / 100f
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val meal = LoggedMeal(
                                            name = listOfNotNull(name, product.brands?.takeIf { it.isNotBlank() }).joinToString(" · "),
                                            calories = ((n?.energyKcal100g ?: 0f) * scale).toInt(),
                                            protein = (n?.proteins100g ?: 0f) * scale,
                                            carbs = (n?.carbohydrates100g ?: 0f) * scale,
                                            fat = (n?.fat100g ?: 0f) * scale,
                                            category = mealType,
                                            grams = grams,
                                            fiber = (n?.fiber100g ?: 0f) * scale,
                                            sugars = (n?.sugars100g ?: 0f) * scale,
                                            salt = (n?.salt100g ?: 0f) * scale,
                                            isSupplement = supplements,
                                            dose = if (supplements) "$grams" else "",
                                            micros = NutrientAmounts.fromOff(n, grams),
                                        )
                                    FitDiary.saveLibrary(context, FitDiary.loadLibrary(context) + meal)
                                    onSelect(meal)
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    product.brands?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        stringResource(
                                            I18nR.string.fit_what_if,
                                            remaining - ((n?.energyKcal100g ?: 0f) * scale).toInt(),
                                        ) + " · ${(n?.energyKcal100g ?: 0f).toInt()} kcal/100g",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val name = query.trim().ifBlank { return@TextButton }
                onSelect(
                    LoggedMeal(
                        name = name,
                        calories = 0,
                        protein = 0f,
                        carbs = 0f,
                        fat = 0f,
                        category = mealType,
                        grams = grams,
                        isSupplement = supplements,
                        dose = if (supplements) "$grams" else "",
                    ),
                )
            }) { Text(stringResource(if (supplements) I18nR.string.fit_custom_supplement else I18nR.string.fit_custom_food)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun ExerciseDialog(onDismiss: () -> Unit, onSave: (LoggedExercise) -> Unit) {
    var kind by remember { mutableStateOf("walk") }
    var minutesText by remember { mutableStateOf("30") }
    val minutes = minutesText.toIntOrNull()?.coerceIn(1, 600) ?: 30
    val kcal = FitDiary.exercisePresetKcal(kind, minutes)
    val kindLabel = exerciseLabel(kind)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_add_exercise)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("walk", "run", "cycle", "weights", "yoga", "swim"), key = { it }) { id ->
                        TelosTechPill(
                            text = exerciseLabel(id),
                            isSelected = kind == id,
                            onClick = { kind = id },
                            accentColor = TelosCyber.NeonOrange,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text(stringResource(I18nR.string.fit_exercise_minutes)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${kcal} kcal", modifier = Modifier.padding(top = 8.dp), color = TelosCyber.NeonOrange)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(LoggedExercise(name = kindLabel, minutes = minutes, kcal = kcal)) }) {
                Text(stringResource(I18nR.string.fit_add_exercise))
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
    var cal by remember { mutableStateOf(goals.calories.toString()) }
    var p by remember { mutableStateOf(goals.protein.toString()) }
    var c by remember { mutableStateOf(goals.carbs.toString()) }
    var f by remember { mutableStateOf(goals.fat.toString()) }
    var w by remember { mutableStateOf(goals.waterMl.toString()) }
    fun num(s: String, d: Int) = s.toIntOrNull() ?: d
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_goals)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(cal, { cal = it.filter { ch -> ch.isDigit() } }, label = { Text(stringResource(I18nR.string.fit_goal_calories)) }, singleLine = true)
                OutlinedTextField(p, { p = it.filter { ch -> ch.isDigit() } }, label = { Text(stringResource(I18nR.string.fit_goal_protein)) }, singleLine = true)
                OutlinedTextField(c, { c = it.filter { ch -> ch.isDigit() } }, label = { Text(stringResource(I18nR.string.fit_goal_carbs)) }, singleLine = true)
                OutlinedTextField(f, { f = it.filter { ch -> ch.isDigit() } }, label = { Text(stringResource(I18nR.string.fit_goal_fat)) }, singleLine = true)
                OutlinedTextField(w, { w = it.filter { ch -> ch.isDigit() } }, label = { Text(stringResource(I18nR.string.fit_water_goal)) }, singleLine = true)
                if (weightKg != null && heightCm != null) TextButton(onClick = { cal = FitEnergy.suggestedKcal(weightKg, heightCm, goals.age, goals.female, goals.activity).toString() }) {
                    Text(stringResource(I18nR.string.fit_suggest_calories))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(goals.copy(calories = num(cal, 2200), protein = num(p, 120), carbs = num(c, 220), fat = num(f, 70), waterMl = num(w, 2500)))
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun nutrientLabel(id: String): String = stringResource(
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
    val badGlucose = glucose.isNotBlank() && fitMeasurement(glucose) == null
    val badSys = sys.isNotBlank() && fitWholeMeasurement(sys) == null
    val badDia = dia.isNotBlank() && fitWholeMeasurement(dia) == null
    val badKet = ket.isNotBlank() && fitMeasurement(ket) == null
    val badBf = bf.isNotBlank() && fitMeasurement(bf) == null
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_biometrics)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(glucose, { glucose = it }, label = { Text(stringResource(I18nR.string.fit_glucose)) }, singleLine = true,
                    isError = badGlucose, supportingText = if (badGlucose) ({ Text(stringResource(I18nR.string.nwg_err_invalid_value, glucose)) }) else null)
                OutlinedTextField(sys, { sys = it }, label = { Text(stringResource(I18nR.string.fit_bp_sys)) }, singleLine = true,
                    isError = badSys, supportingText = if (badSys) ({ Text(stringResource(I18nR.string.nwg_err_invalid_value, sys)) }) else null)
                OutlinedTextField(dia, { dia = it }, label = { Text(stringResource(I18nR.string.fit_bp_dia)) }, singleLine = true,
                    isError = badDia, supportingText = if (badDia) ({ Text(stringResource(I18nR.string.nwg_err_invalid_value, dia)) }) else null)
                OutlinedTextField(ket, { ket = it }, label = { Text(stringResource(I18nR.string.fit_ketones)) }, singleLine = true,
                    isError = badKet, supportingText = if (badKet) ({ Text(stringResource(I18nR.string.nwg_err_invalid_value, ket)) }) else null)
                OutlinedTextField(bf, { bf = it }, label = { Text(stringResource(I18nR.string.fit_body_fat)) }, singleLine = true,
                    isError = badBf, supportingText = if (badBf) ({ Text(stringResource(I18nR.string.nwg_err_invalid_value, bf)) }) else null)
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(I18nR.string.fit_bio_note)) })
            }
        },
        confirmButton = {
            TextButton(enabled = !(badGlucose || badSys || badDia || badKet || badBf), onClick = {
                onSave(
                    BioEntry(
                        day = FitDiary.today(),
                        glucose = fitMeasurement(glucose),
                        systolic = fitWholeMeasurement(sys),
                        diastolic = fitWholeMeasurement(dia),
                        ketones = fitMeasurement(ket),
                        bodyFat = fitMeasurement(bf),
                        note = note.trim(),
                    ),
                )
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun QuickAddDialog(useKj: Boolean, onDismiss: () -> Unit, onSave: (LoggedMeal) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kcalText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_quick_add)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(I18nR.string.fit_food_search_hint)) }, singleLine = true)
                OutlinedTextField(
                    kcalText,
                    { kcalText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(FitEnergy.unitLabel(useKj)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val raw = kcalText.toIntOrNull() ?: return@TextButton
                val kcal = if (useKj) (raw / 4.184f).toInt() else raw
                onSave(LoggedMeal(name = name.ifBlank { "Quick" }, calories = kcal, protein = 0f, carbs = 0f, fat = 0f, category = "snack"))
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}

@Composable
private fun DescribeMealDialog(remaining: Int, onDismiss: () -> Unit, onSave: (LoggedMeal) -> Unit) {
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<LoggedMeal?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.fit_describe_meal)) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(I18nR.string.fit_describe_hint)) }, minLines = 2)
                TextButton(
                    enabled = text.isNotBlank() && !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val hits = OpenFoodFactsApi.search(text)
                            val p = hits.firstOrNull()
                            val n = p?.nutriments
                            preview = LoggedMeal(
                                name = p?.displayName()?.ifBlank { text } ?: text,
                                calories = (n?.energyKcal100g ?: 0f).toInt(),
                                protein = n?.proteins100g ?: 0f,
                                carbs = n?.carbohydrates100g ?: 0f,
                                fat = n?.fat100g ?: 0f,
                                category = "snack",
                                micros = NutrientAmounts.fromOff(n, 100),
                            )
                            busy = false
                        }
                    },
                ) { Text(stringResource(I18nR.string.fit_describe_lookup)) }
                preview?.let { meal ->
                    Text("${meal.name} · ${meal.calories} kcal · ${stringResource(I18nR.string.fit_what_if, remaining - meal.calories)}")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = preview != null, onClick = { preview?.let(onSave) }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}
