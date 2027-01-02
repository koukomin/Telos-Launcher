package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import java.text.NumberFormat
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun CatalogSearchDialog(
    initialQuery: String,
    remaining: Int?,
    supplements: Boolean,
    onDismiss: () -> Unit,
    onSelect: (LoggedMeal) -> Unit,
    describe: Boolean = false,
    ingredient: Boolean = false,
    initialCategory: String = "snack",
) {
    val context = LocalContext.current.applicationContext
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var selected by rememberSaveable(initialQuery) { mutableStateOf<String?>(null) }
    var gramsText by rememberSaveable { mutableStateOf(if (supplements) "1" else "100") }
    var mealType by rememberSaveable(initialCategory, supplements) {
        mutableStateOf(if (supplements) "supplement" else FitFoodDiary.normalizeCategory(initialCategory))
    }
    var householdMode by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var forceNext by remember { mutableStateOf(false) }
    val terms = query.trim()
    // A checksum-valid GTIN (typed with spaces/hyphens or scanned) is looked
    // up as a barcode; a GTIN-shaped code with a bad check digit is flagged
    // instead of being sent to the catalog as a product lookup.
    val barcode = FitBarcodeInput.normalize(terms)
    val badBarcode = FitBarcodeInput.hasBadChecksum(terms)
    val searchTerms = barcode ?: terms
    val custom = selected == "custom"
    val repository = remember(context) { FitJournalRepository.get(context) }
    val saved by remember(repository) { repository.observeLibrary() }
        .collectAsStateWithLifecycle(emptyList())
    val personal by remember(repository) { repository.observePersonalFoods() }.collectAsStateWithLifecycle(emptyList())
    var cached by remember(supplements) { mutableStateOf<List<LoggedMeal>>(emptyList()) }
    var cacheTimes by remember(supplements) { mutableStateOf<Map<String, Long>>(emptyMap()) }
    LaunchedEffect(supplements) {
        cached = FitCatalogCache.read(context.applicationContext, supplements)
        cacheTimes = FitCatalogCache.readTimes(context.applicationContext, supplements)
    }
    val library = remember(saved, personal, cached, supplements) {
        (if (supplements) emptyList() else personal) + saved.filter { it.isSupplement == supplements } + cached
    }
    var editingPersonal by rememberSaveable { mutableStateOf(false) }
    val personalMatch = !supplements && terms.isNotEmpty() &&
        personal.any { it.catalogId == searchTerms || it.name.equals(terms, ignoreCase = true) }
    var online by remember(searchTerms, supplements, locale, retry, personalMatch) {
        mutableStateOf(CatalogResult(searching = searchTerms.length >= 2 && !personalMatch && !badBarcode))
    }
    val local = remember(library, terms) {
        FitFoodMatching.meals(library, terms)
            .distinctBy { it.catalogId ?: FitFoodMatching.normalize(it.name) }.take(12)
    }
    LaunchedEffect(searchTerms, supplements, locale, retry, personalMatch) {
        val force = forceNext
        forceNext = false
        if (searchTerms.length >= 2 && !badBarcode && (!personalMatch || force)) {
            online = CatalogResult(searching = true)
            delay(500)
            OpenFoodFactsApi.matches(searchTerms, supplements, locale, forceRefresh = force).collect { result ->
                online = result.copy(products = result.products.sortedBy {
                    FitFoodMatching.score(it.displayName(), searchTerms) ?: 5
                })
                if (!result.searching && result.products.isNotEmpty()) {
                    cached = FitCatalogCache.save(context.applicationContext, supplements, result.products, result.checkedAt)
                    cacheTimes = FitCatalogCache.readTimes(context.applicationContext, supplements)
                }
            }
        }
    }
    fun key(product: FoodProduct) = "online:${product.code ?: "${product.displayName()}|${product.brands}"}"
    val selectedLocal = remember(selected, local) { local.firstOrNull { "local:${it.id}" == selected } }
    val selectedProduct = remember(selected, online.products) { online.products.firstOrNull { key(it) == selected } }
    val selectedCached = selectedLocal?.takeIf { meal -> cached.any { it.id == meal.id } }
    fun cacheDate(meal: LoggedMeal): String =
        cacheTimes[FitCatalogCache.mealKey(meal)]?.let {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(it))
        } ?: context.getString(I18nR.string.widget_name_unknown)
    val household = remember(selectedLocal, selectedProduct) { selectedLocal?.household ?: FitServing.household(selectedProduct?.serving_size) }
    val grams = FitServing.amount(gramsText)?.let { it * if (householdMode) household?.grams ?: 0.0 else 1.0 }
        ?.takeIf { it in 0.001..5000.0 }
    val preview = remember(selectedLocal, selectedProduct, grams, mealType, custom, terms) {
        grams?.let { size ->
            selectedLocal?.let { FitNutritionFacts.resize(it, size, mealType) }
                ?: selectedProduct?.let { FitNutritionFacts.meal(it, size, mealType) }
                ?: if (custom) LoggedMeal(
                    name = terms, calories = 0, protein = 0f, carbs = 0f, fat = 0f, category = mealType,
                    grams = size.toInt().coerceAtLeast(1), servingGrams = size, isSupplement = supplements, facts = emptyMap(),
                ) else null
        }
    }
    if (editingPersonal && preview != null) {
        FitPersonalEditor(repository, selectedLocal?.takeIf { it.source == FoodSource.Personal.name } ?: preview, onDismiss = { editingPersonal = false }, onSaved = {
            editingPersonal = false
            // Keep a corrected barcode available offline without changing past log entries.
            query = it.catalogId ?: it.name
            gramsText = FitServing.display(it.servingGrams, locale)
            householdMode = false
            selected = "local:${it.id}"
        })
        return
    }
    val title = when {
        selected != null -> I18nR.string.dl_details
        describe -> I18nR.string.fit_describe_meal
        supplements -> I18nR.string.fit_search_supplement
        else -> I18nR.string.fit_food_search_title
    }

    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (selected != null) selected = null else onDismiss() },
        containerColor = virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(title)) } },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (selected == null) {
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it.take(160) },
                            label = {
                                Text(stringResource(if (describe) I18nR.string.fit_describe_hint else I18nR.string.fit_food_search_hint))
                            },
                            singleLine = !describe,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    items(local, key = { "local:${it.id}" }) { meal ->
                        val isCached = cached.any { it.id == meal.id }
                        val label = if (isCached) listOfNotNull(
                            stringResource(I18nR.string.fit_cached_checked, cacheDate(meal)),
                            foodSourceLabel(meal.source),
                        ).joinToString(" · ") else stringResource(
                            if (meal.source == FoodSource.Personal.name) I18nR.string.fit_my_foods else I18nR.string.fit_saved_meals,
                        )
                        FoodMatchRow(
                            meal.name,
                            label,
                            FitNutritionFacts.known(meal)["kcal"],
                            meal.servingGrams,
                        ) {
                            householdMode = false
                            gramsText = FitServing.display(meal.servingGrams, locale)
                            selected = "local:${meal.id}"
                        }
                    }
                    // Cached/saved rows already shown above must not repeat as online rows.
                    val localKeys = local.mapTo(mutableSetOf()) { it.catalogId ?: FitFoodMatching.normalize(it.name) }
                    items(online.products.filter { product ->
                        (product.code ?: FitFoodMatching.normalize(product.displayName())) !in localKeys
                    }, key = { key(it) }) { product ->
                        val source = if (product.code?.startsWith("usda:") == true) FoodSource.Usda.name else FoodSource.OpenFoodFacts.name
                        val kcal = remember(product) { FitNutritionFacts.portion(product.nutriments, 100)["kcal"] }
                        FoodMatchRow(product.displayName(), listOfNotNull(product.brands, foodSourceLabel(source)).joinToString(" · "), kcal) {
                            householdMode = false
                            gramsText = if (supplements) "1" else "100"
                            selected = key(product)
                        }
                    }
                    if (online.searching) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (online.failed) item {
                        Text(stringResource(I18nR.string.fit_catalog_unavailable))
                        TextButton(onClick = { retry++ }) { Text(stringResource(I18nR.string.dl_retry)) }
                    }
                    if (terms.length == 1) {
                        item { Text(stringResource(I18nR.string.fit_search_min_chars)) }
                    }
                    if (badBarcode) {
                        item { Text(stringResource(I18nR.string.fit_barcode_invalid), color = MaterialTheme.colorScheme.error) }
                    }
                    if (!online.searching && !online.failed && !badBarcode && terms.length >= 2 && online.products.isEmpty() && local.isEmpty()) {
                        item { Text(stringResource(I18nR.string.fit_catalog_empty)) }
                    }
                } else {
                    item {
                        Text(selectedProduct?.displayName() ?: selectedLocal?.name ?: if (custom) terms else "", style = MaterialTheme.typography.titleMedium)
                        foodSourceLabel(preview?.source)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        selectedCached?.let { meal ->
                            Text(stringResource(I18nR.string.fit_cached_checked, cacheDate(meal)), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = {
                                query = meal.catalogId?.takeIf { id -> id.all(Char::isDigit) }
                                    ?: meal.name.substringBefore(" · ")
                                forceNext = true
                                selected = null
                                retry++
                            }) { Text(stringResource(I18nR.string.hc_refresh)) }
                        }
                    }
                    if (!supplements) item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("breakfast", "lunch", "dinner", "snack"), key = { it }) { type ->
                                FilterChip(selected = mealType == type, onClick = { mealType = type }, label = { Text(mealTypeLabel(type)) })
                            }
                        }
                    }
                    item {
                        FitPortionFields(gramsText, { gramsText = it }, household, householdMode, {
                            householdMode = it
                            gramsText = if (it) FitServing.display((grams ?: household?.grams ?: 100.0) / (household?.grams ?: 1.0), locale)
                                else FitServing.display(grams ?: household?.grams ?: 100.0, locale)
                        }, grams != null)
                    }
                    if (!custom && selectedLocal == null && selectedProduct == null) item {
                        if (online.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else Text(stringResource(I18nR.string.fit_catalog_unavailable))
                    }
                    preview?.let { meal ->
                        val facts = meal.facts.orEmpty()
                        if (remaining != null && "kcal" in facts && !ingredient) {
                            item { Text(stringResource(I18nR.string.fit_what_if, remaining - meal.calories)) }
                        }
                        if (custom) item {
                            Text(stringResource(I18nR.string.fit_custom_unknown), style = MaterialTheme.typography.bodySmall)
                        }
                        if (!supplements) item {
                            TextButton(onClick = { editingPersonal = true }) { Text(stringResource(I18nR.string.fit_my_foods)) }
                        }
                        item { NutritionFactList(facts) }
                    }
                }
            }
        },
        confirmButton = {
            if (selected != null) {
                TextButton(enabled = preview != null, onClick = { preview?.let(onSelect) }) {
                    Text(stringResource(if (ingredient) I18nR.string.fit_add_ingredient else if (supplements) I18nR.string.fit_add_supplement else I18nR.string.fit_add_food))
                }
            } else {
                TextButton(enabled = terms.isNotEmpty(), onClick = {
                    gramsText = if (supplements) "1" else "100"
                    householdMode = false
                    selected = "custom"
                }) { Text(stringResource(if (supplements) I18nR.string.fit_custom_supplement else I18nR.string.fit_custom_food)) }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (selected != null) selected = null else onDismiss() }) {
                Text(stringResource(if (selected != null) I18nR.string.fit_food_search_title else I18nR.string.close))
            }
        },
    )
}

@Composable
private fun FoodMatchRow(name: String, source: String, kcal: Float?, grams: Double = 100.0, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(
            role = androidx.compose.ui.semantics.Role.Button, onClick = onClick,
        ),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.heightIn(min = 48.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(source, style = MaterialTheme.typography.bodySmall)
            if (kcal != null) Text("${formatFact(kcal)} kcal / ${FitServing.display(grams)} g", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun foodSourceLabel(source: String?): String? = when (source) {
    FoodSource.Usda.name -> "USDA FoodData Central"
    FoodSource.OpenFoodFacts.name -> "Open Food Facts"
    FoodSource.Personal.name -> stringResource(I18nR.string.fit_my_foods)
    else -> null
}

@Composable
internal fun FitNutritionDetails(
    meal: LoggedMeal?,
    totals: Map<String, Float>,
    onDismiss: () -> Unit,
    coverage: Map<String, Int> = emptyMap(),
    entryCount: Int = 0,
    onEdit: (() -> Unit)? = null,
) {
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(meal?.name ?: stringResource(I18nR.string.fit_nutrition)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (meal != null) item {
                    Text(listOfNotNull("${FitServing.display(meal.servingGrams)} g", foodSourceLabel(meal.source)).joinToString(" · "))
                }
                item { NutritionFactList(totals, coverage, entryCount) }
            }
        },
        confirmButton = {
            if (onEdit != null) TextButton(onClick = onEdit) { Text(stringResource(I18nR.string.fit_edit_portion)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) }
        },
        dismissButton = {
            if (onEdit != null) TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) }
        },
    )
}

@Composable
private fun formatFact(number: Float): String {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return remember(locale, number) {
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3 }.format(number)
    }
}

@Composable
internal fun NutritionFactList(facts: Map<String, Float>, coverage: Map<String, Int> = emptyMap(), entryCount: Int = 0) {
    val units = remember {
        mapOf("kcal" to "kcal") + FitNutritionFacts.grams.associateWith { "g" } +
            NutrientTargets.adult.associate { it.id to it.unit } + FitNutritionFacts.extraUnits
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Single food/recipe portion only: a day total is not a food rating.
        if (entryCount == 0 && facts.isNotEmpty()) FitFoodRatingCard(facts)
        Text(stringResource(I18nR.string.fit_facts_known), style = MaterialTheme.typography.bodySmall)
        if (facts.isEmpty()) {
            Text("—", modifier = Modifier.padding(vertical = 8.dp))
        } else units.forEach { (id, unit) ->
            val amount = facts[id] ?: return@forEach
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(factLabel(id), style = MaterialTheme.typography.bodyMedium)
                    if (entryCount > 0) Text(
                        stringResource(I18nR.string.fit_reported_entries, coverage[id] ?: 0, entryCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("${formatFact(amount)} $unit", style = MaterialTheme.typography.bodyMedium)
            }
            if (entryCount > 0) NutrientTargets.adult.firstOrNull { it.id == id }?.let { target ->
                val progress = (amount / target.rda).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxWidth(),
                    color = if (target.cap && amount > target.rda) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Text("/ ${formatFact(target.rda)} $unit", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun factLabel(id: String): String = when (id) {
    "kcal" -> stringResource(I18nR.string.fit_calories)
    "protein" -> stringResource(I18nR.string.fit_protein)
    "carbs" -> stringResource(I18nR.string.fit_carbs)
    "fat" -> stringResource(I18nR.string.fit_fat)
    "fiber" -> stringResource(I18nR.string.fit_fiber)
    "sugars" -> stringResource(I18nR.string.fit_sugars)
    "salt" -> stringResource(I18nR.string.fit_salt)
    "sat" -> stringResource(I18nR.string.fit_fat_saturated)
    "mono" -> stringResource(I18nR.string.fit_fat_monounsaturated)
    "poly" -> stringResource(I18nR.string.fit_fat_polyunsaturated)
    "trans" -> stringResource(I18nR.string.fit_fat_trans)
    "choline" -> stringResource(I18nR.string.fit_choline)
    "caffeine" -> stringResource(I18nR.string.fit_caffeine)
    "b3" -> stringResource(I18nR.string.fit_nutrient_b3)
    "b5" -> stringResource(I18nR.string.fit_nutrient_b5)
    "b7" -> stringResource(I18nR.string.fit_nutrient_b7)
    "cu" -> stringResource(I18nR.string.fit_nutrient_cu)
    "mn" -> stringResource(I18nR.string.fit_nutrient_mn)
    "se" -> stringResource(I18nR.string.fit_nutrient_se)
    "i" -> stringResource(I18nR.string.fit_nutrient_i)
    else -> nutrientLabel(id)
}
