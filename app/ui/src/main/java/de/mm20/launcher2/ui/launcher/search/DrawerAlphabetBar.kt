package de.mm20.launcher2.ui.launcher.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun DrawerAlphabetBar(
    letters: List<DrawerLetter>, expanded: Boolean, onExpandedChange: (Boolean) -> Unit,
    currentInitial: String? = null,
    modifier: Modifier = Modifier,
    onLetter: (DrawerLetter) -> Unit,
) {
    val section = currentInitial?.let { stringResource(I18nR.string.drawer_current_section, it) }
    var selectedLetter by remember(letters) { mutableStateOf<String?>(null) }
    Row(
        modifier = modifier.focusGroup().fillMaxWidth().background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconToggleButton(checked = expanded, onCheckedChange = onExpandedChange, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
            if (section != null) stateDescription = section
        }) {
            Icon(painterResource(BaseR.drawable.sort_24px), contentDescription = stringResource(I18nR.string.drawer_alphabet_index))
        }
        if (expanded && letters.isEmpty()) {
            Text(
                text = stringResource(I18nR.string.all2_drawer_no_letters),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        } else if (expanded) {
            LazyRow(modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                items(letters, key = { it.label }) { letter ->
                    val confirmation = stringResource(I18nR.string.drawer_selected_letter, letter.label)
                    val isCurrent = letter.label == currentInitial
                    TextButton(
                        onClick = { selectedLetter = letter.label; onLetter(letter) },
                        colors = if (isCurrent) ButtonDefaults.textButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) else ButtonDefaults.textButtonColors(),
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
                            if (isCurrent) selected = true
                            if (selectedLetter == letter.label) {
                                stateDescription = confirmation
                                liveRegion = LiveRegionMode.Polite
                            }
                        },
                    ) {
                        Text(letter.label)
                    }
                }
            }
        }
    }
}
