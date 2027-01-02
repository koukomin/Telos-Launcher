package de.mm20.launcher2.ui.keyboard

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import android.content.Context
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import java.util.Locale
import java.text.NumberFormat
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.services.speech.OfflineSttModelManager
import de.mm20.launcher2.services.speech.SttModelStatus

@Composable
private fun KeyboardSettingsSectionLabel(text: String, accent: Color) {
    Text(
        text = text,
        color = readableTechTextColor(
            MaterialTheme.colorScheme.surface,
            accent,
            MaterialTheme.colorScheme.onSurface,
        ),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(vertical = 4.dp).semantics { heading() },
    )
}

@Composable
fun TelosKeyboardSettingsScreen() {
    val context = LocalContext.current

    TelosAppScaffold(
        title = stringResource(I18nR.string.settings_keyboard),
        subtitle = stringResource(I18nR.string.keyboard_settings_category),
        accentColor = telosAccentFor(0),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var appearanceLoaded by remember(context) { mutableStateOf(false) }
            val appearanceSaver = remember(context, scope) { KeyboardAppearanceSaver(context, scope) }
            LaunchedEffect(context) {
                TelosKeyboardAppearance.load(context)
                appearanceLoaded = true
            }
            DisposableEffect(appearanceSaver) {
                onDispose { appearanceSaver.flush() }
            }

            KeyboardSettingsSectionLabel(
                stringResource(I18nR.string.keyboard_enable_title),
                accent = telosAccentFor(1),
            )

            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .telosTechSurface(
                            borderColor = telosAccentFor(0),
                            shape = RoundedCornerShape(18.dp),
                        )
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(I18nR.string.keyboard_enable_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(I18nR.string.keyboard_enable_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                ) {
                    Text(stringResource(I18nR.string.keyboard_enable_action))
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        context
                            .getSystemService(
                                android.view.inputmethod.InputMethodManager::class.java
                            )
                            ?.showInputMethodPicker()
                    }
                ) {
                    Text(stringResource(I18nR.string.keyboard_choose_action))
                }
            }


            KeyboardSettingsSectionLabel(
                stringResource(I18nR.string.kbgbc_section_languages),
                accent = telosAccentFor(1),
            )

            var keyboardLanguage by remember { mutableStateOf(KeyboardLanguagePreferences.active(context)) }
            var showKeyboardLanguages by remember { mutableStateOf(false) }
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { showKeyboardLanguages = true }) {
                    Text(stringResource(I18nR.string.preference_language) + ": " + keyboardLanguage.label)
                }
                KeyboardLanguageMenu(
                    expanded = showKeyboardLanguages,
                    onDismiss = { showKeyboardLanguages = false },
                    onSelect = {
                        KeyboardLanguagePreferences.select(context, it)
                        keyboardLanguage = it
                    },
                    onPickSystemKeyboard = {
                        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showInputMethodPicker()
                    },
                )
            }

            KeyboardSettingsSectionLabel(
                stringResource(I18nR.string.keyboard_stt_models_title),
                accent = telosAccentFor(0),
            )

            val sttManager = org.koin.compose.koinInject<OfflineSttModelManager>()
            val modelStates by sttManager.modelStates.collectAsStateWithLifecycle()
            val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
            var searchQuery by remember { mutableStateOf("") }
            var pendingDeleteModel by remember { mutableStateOf<Pair<String, String>?>(null) }
            var deleteError by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .telosTechSurface(
                        borderColor = telosAccentFor(0),
                        shape = RoundedCornerShape(18.dp),
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(I18nR.string.kbui_settings_stt_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(I18nR.string.kbui_settings_stt_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                androidx.compose.material3.OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(stringResource(I18nR.string.kbui_settings_stt_search, OfflineSttModelManager.SUPPORTED_LANGUAGES.size)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                val filteredLangs = remember(searchQuery, locale) {
                    OfflineSttModelManager.SUPPORTED_LANGUAGES.filter { lang ->
                        OfflineSttModelManager.getModelInfo(lang) ?: return@filter false
                        Locale.forLanguageTag(lang).getDisplayName(locale).contains(searchQuery, ignoreCase = true) || lang.contains(searchQuery, ignoreCase = true)
                    }
                }

                if (filteredLangs.isEmpty()) Text(
                    stringResource(I18nR.string.od_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (langCode in filteredLangs) {
                        val info = OfflineSttModelManager.getModelInfo(langCode) ?: continue
                        key(langCode) {
                            val currentState = modelStates[langCode]
                            val displayName = Locale.forLanguageTag(langCode).getDisplayName(locale).ifBlank { info.name }
                            val cancellable = currentState?.status == SttModelStatus.Downloading ||
                                currentState?.status == SttModelStatus.Verifying
                            val busy = cancellable || currentState?.status == SttModelStatus.Cancelling ||
                                currentState?.status == SttModelStatus.Installing
                            val isInstalled = remember(langCode, currentState) { sttManager.isModelInstalled(langCode) }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(I18nR.string.kbui_settings_stt_language, displayName, langCode.uppercase(Locale.ROOT)),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = when {
                                            currentState?.status == SttModelStatus.Downloading -> stringResource(I18nR.string.keyboard_stt_downloading_pct, currentState.progress * 100f)
                                            currentState?.status == SttModelStatus.Verifying -> stringResource(I18nR.string.keyboard_stt_verifying)
                                            currentState?.status == SttModelStatus.Cancelling -> stringResource(I18nR.string.kbui_settings_stt_cancelling)
                                            currentState?.status == SttModelStatus.Installing -> stringResource(I18nR.string.kbui_settings_stt_installing)
                                            currentState?.status == SttModelStatus.Error -> stringResource(I18nR.string.keyboard_stt_error, currentState.error.orEmpty())
                                            isInstalled -> stringResource(I18nR.string.keyboard_stt_ready)
                                            else -> stringResource(I18nR.string.kbui_settings_stt_estimated_size, NumberFormat.getNumberInstance(locale).format(info.estimatedSizeBytes / 1_000_000L))
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (currentState?.status == SttModelStatus.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (currentState?.status == SttModelStatus.Downloading) {
                                        LinearProgressIndicator(
                                            progress = { currentState.progress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else if (busy) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                }

                                if (isInstalled && !busy) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { deleteError = false; pendingDeleteModel = langCode to displayName }
                                    ) {
                                        Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error)
                                    }
                                } else {
                                    Button(
                                        enabled = !busy || cancellable,
                                        onClick = {
                                            if (cancellable) {
                                                sttManager.cancelDownload(langCode)
                                            } else {
                                                scope.launch { sttManager.downloadModel(langCode) }
                                            }
                                        }
                                    ) {
                                        Text(stringResource(when (currentState?.status) {
                                            SttModelStatus.Downloading, SttModelStatus.Verifying -> I18nR.string.hc_cancel
                                            SttModelStatus.Cancelling -> I18nR.string.kbui_settings_stt_cancelling
                                            SttModelStatus.Installing -> I18nR.string.kbui_settings_stt_installing
                                            SttModelStatus.Error -> I18nR.string.hc_retry
                                            else -> I18nR.string.dl_t_download_button
                                        }))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (deleteError) {
                Text(stringResource(I18nR.string.kbui_settings_stt_delete_failed), color = MaterialTheme.colorScheme.error)
            }
            pendingDeleteModel?.let { (langCode, modelName) ->
                androidx.compose.material3.AlertDialog(
                    containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
                    onDismissRequest = { pendingDeleteModel = null },
                    title = { Text(stringResource(I18nR.string.hc_delete)) },
                    text = { Text(modelName) },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { pendingDeleteModel = null; deleteError = !sttManager.deleteModel(langCode) }) { Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error) } },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { pendingDeleteModel = null }) { Text(stringResource(I18nR.string.hc_cancel)) } },
                )
            }


            KeyboardSettingsSectionLabel(
                stringResource(I18nR.string.kbgbc_section_preferences),
                accent = telosAccentFor(0),
            )
            if (!appearanceLoaded) {
                CircularProgressIndicator()
            } else PreferenceCategory(title = stringResource(I18nR.string.kbgbc_section_preferences)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_suggestions_title),
                    summary = stringResource(I18nR.string.kbgbc_suggestions_summary),
                    value = TelosKeyboardAppearance.suggestionsEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.suggestionsEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_autocorrect_title),
                    summary = stringResource(I18nR.string.kbgbc_autocorrect_summary),
                    value = TelosKeyboardAppearance.autocorrectEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.autocorrectEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_glide_title),
                    summary = stringResource(I18nR.string.kbgbc_glide_summary),
                    value = TelosKeyboardAppearance.glideEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.glideEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_glide_trail_title),
                    summary = stringResource(I18nR.string.kbgbc_glide_trail_summary),
                    value = TelosKeyboardAppearance.glideTrailEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.glideTrailEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_key_preview_title),
                    summary = stringResource(I18nR.string.kbgbc_key_preview_summary),
                    value = TelosKeyboardAppearance.keyPreviewEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.keyPreviewEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbui_settings_number_row),
                    summary = stringResource(I18nR.string.kbui_settings_number_row_summary),
                    value = TelosKeyboardAppearance.showNumberRow,
                    onValueChanged = {
                        TelosKeyboardAppearance.showNumberRow = it
                        appearanceSaver.saveNow()
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbui_settings_symbol_hints),
                    summary = stringResource(I18nR.string.kbui_settings_symbol_hints_summary),
                    value = TelosKeyboardAppearance.showSymbolHints,
                    onValueChanged = {
                        TelosKeyboardAppearance.showSymbolHints = it
                        appearanceSaver.saveNow()
                    }
                )
                Text(
                    stringResource(I18nR.string.kbui_one_handed),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { heading() },
                )
                Text(
                    stringResource(I18nR.string.kbgbc_one_handed_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val sides = listOf(
                        OneHandedSide.Off to I18nR.string.kbgbc_one_handed_off,
                        OneHandedSide.Left to I18nR.string.kbgbc_one_handed_left,
                        OneHandedSide.Right to I18nR.string.kbgbc_one_handed_right,
                    )
                    sides.forEach { (side, title) ->
                        FilterChip(
                            selected = TelosKeyboardAppearance.oneHandedSide == side,
                            onClick = {
                                TelosKeyboardAppearance.oneHandedSide = side
                                TelosKeyboardState.oneHandedSide = side
                                appearanceSaver.saveNow()
                            },
                            label = { Text(stringResource(title)) },
                        )
                    }
                }
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_haptics_title),
                    summary = stringResource(I18nR.string.kbgbc_haptics_summary),
                    value = TelosKeyboardAppearance.hapticsEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.hapticsEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.kbgbc_haptic_strength_title),
                    value = TelosKeyboardAppearance.hapticStrength,
                    min = 0f,
                    max = 1f,
                    step = 0.05f,
                    onValueChange = {
                        TelosKeyboardAppearance.hapticStrength = it
                        appearanceSaver.schedule()
                    },
                    onValueChanged = {
                        TelosKeyboardAppearance.hapticStrength = it
                        appearanceSaver.saveNow()
                    },
                    label = { v -> Text(NumberFormat.getPercentInstance(locale).format(v.toDouble())) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_key_sound_title),
                    summary = stringResource(I18nR.string.kbgbc_key_sound_summary),
                    value = TelosKeyboardAppearance.keySoundEnabled,
                    onValueChanged = {
                        TelosKeyboardAppearance.keySoundEnabled = it
                        appearanceSaver.saveNow()
                    }
                )
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.kbgbc_key_sound_volume_title),
                    value = TelosKeyboardAppearance.keySoundVolume,
                    min = 0f,
                    max = 1f,
                    step = 0.05f,
                    onValueChange = {
                        TelosKeyboardAppearance.keySoundVolume = it
                        appearanceSaver.schedule()
                    },
                    onValueChanged = {
                        TelosKeyboardAppearance.keySoundVolume = it
                        appearanceSaver.saveNow()
                    },
                    label = { v -> Text(NumberFormat.getPercentInstance(locale).format(v.toDouble())) },
                )
            }

            KeyboardSettingsSectionLabel(
                stringResource(I18nR.string.kbgbc_section_theme),
                accent = telosAccentFor(2),
            )
            if (!appearanceLoaded) {
                CircularProgressIndicator()
            } else PreferenceCategory(title = stringResource(I18nR.string.kbgbc_section_theme)) {
                Text(
                    stringResource(I18nR.string.preference_theme),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val themes = listOf(
                        KeyboardTheme.System to I18nR.string.preference_value_system_default,
                        KeyboardTheme.Light to I18nR.string.preference_theme_light,
                        KeyboardTheme.Dark to I18nR.string.preference_theme_dark,
                        KeyboardTheme.Telos to I18nR.string.desktop_icons_source_telos,
                    )
                    themes.forEach { (theme, title) ->
                        FilterChip(
                            selected = TelosKeyboardAppearance.theme == theme,
                            onClick = {
                                TelosKeyboardAppearance.theme = theme
                                appearanceSaver.saveNow()
                            },
                            label = { Text(stringResource(title)) },
                        )
                    }
                }
                SwitchPreference(
                    title = stringResource(I18nR.string.kbgbc_dynamic_color_title),
                    summary = stringResource(I18nR.string.kbgbc_dynamic_color_summary),
                    value = TelosKeyboardAppearance.dynamicColor,
                    onValueChanged = {
                        TelosKeyboardAppearance.dynamicColor = it
                        appearanceSaver.saveNow()
                    }
                )
                Text(
                    stringResource(I18nR.string.keyboard_accent_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TelosKeyboardAppearance.accentSwatches.forEach { argb ->
                        val selected = TelosKeyboardAppearance.accentArgb == argb
                        val swatch = Color(argb.toInt())
                        val colorName = stringResource(when (argb) {
                            0xFF00F0FFL -> I18nR.string.kbui_settings_color_cyan
                            0xFF00E676L -> I18nR.string.kbui_settings_color_green
                            0xFFFF007FL -> I18nR.string.kbui_settings_color_pink
                            0xFFFF9100L -> I18nR.string.kbui_settings_color_orange
                            0xFFFFFFFFL -> I18nR.string.kbui_settings_color_white
                            0xFF82B1FFL -> I18nR.string.kbui_settings_color_blue
                            0xFFFF5252L -> I18nR.string.kbui_settings_color_red
                            0xFFD500F9L -> I18nR.string.kbui_settings_color_violet
                            else -> I18nR.string.keyboard_accent_title
                        })
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        TelosKeyboardAppearance.accentArgb = argb
                                        appearanceSaver.saveNow()
                                    },
                                )
                                .semantics { contentDescription = colorName },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(swatch),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Text(
                                        "✓",
                                        color = if (swatch.luminance() > 0.179f) Color.Black else Color.White,
                                        modifier = Modifier.clearAndSetSemantics { },
                                    )
                                }
                            }
                        }
                    }
                }
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.keyboard_scale_title),
                    value = TelosKeyboardAppearance.keyboardScale,
                    min = TelosKeyboardAppearance.SCALE_MIN,
                    max = TelosKeyboardAppearance.SCALE_MAX,
                    step = 0.05f,
                    onValueChange = {
                        TelosKeyboardAppearance.keyboardScale = it
                        appearanceSaver.schedule()
                    },
                    onValueChanged = {
                        TelosKeyboardAppearance.keyboardScale = it
                        appearanceSaver.saveNow()
                    },
                    label = { v -> Text(NumberFormat.getPercentInstance(locale).format(v.toDouble())) },
                )
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.keyboard_key_height_title),
                    value = TelosKeyboardAppearance.keyHeightDp,
                    min = TelosKeyboardAppearance.KEY_HEIGHT_MIN,
                    max = TelosKeyboardAppearance.KEY_HEIGHT_MAX,
                    step = 2f,
                    onValueChange = {
                        TelosKeyboardAppearance.keyHeightDp = it
                        appearanceSaver.schedule()
                    },
                    onValueChanged = {
                        TelosKeyboardAppearance.keyHeightDp = it
                        appearanceSaver.saveNow()
                    },
                    label = { v -> Text(stringResource(I18nR.string.kbui_settings_dp, NumberFormat.getIntegerInstance(locale).format(v.toDouble()))) },
                )
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.keyboard_key_font_title),
                    value = TelosKeyboardAppearance.keyFontSp,
                    min = TelosKeyboardAppearance.KEY_FONT_MIN,
                    max = TelosKeyboardAppearance.KEY_FONT_MAX,
                    step = 1f,
                    onValueChange = {
                        TelosKeyboardAppearance.keyFontSp = it
                        appearanceSaver.schedule()
                    },
                    onValueChanged = {
                        TelosKeyboardAppearance.keyFontSp = it
                        appearanceSaver.saveNow()
                    },
                    label = { v -> Text(stringResource(I18nR.string.kbui_settings_sp, NumberFormat.getIntegerInstance(locale).format(v.toDouble()))) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.kbui_settings_borders),
                    summary = stringResource(I18nR.string.kbui_settings_borders_summary),
                    value = TelosKeyboardAppearance.showKeyBorders,
                    onValueChanged = {
                        TelosKeyboardAppearance.showKeyBorders = it
                        appearanceSaver.saveNow()
                    }
                )
                Text(
                    stringResource(I18nR.string.kbgbc_height_presets_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { heading() },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val presets = listOf(
                        Triple(I18nR.string.kbgbc_height_compact, 0.85f, 46f),
                        Triple(I18nR.string.kbgbc_height_default, TelosKeyboardAppearance.DEFAULT_SCALE, TelosKeyboardAppearance.DEFAULT_KEY_HEIGHT),
                        Triple(I18nR.string.kbgbc_height_large, 1.15f, 60f),
                    )
                    presets.forEach { (title, presetScale, presetHeight) ->
                        FilterChip(
                            selected = TelosKeyboardAppearance.keyboardScale == presetScale &&
                                TelosKeyboardAppearance.keyHeightDp == presetHeight,
                            onClick = {
                                TelosKeyboardAppearance.keyboardScale = presetScale
                                TelosKeyboardAppearance.keyHeightDp = presetHeight
                                appearanceSaver.saveNow()
                            },
                            label = { Text(stringResource(title)) },
                        )
                    }
                }
                KeyboardSettingsPreview(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        TelosKeyboardAppearance.resetAppearance()
                        appearanceSaver.saveNow()
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(stringResource(I18nR.string.kbgbc_reset_appearance))
                }
            }

            KeyboardSettingsSectionLabel(
                stringResource(I18nR.string.kbgbc_section_advanced),
                accent = telosAccentFor(0),
            )
            PreferenceCategory(title = stringResource(I18nR.string.kbgbc_section_advanced)) {
                // Canonical owner: DataStore searchBar.privateKeyboard (same key as
                // Settings > Search > Private keyboard). No in-memory-only toggle.
                val searchUiSettings =
                    org.koin.compose.koinInject<de.mm20.launcher2.preferences.ui.SearchUiSettings>()
                val privateKeyboard by searchUiSettings.privateKeyboard
                    .collectAsStateWithLifecycle(initialValue = null)
                SwitchPreference(
                    title = stringResource(I18nR.string.keyboard_incognito_title),
                    summary = stringResource(I18nR.string.preference_private_keyboard_summary),
                    value = privateKeyboard != false,
                    enabled = privateKeyboard != null,
                    onValueChanged = searchUiSettings::setPrivateKeyboard,
                )
                
                val suggestOtpInt = de.mm20.launcher2.ui.component.rememberPersistentUiState("keyboard_suggest_otp", 1)
                SwitchPreference(
                    title = stringResource(I18nR.string.keyboard_suggest_otp_title),
                    summary = stringResource(I18nR.string.keyboard_suggest_otp_summary),
                    value = suggestOtpInt.value == 1,
                    onValueChanged = { suggestOtpInt.value = if (it) 1 else 0 },
                )
                val keyboardVault = org.koin.compose.koinInject<de.mm20.launcher2.keepasstl.KeepassKeyboardBridge>()
                var vaultSuggestions by remember { mutableStateOf(keyboardVault.enabled) }
                SwitchPreference(
                    title = stringResource(I18nR.string.keyboard_vault_suggestions),
                    summary = stringResource(I18nR.string.keyboard_vault_summary),
                    value = vaultSuggestions,
                    onValueChanged = {
                        keyboardVault.setEnabled(it)
                        vaultSuggestions = it
                    },
                )
            }


        }
    }
}



/**
 * Live miniature of the keyboard so theme, borders, number row, height and
 * font changes are visible without leaving settings. Decorative for
 * accessibility: one description instead of a row of fake keys.
 */
@Composable
private fun KeyboardSettingsPreview(modifier: Modifier = Modifier) {
    val look = TelosKeyboardAppearance
    val description = stringResource(I18nR.string.kbgbc_preview_description)
    KeyboardVisualTheme {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(6.dp)
                .clearAndSetSemantics { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(KeyboardChrome.verticalSpacing),
        ) {
            if (look.showNumberRow) {
                PreviewKeyRow(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"))
            }
            PreviewKeyRow(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"))
            PreviewKeyRow(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(KeyboardChrome.keyShape)
                    .background(look.accent.copy(alpha = 0.45f)),
            )
        }
    }
}

@Composable
private fun PreviewKeyRow(keys: List<String>) {
    val look = TelosKeyboardAppearance
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing),
    ) {
        keys.forEach { key ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.keyShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .then(
                        if (look.showKeyBorders) {
                            Modifier.border(
                                BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                KeyboardChrome.keyShape,
                            )
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = key,
                    fontSize = look.scaledFontSp().sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// Drag updates are visible immediately, but persistence is coalesced.
// Final slider commits and disposal flush any unsaved value.
private class KeyboardAppearanceSaver(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private var pending: Job? = null

    fun schedule() {
        pending?.cancel()
        pending = scope.launch {
            delay(250)
            pending = null
            TelosKeyboardAppearance.save(appContext)
        }
    }

    fun saveNow() {
        pending?.cancel()
        pending = null
        TelosKeyboardAppearance.save(appContext)
    }

    fun flush() {
        if (pending != null) saveNow()
    }
}
