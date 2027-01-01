package de.mm20.launcher2.ui.theme.style

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.ui.theme.TelosAccentMode
import de.mm20.launcher2.preferences.ui.theme.TelosAccentSeed
import de.mm20.launcher2.preferences.ui.theme.TelosDarkVariant
import de.mm20.launcher2.preferences.ui.theme.TelosThemeSettingsProvider
import de.mm20.launcher2.preferences.ui.theme.TelosThemeStyle

/**
 * Settings section for the theme engine: style picker with live preview swatches,
 * accent mode + static seeds, dark variant (soft/OLED) and glass switch.
 *
 * Every control writes through [TelosThemeSettingsProvider]; `LauncherTheme`
 * collects the same Flow, so the whole UI (including this screen) restyles
 * immediately on tap — no restart, no apply button. Self-contained Material 3 so
 * it can be dropped into the existing theme settings screen as one section;
 * wrap it in PreferenceScreen/TelosAppStandardSettingsSection at the call site.
 */
@Composable
fun TelosThemeStylePicker(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember(context) { TelosThemeSettingsProvider.get(context) }
    val prefs = rememberTelosThemePrefs()
    val dark = MaterialTheme.telos.dark

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(I18nR.string.preference_theme_style),
            style = MaterialTheme.typography.titleMedium,
        )
        TelosThemeStyle.entries.forEach { style ->
            val preview = remember(style, dark) {
                resolveTelosThemeTokens(
                    prefs = prefs.withStyle(style),
                    dark = dark,
                ).colorScheme
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        if (prefs.style == style) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    )
                    .selectable(
                        selected = prefs.style == style,
                        role = Role.RadioButton,
                    ) { settings.setStyle(style) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = prefs.style == style, onClick = { settings.setStyle(style) })
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(style.titleRes()),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(style.summaryRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(preview.primary, preview.secondary, preview.tertiary, preview.surfaceContainerHigh)
                        .forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                            )
                        }
                }
            }
        }

        if (prefs.style != TelosThemeStyle.LegacyNeon) {
            Text(
                text = stringResource(I18nR.string.preference_theme_accent),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentModeChip(
                    label = stringResource(I18nR.string.preference_theme_accent_dynamic),
                    selected = prefs.accentMode == TelosAccentMode.Dynamic,
                ) { settings.setAccentMode(TelosAccentMode.Dynamic) }
                AccentModeChip(
                    label = stringResource(I18nR.string.preference_theme_accent_static),
                    selected = prefs.accentMode == TelosAccentMode.Static,
                ) { settings.setAccentMode(TelosAccentMode.Static) }
            }
            if (prefs.accentMode == TelosAccentMode.Static) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TelosAccentSeed.entries
                        .filter { it != TelosAccentSeed.NeonCyan }
                        .forEach { seed ->
                            val selected = prefs.accentSeedArgb == seed.argb
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(seed.argb.toInt()))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                        shape = CircleShape,
                                    )
                                    .clickable { settings.setAccentSeed(seed.argb) },
                            )
                        }
                }
            }

            Text(
                text = stringResource(I18nR.string.preference_theme_dark_variant),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentModeChip(
                    label = stringResource(I18nR.string.preference_theme_dark_soft),
                    selected = prefs.darkVariant == TelosDarkVariant.Soft,
                ) { settings.setDarkVariant(TelosDarkVariant.Soft) }
                AccentModeChip(
                    label = stringResource(I18nR.string.preference_theme_dark_oled),
                    selected = prefs.darkVariant == TelosDarkVariant.Oled,
                ) { settings.setDarkVariant(TelosDarkVariant.Oled) }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(I18nR.string.preference_theme_glass),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(I18nR.string.preference_theme_glass_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.glassEnabled,
                    onCheckedChange = { settings.setGlassEnabled(it) },
                )
            }
        }
    }
}

@Composable
private fun AccentModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

private fun TelosThemeStyle.titleRes(): Int = when (this) {
    TelosThemeStyle.CalmExpressive -> I18nR.string.preference_theme_style_calm
    TelosThemeStyle.MonochromeInstrument -> I18nR.string.preference_theme_style_mono
    TelosThemeStyle.LiquidTelos -> I18nR.string.preference_theme_style_liquid
    TelosThemeStyle.LegacyNeon -> I18nR.string.preference_theme_style_legacy
}

private fun TelosThemeStyle.summaryRes(): Int = when (this) {
    TelosThemeStyle.CalmExpressive -> I18nR.string.preference_theme_style_calm_summary
    TelosThemeStyle.MonochromeInstrument -> I18nR.string.preference_theme_style_mono_summary
    TelosThemeStyle.LiquidTelos -> I18nR.string.preference_theme_style_liquid_summary
    TelosThemeStyle.LegacyNeon -> I18nR.string.preference_theme_style_legacy_summary
}
