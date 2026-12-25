package de.mm20.launcher2.ui.apps

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.freeze.CustomHardeningPresetsStore
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.preferences.TelosTabLockSpec
import de.mm20.launcher2.ui.component.preferences.telosAppStandardSettingsItems
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.freeze.FreezeSettingsRoute
import de.mm20.launcher2.ui.system.CustomPresetEditorSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object AppsSettingsRoute : NavKey

@Composable
fun AppsSettingsScreen() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    val customPresetsStore: CustomHardeningPresetsStore = koinInject()
    val freezeManager: FreezeManager = koinInject()
    val freezeSettings: FreezeSettings = koinInject()
    val newAppPrompt by customPresetsStore.newAppPromptEnabled.collectAsStateWithLifecycle()
    val customPresets by customPresetsStore.presets.collectAsStateWithLifecycle()
    var showCreatePreset by remember { mutableStateOf(false) }

    val exportPolicyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val payload = customPresetsStore.exportPolicySnapshotJson(freezeManager, freezeSettings)
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                context.getString(if (ok) I18nR.string.hc_done else I18nR.string.hc_failed_try_again),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val importPolicyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull() ?: return@withContext null
                customPresetsStore.importPolicySnapshotJson(text, freezeManager, freezeSettings)
            }
            val msg = if (result != null) {
                context.getString(I18nR.string.apps_policy_imported, result.presetsImported, result.frozenRestored)
            } else {
                context.getString(I18nR.string.hc_failed_try_again)
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    PreferenceScreen(
        title = stringResource(I18nR.string.hc_apps),
    ) {
        telosAppStandardSettingsItems(
            fontAppKey = "apps",
            lockAppId = "apps",
            tabLocks = {
                listOf(
                    TelosTabLockSpec(
                        tabId = "apps:work",
                        title = stringResource(I18nR.string.apps_profile_work),
                    ),
                    TelosTabLockSpec(
                        tabId = "apps:private",
                        title = stringResource(I18nR.string.apps_profile_private),
                    ),
                    TelosTabLockSpec(
                        tabId = "apps:clone",
                        title = stringResource(I18nR.string.apps_profile_clone),
                    ),
                )
            },
        )
        item(key = "apps_freeze_settings") {
            PreferenceCategory(
                title = stringResource(I18nR.string.preference_screen_freeze),
            ) {
                Preference(
                    title = stringResource(I18nR.string.preference_screen_freeze),
                    summary = stringResource(I18nR.string.preference_freeze_dashboard_summary),
                    icon = BaseR.drawable.ac_unit_24px,
                    onClick = { backStack.add(FreezeSettingsRoute) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.apps_settings_new_app_prompt),
                    summary = stringResource(I18nR.string.apps_settings_new_app_prompt_summary),
                    icon = BaseR.drawable.lock_24px,
                    value = newAppPrompt,
                    onValueChanged = { customPresetsStore.setNewAppPromptEnabled(it) },
                )
            }
        }
        item(key = "apps_custom_presets") {
            PreferenceCategory(
                title = stringResource(I18nR.string.apps_custom_presets_title),
            ) {
                customPresets.forEach { preset ->
                    Preference(
                        title = preset.name,
                        summary = buildList {
                            if (preset.freeze) add(stringResource(I18nR.string.apps_batch_freeze))
                            preset.standbyBucket?.let { add(it) }
                            if (preset.blockWifi || preset.blockMobile || preset.blockBackground) {
                                add(stringResource(I18nR.string.net_hub_cat_firewall))
                            }
                            if (preset.deniedAppOps.isNotEmpty()) add("${preset.deniedAppOps.size} AppOps")
                        }.joinToString(" · "),
                        icon = BaseR.drawable.tune_24px,
                        controls = {
                            IconButton(onClick = { customPresetsStore.delete(preset.id) }) {
                                Icon(
                                    painter = painterResource(BaseR.drawable.delete_24px),
                                    contentDescription = stringResource(I18nR.string.hc_remove),
                                )
                            }
                        },
                    )
                }
                Preference(
                    title = stringResource(I18nR.string.apps_custom_preset_create),
                    icon = BaseR.drawable.tune_24px,
                    onClick = { showCreatePreset = true },
                )
            }
        }
        item(key = "apps_policy_backup") {
            PreferenceCategory(
                title = stringResource(I18nR.string.apps_policy_backup_category),
            ) {
                Preference(
                    title = stringResource(I18nR.string.apps_policy_export),
                    summary = stringResource(I18nR.string.apps_policy_export_summary),
                    icon = BaseR.drawable.file_save_24px,
                    onClick = { exportPolicyLauncher.launch("telos_apps_policy.json") },
                )
                Preference(
                    title = stringResource(I18nR.string.apps_policy_import),
                    summary = stringResource(I18nR.string.apps_policy_import_summary),
                    icon = BaseR.drawable.settings_backup_restore_24px,
                    onClick = { importPolicyLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                )
            }
        }
    }

    if (showCreatePreset) {
        CustomPresetEditorSheet(
            onSave = { preset ->
                customPresetsStore.save(preset)
                showCreatePreset = false
                Toast.makeText(context, context.getString(I18nR.string.apps_custom_preset_saved), Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showCreatePreset = false },
        )
    }
}
