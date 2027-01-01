package de.mm20.launcher2.ui.keyboard

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.services.speech.OfflineSttModelManager
import de.mm20.launcher2.services.speech.SttModelStatus

@Composable
fun TelosKeyboardSettingsScreen() {
    val context = LocalContext.current

    TelosAppScaffold(
        title = stringResource(I18nR.string.settings_keyboard),
        subtitle = stringResource(I18nR.string.keyboard_settings_category),
        accentColor = TelosCyber.NeonCyan,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            TelosCyberSectionLabel(
                stringResource(I18nR.string.keyboard_enable_title),
                accent = TelosCyber.NeonGreen,
            )

            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .telosTechSurface(
                            borderColor = TelosCyber.NeonCyan,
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

            PreferenceCategory(title = stringResource(I18nR.string.keyboard_settings_category)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.keyboard_incognito_title),
                    summary = stringResource(I18nR.string.preference_private_keyboard_summary),
                    value = TelosKeyboardState.isIncognitoMode,
                    onValueChanged = { TelosKeyboardState.isIncognitoMode = it },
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

            TelosCyberSectionLabel(
                stringResource(I18nR.string.keyboard_stt_models_title),
                accent = TelosCyber.NeonCyan,
            )

            val sttManager = org.koin.compose.koinInject<OfflineSttModelManager>()
            val modelStates by sttManager.modelStates.collectAsStateWithLifecycle(emptyMap())
            var searchQuery by remember { mutableStateOf("") }
            var pendingDeleteModel by remember { mutableStateOf<Pair<String, String>?>(null) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .telosTechSurface(
                        borderColor = TelosCyber.NeonCyan,
                        shape = RoundedCornerShape(18.dp),
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "100% On-Device Offline Speech-to-Text",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Download lightweight language models for offline dictation with zero base-APK size bloat and full F-Droid privacy.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                androidx.compose.material3.OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search 35+ Supported Languages") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                val filteredLangs = remember(searchQuery) {
                    OfflineSttModelManager.SUPPORTED_LANGUAGES.filter { lang ->
                        val info = OfflineSttModelManager.getModelInfo(lang) ?: return@filter false
                        info.name.contains(searchQuery, ignoreCase = true) || lang.contains(searchQuery, ignoreCase = true)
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
                    for (langCode in filteredLangs.take(12)) {
                        val info = OfflineSttModelManager.getModelInfo(langCode) ?: continue
                        val isInstalled = remember(modelStates[langCode]) { sttManager.isModelInstalled(langCode) }
                        val currentState = modelStates[langCode]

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
                                    text = "${info.name} (${langCode.uppercase()})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        isInstalled -> stringResource(I18nR.string.keyboard_stt_ready)
                                        currentState?.status == SttModelStatus.Downloading -> stringResource(I18nR.string.keyboard_stt_downloading_pct, currentState.progress * 100f)
                                        currentState?.status == SttModelStatus.Verifying -> stringResource(I18nR.string.keyboard_stt_verifying)
                                        currentState?.status == SttModelStatus.Error -> stringResource(I18nR.string.keyboard_stt_error, currentState.error.orEmpty())
                                        else -> stringResource(I18nR.string.keyboard_stt_size)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isInstalled) TelosCyber.NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (isInstalled) {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { pendingDeleteModel = langCode to info.name }
                                ) {
                                    Text(stringResource(I18nR.string.hc_delete), color = TelosCyber.NeonMagenta)
                                }
                            } else {
                                Button(
                                    enabled = currentState?.status != SttModelStatus.Downloading,
                                    onClick = {
                                        scope.launch {
                                            sttManager.downloadModel(langCode)
                                        }
                                    }
                                ) {
                                    Text(stringResource(if (currentState?.status == SttModelStatus.Downloading) I18nR.string.dl_state_downloading else I18nR.string.dl_t_download_button))
                                }
                            }
                        }
                    }
                }
            }

            pendingDeleteModel?.let { (langCode, modelName) ->
                androidx.compose.material3.AlertDialog(
                    containerColor = de.mm20.launcher2.ui.component.virtualAppPopup(),
                    onDismissRequest = { pendingDeleteModel = null },
                    title = { Text(stringResource(I18nR.string.hc_delete)) },
                    text = { Text(modelName) },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { pendingDeleteModel = null; sttManager.deleteModel(langCode) }) { Text(stringResource(I18nR.string.hc_delete), color = MaterialTheme.colorScheme.error) } },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { pendingDeleteModel = null }) { Text(stringResource(I18nR.string.hc_cancel)) } },
                )
            }

            TelosCyberSectionLabel(
                stringResource(I18nR.string.keyboard_look_category),
                accent = TelosCyber.NeonMagenta,
            )
            androidx.compose.runtime.LaunchedEffect(Unit) { TelosKeyboardAppearance.load(context) }
            PreferenceCategory(title = stringResource(I18nR.string.keyboard_look_category)) {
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
                                TelosKeyboardAppearance.save(context)
                            },
                            label = { Text(stringResource(title)) },
                        )
                    }
                }
                Text(
                    stringResource(I18nR.string.keyboard_accent_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TelosKeyboardAppearance.accentSwatches.forEach { argb ->
                        val selected = TelosKeyboardAppearance.accentArgb == argb
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable {
                                    TelosKeyboardAppearance.accentArgb = argb
                                    TelosKeyboardAppearance.save(context)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(androidx.compose.ui.graphics.Color(argb.toULong())),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Text("✓", color = androidx.compose.ui.graphics.Color.Black)
                                }
                            }
                        }
                    }
                }
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.keyboard_scale_title),
                    value = TelosKeyboardAppearance.keyboardScale,
                    min = 0.8f,
                    max = 1.35f,
                    step = 0.05f,
                    onValueChanged = {
                        TelosKeyboardAppearance.keyboardScale = it
                        TelosKeyboardAppearance.save(context)
                    },
                    label = { v -> Text("%.0f%%".format(v * 100f)) },
                )
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.keyboard_key_height_title),
                    value = TelosKeyboardAppearance.keyHeightDp,
                    min = 44f,
                    max = 72f,
                    step = 2f,
                    onValueChanged = {
                        TelosKeyboardAppearance.keyHeightDp = it
                        TelosKeyboardAppearance.save(context)
                    },
                    label = { v -> Text("%.0f dp".format(v)) },
                )
                de.mm20.launcher2.ui.component.preferences.SliderPreference(
                    title = stringResource(I18nR.string.keyboard_key_font_title),
                    value = TelosKeyboardAppearance.keyFontSp,
                    min = 14f,
                    max = 26f,
                    step = 1f,
                    onValueChanged = {
                        TelosKeyboardAppearance.keyFontSp = it
                        TelosKeyboardAppearance.save(context)
                    },
                    label = { v -> Text("%.0f sp".format(v)) },
                )
                SwitchPreference(
                    title = "Show Key Borders",
                    summary = "Draw outlines around individual keys like classic keyboards",
                    value = TelosKeyboardAppearance.showKeyBorders,
                    onValueChanged = {
                        TelosKeyboardAppearance.showKeyBorders = it
                        TelosKeyboardAppearance.save(context)
                    }
                )
                SwitchPreference(
                    title = "Show Number Row",
                    summary = "Display a dedicated 1-0 number row above the keyboard",
                    value = TelosKeyboardAppearance.showNumberRow,
                    onValueChanged = {
                        TelosKeyboardAppearance.showNumberRow = it
                        TelosKeyboardAppearance.save(context)
                    }
                )
                SwitchPreference(
                    title = "Show Symbol Hints",
                    summary = "Show secondary number and symbol labels on key corners",
                    value = TelosKeyboardAppearance.showSymbolHints,
                    onValueChanged = {
                        TelosKeyboardAppearance.showSymbolHints = it
                        TelosKeyboardAppearance.save(context)
                    }
                )
            }
        }
    }
}
