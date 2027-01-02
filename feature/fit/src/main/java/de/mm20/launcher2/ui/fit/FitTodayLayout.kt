package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

internal enum class FitTodayCard(val label: Int) {
    Activity(I18nR.string.fit_exercise), Food(I18nR.string.fit_nutrition), Water(I18nR.string.fit_water),
    Sleep(I18nR.string.au_music_sleep), Body(I18nR.string.fit_weight), Medications(I18nR.string.fit_medication_title),
    Cycle(I18nR.string.fit_cycle_tracker), Sources(I18nR.string.fit_sources_tab),
}

internal data class FitTodayLayout(val order: List<FitTodayCard>, val hidden: Set<FitTodayCard> = emptySet()) {
    fun move(card: FitTodayCard, index: Int): FitTodayLayout {
        val list = order.toMutableList()
        if (!list.remove(card)) return this
        list.add(index.coerceIn(0, list.size), card)
        return copy(order = list)
    }

    companion object {
        val default = FitTodayLayout(FitTodayCard.entries.toList())
        private fun readNames(raw: String?) = raw.orEmpty().split(',').mapNotNull { name ->
            FitTodayCard.entries.firstOrNull { it.name == name }
        }.distinct()
        fun decode(order: String?, hidden: String? = null) = FitTodayLayout(
            (readNames(order) + FitTodayCard.entries).distinct(), readNames(hidden).toSet(),
        )
        fun load(context: Context): FitTodayLayout = FitDiary.prefs(context).let {
            decode(it.getString("today_card_order", null), it.getString("today_hidden_cards", null))
        }
        fun save(context: Context, layout: FitTodayLayout) {
            FitDiary.prefs(context).edit()
                .putString("today_card_order", layout.order.joinToString(",") { it.name })
                .putString("today_hidden_cards", layout.hidden.joinToString(",") { it.name }).apply()
        }
    }
}

@Composable
internal fun rememberFitTodayLayout(): Pair<FitTodayLayout, (FitTodayLayout) -> Unit> {
    val context = LocalContext.current
    val stored = remember(context) { FitTodayLayout.load(context) }
    var order by rememberSaveable { mutableStateOf(stored.order.joinToString(",") { it.name }) }
    var hidden by rememberSaveable { mutableStateOf(stored.hidden.joinToString(",") { it.name }) }
    return FitTodayLayout.decode(order, hidden) to { layout ->
        order = layout.order.joinToString(",") { it.name }
        hidden = layout.hidden.joinToString(",") { it.name }
        FitTodayLayout.save(context, layout)
    }
}

@Composable
internal fun FitTodaySettings(layout: FitTodayLayout, onChange: (FitTodayLayout) -> Unit, onDismiss: () -> Unit) {
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_today_customize)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(layout.order, key = { _, card -> card.name }) { index, card ->
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val name = stringResource(card.label)
                            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            val visible = card !in layout.hidden
                            val switchLabel = stringResource(I18nR.string.fit_today_show_card, name)
                            Switch(visible, onCheckedChange = { show ->
                                onChange(layout.copy(hidden = if (show) layout.hidden - card else layout.hidden + card))
                            }, modifier = Modifier.semantics { contentDescription = switchLabel })
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(enabled = index > 0, onClick = { onChange(layout.move(card, 0)) }) {
                                // This moves the card to the top; it does not pin it.
                                Text(stringResource(I18nR.string.fit_move_top))
                            }
                            TextButton(enabled = index > 0, onClick = { onChange(layout.move(card, index - 1)) }) {
                                Text(stringResource(I18nR.string.pdft_move_up))
                            }
                            TextButton(enabled = index < layout.order.lastIndex, onClick = { onChange(layout.move(card, index + 1)) }) {
                                Text(stringResource(I18nR.string.pdft_move_down))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.action_done)) } },
        dismissButton = { TextButton(onClick = { onChange(FitTodayLayout.default) }) { Text(stringResource(I18nR.string.reset)) } },
    )
}
