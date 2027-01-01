package de.mm20.launcher2.ui.comms

import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.telephony.TelosDialer
import de.mm20.launcher2.ui.component.virtualAppPopup

/**
 * Which SIM the dialpad preselects, by [android.telecom.PhoneAccountHandle] id: the line the
 * user picked last in Telos ([savedId], persisted via CommsSettings.lastUsedSim) when it is
 * still present, else the system's default outgoing account ([defaultOutgoingId]) when it is
 * one of [ids], else the first account. Null when there is nothing to choose (0 or 1 SIM),
 * so single-SIM phones keep the plain call button and the existing routing untouched.
 * Pure (ids only) so it is unit-testable without Android telephony objects; eSIM accounts are
 * just more ids in [ids], in the order TelecomManager returned them.
 */
internal fun preselectSimId(
    ids: List<String>,
    savedId: String?,
    defaultOutgoingId: String?,
): String? {
    if (ids.size < 2) return null
    return ids.firstOrNull { it == savedId }
        ?: ids.firstOrNull { it == defaultOutgoingId }
        ?: ids.first()
}

/**
 * SIM chips shown above the dialpad call row, only when more than one call-capable SIM
 * account exists. Tapping a chip selects that line for the next call (and persists it as the
 * last-used SIM); it does not place the call. Renders nothing for 0/1 SIM.
 */
@Composable
internal fun SimSelectorRow(
    sims: List<TelosDialer.SimLine>,
    selectedId: String?,
    onSelect: (TelosDialer.SimLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sims.size < 2) return
    val rowDescription = stringResource(I18nR.string.dual_sim_selector_description)
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .semantics { contentDescription = rowDescription },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        sims.forEach { sim ->
            val selected = sim.handle.id == selectedId
            val chipDescription = stringResource(
                if (selected) I18nR.string.dual_sim_chip_selected else I18nR.string.dual_sim_chip,
                sim.label,
            )
            FilterChip(
                selected = selected,
                onClick = { onSelect(sim) },
                label = {
                    Text(sim.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(max = 180.dp)
                    .semantics { contentDescription = chipDescription },
            )
        }
    }
}

/**
 * SIM picker opened by long-pressing the call button. Lists every call-capable SIM account
 * (physical SIMs and eSIMs alike, no two-item cap); choosing one selects and persists it and
 * closes, the call itself is placed with the call button as usual.
 */
@Composable
internal fun SimPickerDialog(
    sims: List<TelosDialer.SimLine>,
    selectedId: String?,
    onSelect: (TelosDialer.SimLine) -> Unit,
    onDismiss: () -> Unit,
) {
    if (sims.size < 2) return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.dual_sim_picker_title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                sims.forEach { sim ->
                    val selected = sim.handle.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(sim) },
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            text = sim.label,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
