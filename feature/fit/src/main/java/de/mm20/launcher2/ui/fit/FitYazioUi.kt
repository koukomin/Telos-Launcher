package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlin.math.roundToInt

/**
 * Recipe favorites/collections in preferences (no journal schema change).
 * See [FitYazio.RecipeCollections] for the trade-off vs backup/restore.
 */
internal object FitRecipeCollectionsStore {
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("telos_fit_recipe_collections", Context.MODE_PRIVATE)

    fun load(context: Context): FitYazio.RecipeCollections {
        val prefs = prefs(context)
        return FitYazio.decodeCollections(
            prefs.getString("favorite_ids", null),
            prefs.getString("collections", null),
        )
    }

    fun save(context: Context, state: FitYazio.RecipeCollections) {
        val (favorites, collections) = FitYazio.encodeCollections(state)
        prefs(context).edit()
            .putString("favorite_ids", favorites)
            .putString("collections", collections)
            .apply()
    }
}

@Composable
internal fun ratingBandLabel(band: FitYazio.RatingBand): String = stringResource(
    when (band) {
        FitYazio.RatingBand.High -> I18nR.string.fit_yazio_rating_high
        FitYazio.RatingBand.Medium -> I18nR.string.fit_yazio_rating_medium
        FitYazio.RatingBand.Low -> I18nR.string.fit_yazio_rating_low
    },
)

@Composable
private fun ratingPartLabel(id: String): String = stringResource(
    when (id) {
        "protein" -> I18nR.string.fit_protein
        "fiber" -> I18nR.string.fit_fiber
        "micros" -> I18nR.string.fit_yazio_rating_micros
        "sugars" -> I18nR.string.fit_sugars
        "salt" -> I18nR.string.fit_salt
        else -> I18nR.string.fit_fat_saturated
    },
)

/**
 * Transparent rating: score, band, every part's points and the formula in
 * words. Shown only for a single food/recipe portion, never presented as a
 * medical or official score.
 */
@Composable
internal fun FitFoodRatingCard(facts: Map<String, Float>) {
    val rating = FitYazio.rating(facts)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (rating == null) {
            Text(
                stringResource(I18nR.string.fit_yazio_rating_insufficient),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val band = ratingBandLabel(rating.band)
        val description = stringResource(I18nR.string.fit_yazio_rating_description, rating.score, band)
        Text(
            stringResource(I18nR.string.fit_yazio_rating_value, rating.score, band),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { contentDescription = description },
        )
        LinearProgressIndicator(
            progress = { rating.score / 100f },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        )
        rating.parts.forEach { part ->
            Text(
                stringResource(
                    if (part.penalty) I18nR.string.fit_yazio_rating_penalty
                    else I18nR.string.fit_score_component,
                    ratingPartLabel(part.id),
                    part.points.roundToInt(),
                    part.maxPoints,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (rating.partial) Text(
            stringResource(I18nR.string.fit_yazio_rating_partial, rating.reportedMicros),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(I18nR.string.fit_yazio_rating_formula),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Assign one recipe to collections (existing chips + new name). */
@Composable
internal fun FitRecipeCollectionDialog(
    recipe: SavedRecipe,
    state: FitYazio.RecipeCollections,
    onChange: (FitYazio.RecipeCollections) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable(recipe.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_yazio_collections_title, recipe.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.collections.isEmpty()) Text(
                    stringResource(I18nR.string.fit_yazio_collections_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.collections.keys.sorted().forEach { name ->
                        FilterChip(
                            selected = recipe.id in state.collections[name].orEmpty(),
                            onClick = { onChange(state.toggleInCollection(name, recipe.id)) },
                            label = { Text(name) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(60) },
                        singleLine = true,
                        label = { Text(stringResource(I18nR.string.fit_yazio_collection_new)) },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = FitYazio.cleanCollectionName(newName) != null,
                        onClick = {
                            onChange(state.toggleInCollection(newName, recipe.id))
                            newName = ""
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(I18nR.string.fit_yazio_collection_add)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) }
        },
    )
}

/** One shopping-list row with a tick-off checkbox (state kept by caller). */
@Composable
internal fun FitShoppingRow(
    item: FitYazio.ShoppingItem,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    val label = buildString {
        append(item.name)
        if (item.grams > 0.0) append(" · ").append(FitServing.display(item.grams)).append(" g")
        if (item.occurrences > 1) append(" (×").append(item.occurrences).append(')')
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChecked,
            modifier = Modifier.semantics {
                contentDescription = label
            },
        )
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}
