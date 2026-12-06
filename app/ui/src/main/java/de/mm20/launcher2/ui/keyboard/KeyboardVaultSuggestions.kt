package de.mm20.launcher2.ui.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.keepasstl.CredentialSuggestion
import de.mm20.launcher2.ui.component.TelosTechPill
import java.util.UUID

internal data class KeyboardVaultSuggestions(
    val locked: Boolean = false,
    val matches: List<CredentialSuggestion> = emptyList(),
)

@Composable
internal fun KeyboardVaultStrip(
    state: KeyboardVaultSuggestions,
    onUnlock: () -> Unit,
    onSelect: (UUID) -> Unit,
) {
    var expanded by remember(state) { mutableStateOf(false) }
    val neon = Color(0xFF00E676)
    when {
        state.locked -> TelosTechPill(
            text = stringResource(I18nR.string.keyboard_vault_unlock), isSelected = true,
            onClick = onUnlock, accentColor = neon, solidSelected = true,
        )
        state.matches.size > 1 && !expanded -> TelosTechPill(
            text = stringResource(I18nR.string.keyboard_vault_accounts), isSelected = true,
            onClick = { expanded = true }, accentColor = neon, solidSelected = true,
        )
        state.matches.isNotEmpty() -> {
            Column(
                Modifier.heightIn(max = 144.dp).verticalScroll(rememberScrollState()).padding(start = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                state.matches.forEach { entry ->
                    TelosTechPill(
                        text = entry.title.ifBlank { stringResource(I18nR.string.keepass_unnamed) },
                        isSelected = true, onClick = { expanded = false; onSelect(entry.id) },
                        accentColor = neon, solidSelected = true,
                    )
                }
            }
        }
    }
}
