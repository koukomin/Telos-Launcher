package de.mm20.launcher2.ui.desktopmode.theme
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.ui.desktopmode.cursor.CursorConfig
import de.mm20.launcher2.ui.desktopmode.cursor.CursorThemePreset
import de.mm20.launcher2.ui.desktopmode.wm.ButtonPosition
import de.mm20.launcher2.ui.desktopmode.wm.WindowButtonStyle
import de.mm20.launcher2.ui.desktopmode.wm.WindowDecorationPreset
import de.mm20.launcher2.ui.desktopmode.wm.WindowThemeConfig

@Composable
fun DesktopThemeSettingsWindow(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember(context) { DesktopThemeRepository.getInstance(context) }
    val windowTheme by repository.windowTheme.collectAsStateWithLifecycle()
    val cursorConfig by repository.cursorConfig.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }

    Surface(
        modifier = modifier
            .fillMaxWidth(0.96f)
            .widthIn(max = 520.dp)
            .fillMaxHeight(0.92f)
            .heightIn(max = 580.dp)
            .clip(RoundedCornerShape(16.dp)),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 10.dp,
        shadowElevation = 12.dp
    ) {
        Column(Modifier.fillMaxSize()) {
            // Window Titlebar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(BaseR.drawable.palette_24px),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(I18nR.string.cfit_desktop_theme_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(painterResource(BaseR.drawable.close_24px), contentDescription = stringResource(I18nR.string.close))
                    }
                }
            }

            // Tab Selector
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(I18nR.string.cfit_desktop_theme_tab_decorations)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(I18nR.string.cfit_desktop_theme_tab_cursors)) }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (selectedTab == 0) {
                    WindowDecorationsTab(
                        config = windowTheme,
                        onUpdateConfig = { repository.updateWindowTheme(it) },
                        onUpdatePreset = { repository.updateWindowPreset(it) }
                    )
                } else {
                    CursorThemeTab(
                        config = cursorConfig,
                        onUpdateConfig = { repository.updateCursorConfig(it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WindowDecorationsTab(
    config: WindowThemeConfig,
    onUpdateConfig: (WindowThemeConfig) -> Unit,
    onUpdatePreset: (WindowDecorationPreset) -> Unit
) {
    Text(stringResource(I18nR.string.cfit_desktop_theme_presets), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

    // Preset Chips
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WindowDecorationPreset.entries.forEach { preset ->
            FilterChip(
                selected = config.preset == preset,
                onClick = { onUpdatePreset(preset) },
                label = { Text(preset.name.replace("_", " "), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }

    HorizontalDivider()

    Text(stringResource(I18nR.string.cfit_desktop_theme_button_style), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

    // Button Style
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            WindowButtonStyle.SIERRA_MACOS to I18nR.string.cfit_desktop_theme_style_macos,
            WindowButtonStyle.SIERRA_BREEZE_BLEND to I18nR.string.cfit_desktop_theme_style_breeze,
            WindowButtonStyle.KLASSY_OUTLINE to I18nR.string.cfit_desktop_theme_style_klassy,
            WindowButtonStyle.KLASSY_ICON_ONLY to I18nR.string.cfit_desktop_theme_style_icon_only
        ).forEach { (style, labelRes) ->
            FilterChip(
                selected = config.buttonStyle == style,
                onClick = { onUpdateConfig(config.copy(buttonStyle = style)) },
                label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }

    // Button Position
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(I18nR.string.cfit_desktop_theme_button_side), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = config.buttonPosition == ButtonPosition.LEFT,
                onClick = { onUpdateConfig(config.copy(buttonPosition = ButtonPosition.LEFT)) },
                label = { Text(stringResource(I18nR.string.cfit_desktop_theme_left)) }
            )
            FilterChip(
                selected = config.buttonPosition == ButtonPosition.RIGHT,
                onClick = { onUpdateConfig(config.copy(buttonPosition = ButtonPosition.RIGHT)) },
                label = { Text(stringResource(I18nR.string.cfit_desktop_theme_right)) }
            )
        }
    }

    HorizontalDivider()

    // Corner Radius
    Text(stringResource(I18nR.string.cfit_desktop_theme_corner_radii, config.cornerRadiusTop.value.toInt()), style = MaterialTheme.typography.bodyMedium)
    val cornerRadiiLabel = stringResource(I18nR.string.cfit_desktop_theme_corner_radii, config.cornerRadiusTop.value.toInt())
    Slider(
        modifier = Modifier.semantics { contentDescription = cornerRadiiLabel },
        value = config.cornerRadiusTop.value,
        onValueChange = { onUpdateConfig(config.copy(cornerRadiusTop = it.dp, cornerRadiusBottom = it.dp)) },
        valueRange = 0f..24f
    )

    // Border Glow Intensity
    Text(stringResource(I18nR.string.cfit_desktop_theme_border_glow, (config.borderGlowIntensity * 100).toInt()), style = MaterialTheme.typography.bodyMedium)
    val borderGlowLabel = stringResource(I18nR.string.cfit_desktop_theme_border_glow, (config.borderGlowIntensity * 100).toInt())
    Slider(
        modifier = Modifier.semantics { contentDescription = borderGlowLabel },
        value = config.borderGlowIntensity,
        onValueChange = { onUpdateConfig(config.copy(borderGlowIntensity = it)) },
        valueRange = 0f..1f
    )

    // Titlebar Opacity
    Text(stringResource(I18nR.string.cfit_desktop_theme_titlebar_opacity, (config.titlebarOpacity * 100).toInt()), style = MaterialTheme.typography.bodyMedium)
    val titlebarOpacityLabel = stringResource(I18nR.string.cfit_desktop_theme_titlebar_opacity, (config.titlebarOpacity * 100).toInt())
    Slider(
        modifier = Modifier.semantics { contentDescription = titlebarOpacityLabel },
        value = config.titlebarOpacity,
        onValueChange = { onUpdateConfig(config.copy(titlebarOpacity = it)) },
        valueRange = 0.2f..1.0f
    )

    // Unison Hover (SierraBreeze)
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = config.unisonHoverEffect, role = Role.Switch) { onUpdateConfig(config.copy(unisonHoverEffect = it)) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(I18nR.string.cfit_desktop_theme_unison), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(I18nR.string.cfit_desktop_theme_unison_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = config.unisonHoverEffect,
            onCheckedChange = null
        )
    }
}

@Composable
private fun CursorThemeTab(
    config: CursorConfig,
    onUpdateConfig: (CursorConfig) -> Unit
) {
    Text(stringResource(I18nR.string.cfit_desktop_theme_cursor_presets), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

    // Preset Chips
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CursorThemePreset.entries.forEach { preset ->
            FilterChip(
                selected = config.preset == preset,
                onClick = { onUpdateConfig(config.copy(preset = preset)) },
                label = { Text(preset.name.replace("_", " "), style = MaterialTheme.typography.labelSmall) }
            )
        }
    }

    HorizontalDivider()

    // Cursor Size
    Text(stringResource(I18nR.string.cfit_desktop_theme_cursor_size, config.size.value.toInt()), style = MaterialTheme.typography.bodyMedium)
    val cursorSizeLabel = stringResource(I18nR.string.cfit_desktop_theme_cursor_size, config.size.value.toInt())
    Slider(
        modifier = Modifier.semantics { contentDescription = cursorSizeLabel },
        value = config.size.value,
        onValueChange = { onUpdateConfig(config.copy(size = it.dp)) },
        valueRange = 24f..48f
    )

    // Neon Glow
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = config.showNeonGlow, role = Role.Switch) { onUpdateConfig(config.copy(showNeonGlow = it)) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(I18nR.string.cfit_desktop_theme_neon), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(I18nR.string.cfit_desktop_theme_neon_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = config.showNeonGlow,
            onCheckedChange = null
        )
    }

    // Click Ripple Pulse
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = config.showClickPulse, role = Role.Switch) { onUpdateConfig(config.copy(showClickPulse = it)) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(I18nR.string.cfit_desktop_theme_ripple), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(I18nR.string.cfit_desktop_theme_ripple_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = config.showClickPulse,
            onCheckedChange = null
        )
    }
}
