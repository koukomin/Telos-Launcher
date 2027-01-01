package de.mm20.launcher2.ui.comms.radio

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.comms.radio.RadioSettings
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference

val LocalRadioUiSettings = staticCompositionLocalOf { RadioSettings.Values() }

/** Scoped to Radio: changing its appearance never changes the launcher or another virtual app. */
@Composable
fun RadioAppearance(values: RadioSettings.Values, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (values.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val colors = when {
        values.theme == "system" -> MaterialTheme.colorScheme
        values.dynamicColors && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    val scheme = if (values.translucent) colors.copy(
        background = colors.background.copy(alpha = 0f),
        surface = colors.surface.copy(alpha = 0f),
        surfaceContainerLow = colors.surfaceContainerLow,
        surfaceContainer = colors.surfaceContainer,
    ) else colors
    CompositionLocalProvider(LocalRadioUiSettings provides values, LocalContentColor provides scheme.onSurface) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content,
        )
    }
}

@Composable
fun RadioSettingsScreen(
    settings: RadioSettings,
    values: RadioSettings.Values,
    checkingUrls: Boolean = false,
    onBack: () -> Unit,
    onUpdateImages: () -> Unit,
    onCheckUrls: () -> Unit = {},
    onImport: () -> Unit,
    onExport: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    PreferenceScreen(
        title = stringResource(I18nR.string.hc_settings),
        onBack = onBack,
    ) {
        item {
            PreferenceCategory {
                Preference(
                    title = stringResource(I18nR.string.preference_theme),
                    controls = {
                        var expanded by remember { mutableStateOf(false) }
                        val options = listOf(
                            "system" to I18nR.string.preference_theme_system,
                            "light" to I18nR.string.preference_theme_light,
                            "dark" to I18nR.string.preference_theme_dark,
                        )
                        Box {
                            TextButton(onClick = { expanded = true }) {
                                Text(stringResource(options.firstOrNull { it.first == values.theme }?.second ?: I18nR.string.preference_theme_system))
                            }
                            TelosDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                options.forEach { (key, title) ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(title)) },
                                        onClick = {
                                            settings.update { it.copy(theme = key) }
                                            expanded = false
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                SwitchPreference(stringResource(I18nR.string.radio_dynamic_colors), value = values.dynamicColors, onValueChanged = { value -> settings.update { it.copy(dynamicColors = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_translucent), value = values.translucent, onValueChanged = { value -> settings.update { it.copy(translucent = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_controls_scroll), value = values.controlsScroll, onValueChanged = { value -> settings.update { it.copy(controlsScroll = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_tap_plays), value = values.tapPlays, onValueChanged = { value -> settings.update { it.copy(tapPlays = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_large_buffer), value = values.largeBuffer, onValueChanged = { value -> settings.update { it.copy(largeBuffer = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_edit_metadata), value = values.editMetadata, onValueChanged = { value -> settings.update { it.copy(editMetadata = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_edit_streams), value = values.editStreamUrls, onValueChanged = { value -> settings.update { it.copy(editStreamUrls = value) } })
                SwitchPreference(stringResource(I18nR.string.radio_auto_images), value = values.updateImages, onValueChanged = { value -> settings.update { it.copy(updateImages = value) } })
                Preference(stringResource(I18nR.string.radio_update_images), onClick = onUpdateImages)
                SwitchPreference(
                    title = stringResource(I18nR.string.radio_auto_check_urls),
                    summary = stringResource(I18nR.string.radio_auto_check_urls_summary),
                    value = values.autoCheckUrls,
                    onValueChanged = { enabled ->
                        settings.update { it.copy(autoCheckUrls = enabled) }
                        de.mm20.launcher2.comms.media.StreamUrlCheckWorker.syncSchedule(context, forceUpdate = true)
                    },
                )
                if (values.autoCheckUrls) {
                    Preference(
                        title = stringResource(I18nR.string.media_url_check_interval),
                        controls = {
                            var expanded by remember { mutableStateOf(false) }
                            val intervals = listOf(3, 6, 12, 24)
                            Box {
                                TextButton(onClick = { expanded = true }) {
                                    Text(stringResource(I18nR.string.media_url_check_every_hours, values.urlCheckIntervalHours))
                                }
                                TelosDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    intervals.forEach { hours ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(I18nR.string.media_url_check_every_hours, hours)) },
                                            onClick = {
                                                settings.update { it.copy(urlCheckIntervalHours = hours) }
                                                de.mm20.launcher2.comms.media.StreamUrlCheckWorker.syncSchedule(context, forceUpdate = true)
                                                expanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
                val lastCheckSummary = when {
                    checkingUrls -> stringResource(I18nR.string.media_url_check_running)
                    values.lastUrlCheckAt > 0L -> {
                        val rel = android.text.format.DateUtils.getRelativeTimeSpanString(
                            values.lastUrlCheckAt,
                            System.currentTimeMillis(),
                            android.text.format.DateUtils.MINUTE_IN_MILLIS,
                        ).toString()
                        if (values.lastUrlCheckUpdated > 0) {
                            stringResource(I18nR.string.media_url_check_last_updated, rel, values.lastUrlCheckUpdated)
                        } else {
                            stringResource(I18nR.string.media_url_check_last, rel)
                        }
                    }
                    else -> null
                }
                Preference(
                    title = stringResource(I18nR.string.radio_check_urls_now),
                    summary = lastCheckSummary,
                    enabled = !checkingUrls,
                    onClick = onCheckUrls,
                )
            }
        }
        item {
            PreferenceCategory {
                Preference(stringResource(I18nR.string.hc_import_playlist_m3u_pls), onClick = onImport)
                Preference(stringResource(I18nR.string.hc_export_playlist_m3u), onClick = onExport)
                Preference(stringResource(I18nR.string.hc_back_up_collection), summary = stringResource(I18nR.string.radio_backup_images), onClick = onBackup)
                Preference(stringResource(I18nR.string.hc_restore_backup), onClick = onRestore)
            }
        }
    }
}
