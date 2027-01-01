package de.mm20.launcher2.ui.camera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.tabularNumbers

/*
 * Shared building blocks for the capture-settings sheet and the mode/zoom
 * panel (batch C). One type scale, one chip, one switch row, so the sheet
 * no longer mixes plain Switch rows, neon SwitchPreference cards (with a
 * check/cross thumb icon) and unstyled FilterChips in scrollable rows that
 * cut labels off at the right edge.
 *
 * Scale (on top of the compact camera typography in CameraScreen):
 * sheet title titleMedium, section header labelMedium SemiBold primary,
 * group label labelMedium onSurfaceVariant, row text bodyMedium,
 * hint bodySmall onSurfaceVariant, chip label labelMedium.
 */

/** Section header inside the settings sheet, e.g. Photo / Video / Capture. */
@Composable
internal fun CameraSettingsSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp),
    )
}

/** Label above a chip group or slider, e.g. Aspect ratio / White balance. */
@Composable
internal fun CameraSettingsLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Secondary explanation under a control. */
@Composable
internal fun CameraSettingsHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Chips wrap to the next line instead of scrolling off the right edge, so
 * long Greek labels (Πλήρης οθόνη, Ισορροπία λευκού …) stay fully visible.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CameraChipFlow(
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    content: @Composable () -> Unit,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            8.dp,
            if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

/**
 * The one settings-sheet chip. Selected state is always the M3 selected
 * container plus a SemiBold label; numeric labels use tabular figures so
 * values do not jitter between chips.
 */
@Composable
internal fun CameraSettingChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
            )
        },
    )
}

/**
 * Chip for the dark mode/zoom panel. Every chip gets a visible container
 * and border (previously the selected zoom chip was near-black on black,
 * so e.g. 1× looked like plain text), and selected is always the amber
 * container with black SemiBold label — same selected language as the
 * mode selector.
 */
@Composable
internal fun CameraPanelChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Black.copy(alpha = 0.35f),
            labelColor = Color.White,
            selectedContainerColor = Color(0xFFFFC047),
            selectedLabelColor = Color.Black,
            disabledContainerColor = Color.Black.copy(alpha = 0.2f),
            disabledLabelColor = Color.White.copy(alpha = 0.38f),
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = Color.White.copy(alpha = 0.35f),
            selectedBorderColor = Color(0xFFFFC047),
            disabledBorderColor = Color.White.copy(alpha = 0.15f),
        ),
    )
}

/**
 * The one switch row: plain M3 Switch at its standard size, no thumb icon
 * (the check/cross thumb only existed on SwitchPreference rows), bodyMedium
 * label, whole row toggles with Switch semantics.
 */
@Composable
internal fun CameraSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Slider caption with its current value right-aligned in tabular figures. */
@Composable
internal fun CameraSliderLabel(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.tabularNumbers().copy(
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}
