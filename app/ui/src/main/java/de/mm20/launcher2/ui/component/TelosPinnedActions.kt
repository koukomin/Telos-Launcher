package de.mm20.launcher2.ui.component

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

/** Optional shortcuts for screens whose existing actions live in an overflow menu. */
@Composable
internal fun TelosPinnedActions(
    key: String,
    actions: List<TelosHudAction>,
    editing: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("telos_hud_pins", Context.MODE_PRIVATE) }
    var pins by remember(prefs, key) { mutableStateOf(prefs.getStringSet(key, emptySet())?.toSet().orEmpty()) }
    DisposableEffect(prefs, key) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) pins = prefs.getStringSet(key, emptySet())?.toSet().orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val pinned = actions.filter { it.id in pins }
    if (pinned.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            pinned.forEach { action ->
                TelosHudIcon(action.selected, action.onClick, action.icon, action.label, action.accent)
            }
        }
    }
    if (editing) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.action_more_actions)) } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    actions.forEach { action ->
                        val isPinned = action.id in pins
                        val pinLabel = stringResource(if (isPinned) I18nR.string.menu_favorites_unpin else I18nR.string.notes_pin)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(action.label, Modifier.weight(1f))
                            IconButton(onClick = {
                                pins = if (isPinned) pins - action.id else pins + action.id
                                prefs.edit().putStringSet(key, pins).apply()
                            }) {
                                Icon(
                                    painterResource(if (isPinned) BaseR.drawable.star_24px_filled else BaseR.drawable.star_24px_outlined),
                                    contentDescription = "$pinLabel: ${action.label}",
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_close)) } },
        )
    }
}
