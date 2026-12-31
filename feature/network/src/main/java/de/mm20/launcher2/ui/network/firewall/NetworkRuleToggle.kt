package de.mm20.launcher2.ui.network.firewall

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR

/** Compact, labeled and selectable network control with a full 48dp hit target. */
@Composable
fun NetworkRuleToggle(label: Int, allowed: Boolean, enabled: Boolean, icon: Int, blockedIcon: Int, onAllowed: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val labelText = stringResource(label)
    val stateText = stringResource(
        if (allowed) I18nR.string.netui_c_rule_allowed else I18nR.string.netui_c_rule_blocked,
    )
    val description = stringResource(I18nR.string.netui_c_rule_state, labelText, stateText)
    IconToggleButton(
        checked = allowed, enabled = enabled, onCheckedChange = onAllowed,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .background(
                if (!enabled) colors.surfaceContainerHighest
                else if (allowed) colors.primaryContainer else colors.errorContainer,
                MaterialTheme.shapes.medium,
            )
            // Border reinforces the state so it is not carried by colour/icon alone.
            .border(
                width = 1.dp,
                color = if (!enabled) colors.outlineVariant
                else if (allowed) colors.primary else colors.error,
                shape = MaterialTheme.shapes.medium,
            )
            .semantics {
                contentDescription = description
                stateDescription = stateText
            },
    ) {
        Icon(
            painterResource(if (allowed) icon else blockedIcon),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (!enabled) colors.onSurfaceVariant
            else if (allowed) colors.onPrimaryContainer else colors.onErrorContainer,
        )
    }
}
