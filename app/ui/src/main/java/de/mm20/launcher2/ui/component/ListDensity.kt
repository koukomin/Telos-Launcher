package de.mm20.launcher2.ui.component

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

/** Per-app spacing preference. Essential text size and touch targets remain unchanged. */
@Composable
internal fun rememberCompactList(key: String): Pair<Boolean, (Boolean) -> Unit> {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("telos_list_density", Context.MODE_PRIVATE) }
    var compact by remember(prefs, key) { mutableStateOf(prefs.getBoolean(key, false)) }
    DisposableEffect(prefs, key) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) compact = prefs.getBoolean(key, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return compact to { value ->
        compact = value
        prefs.edit().putBoolean(key, value).apply()
    }
}

@Composable
internal fun ListDensityMenuItems(compact: Boolean, onSelected: (Boolean) -> Unit) {
    listOf(false, true).forEach { value ->
        val label = stringResource(if (value) I18nR.string.desktop_theme_density_compact else I18nR.string.desktop_theme_density_comfort)
        val listLabel = stringResource(I18nR.string.hf_files_list_view)
        DropdownMenuItem(
            text = { Text("$listLabel · $label") },
            onClick = { onSelected(value) },
            modifier = Modifier.semantics { selected = compact == value },
            trailingIcon = { if (compact == value) Icon(painterResource(BaseR.drawable.check_24px), contentDescription = null) },
        )
    }
}

@Composable
internal fun ListDensityControl(compact: Boolean, onSelected: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val listLabel = stringResource(I18nR.string.hf_files_list_view)
    val mode = stringResource(if (compact) I18nR.string.desktop_theme_density_compact else I18nR.string.desktop_theme_density_comfort)
    Box {
        TextButton(onClick = { expanded = true }) { Text("$listLabel · $mode") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = virtualAppPopup()) {
            ListDensityMenuItems(compact) { value -> expanded = false; onSelected(value) }
        }
    }
}
