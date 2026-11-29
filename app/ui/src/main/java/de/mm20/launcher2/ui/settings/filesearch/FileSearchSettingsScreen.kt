package de.mm20.launcher2.ui.settings.filesearch
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.PendingIntent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.accounts.AccountType
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.ktx.sendWithBackgroundPermission
import de.mm20.launcher2.plugin.PluginState
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.VirtualAppLockPreference
import de.mm20.launcher2.ui.component.preferences.VirtualAppTabLockPreference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.serialization.Serializable

@Serializable
data object FileSearchSettingsRoute: NavKey

@Serializable
data object ExcludedFoldersSettingsRoute: NavKey

@Composable
fun FileSearchSettingsScreen() {
    val viewModel: FileSearchSettingsScreenVM = viewModel()
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(null) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.onResume()
        }
    }

    val plugins by viewModel.availablePlugins.collectAsStateWithLifecycle(
        emptyList(),
        minActiveState = Lifecycle.State.RESUMED,
    )
    val enabledPlugins by viewModel.enabledPlugins.collectAsStateWithLifecycle(null)

    val loading by viewModel.loading
    PreferenceScreen(title = stringResource(I18nR.string.preference_search_files)) {
        item {
            PreferenceCategory(title = stringResource(I18nR.string.preference_password_protection)) {
                VirtualAppLockPreference(appId = "view", title = stringResource(I18nR.string.preference_password_protection))
                VirtualAppTabLockPreference(tabId = "view_photos", title = "Photos")
                VirtualAppTabLockPreference(tabId = "view_documents", title = "Documents")
            }
        }
        if (loading == true) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }
            return@PreferenceScreen
        }
        item {
            PreferenceCategory {
                val localFiles by viewModel.localFiles.collectAsState()
                val hasFilePermission by viewModel.hasFilePermission.collectAsState()
                GuardedPreference(
                    locked = hasFilePermission == false,
                    onUnlock = {
                        viewModel.requestFilePermission(context as AppCompatActivity)
                    },
                    description = stringResource(
                        if (isAtLeastApiLevel(29)) I18nR.string.missing_permission_file_search_settings_android10 else I18nR.string.missing_permission_file_search_settings
                    ),
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_search_localfiles),
                        summary = stringResource(I18nR.string.preference_search_localfiles_summary),
                        value = localFiles == true && hasFilePermission == true,
                        onValueChanged = {
                            viewModel.setLocalFiles(it)
                        },
                        enabled = hasFilePermission == true
                    )
                }

                val nextcloud by viewModel.nextcloud.collectAsState()
                val nextcloudAccount by viewModel.nextcloudAccount
                GuardedPreference(
                    locked = nextcloudAccount == null,
                    onUnlock = {
                        viewModel.login(context as AppCompatActivity, AccountType.Nextcloud)
                    },
                    icon = BaseR.drawable.account_box_24px,
                    description = stringResource(I18nR.string.no_account_nextcloud),
                    unlockLabel = stringResource(I18nR.string.connect_account),
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_search_nextcloud),
                        summary = nextcloudAccount?.let {
                            stringResource(I18nR.string.preference_search_cloud_summary, it.userName)
                        } ?: stringResource(I18nR.string.preference_summary_not_logged_in),
                        value = nextcloud == true && nextcloudAccount != null,
                        onValueChanged = {
                            viewModel.setNextcloud(it)
                        },
                        enabled = nextcloudAccount != null
                    )
                }

                val owncloud by viewModel.owncloud.collectAsState()
                val owncloudAccount by viewModel.owncloudAccount
                GuardedPreference(
                    locked = owncloudAccount == null,
                    onUnlock = {
                        viewModel.login(context as AppCompatActivity, AccountType.Owncloud)
                    },
                    icon = BaseR.drawable.account_box_24px,
                    description = stringResource(I18nR.string.no_account_owncloud),
                    unlockLabel = stringResource(I18nR.string.connect_account),
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_search_owncloud),
                        summary = owncloudAccount?.let {
                            stringResource(I18nR.string.preference_search_cloud_summary, it.userName)
                        } ?: stringResource(I18nR.string.preference_summary_not_logged_in),
                        value = owncloud == true && owncloudAccount != null,
                        onValueChanged = {
                            viewModel.setOwncloud(it)
                        },
                        enabled = owncloudAccount != null
                    )
                }

                for (plugin in plugins) {
                    val state = plugin.state
                    GuardedPreference(
                        locked = state is PluginState.SetupRequired,
                        onUnlock = {
                            try {
                                (state as PluginState.SetupRequired).setupActivity.sendWithBackgroundPermission(
                                    context
                                )
                            } catch (e: PendingIntent.CanceledException) {
                                CrashReporter.logException(e)
                            }
                        },
                        description = (state as? PluginState.SetupRequired)?.message
                            ?: stringResource(id = I18nR.string.plugin_state_setup_required),
                        icon = BaseR.drawable.error_24px,
                        unlockLabel = stringResource(id = I18nR.string.plugin_action_setup),
                    ) {
                        SwitchPreference(
                            title = plugin.plugin.label,
                            enabled = enabledPlugins != null && state is PluginState.Ready,
                            summary = (state as? PluginState.Ready)?.text
                                ?: (state as? PluginState.SetupRequired)?.message
                                ?: plugin.plugin.description,
                            value = enabledPlugins?.contains(plugin.plugin.authority) == true && state is PluginState.Ready,
                            onValueChanged = {
                                viewModel.setPluginEnabled(plugin.plugin.authority, it)
                            },
                        )
                    }
                }
            }
        }
        item {
            val localFiles by viewModel.localFiles.collectAsState()
            val hasFilePermission by viewModel.hasFilePermission.collectAsState()
            val typeFilters by viewModel.typeFilters.collectAsState()
            val filters = typeFilters
            if (localFiles == true && hasFilePermission == true && filters != null) {
                PreferenceCategory(title = stringResource(I18nR.string.preference_file_search_types)) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.file_search_type_documents),
                        value = filters.documents,
                        onValueChanged = { viewModel.setDocuments(it) },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.file_search_type_images),
                        value = filters.images,
                        onValueChanged = { viewModel.setImages(it) },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.file_search_type_videos),
                        value = filters.videos,
                        onValueChanged = { viewModel.setVideos(it) },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.file_search_type_music),
                        value = filters.music,
                        onValueChanged = { viewModel.setMusic(it) },
                    )
                    SwitchPreference(
                        title = stringResource(I18nR.string.file_search_type_other),
                        value = filters.other,
                        onValueChanged = { viewModel.setOther(it) },
                    )
                    Preference(
                        title = stringResource(I18nR.string.preference_file_search_excluded_folders),
                        summary = stringResource(I18nR.string.preference_file_search_excluded_folders_summary),
                        onClick = {
                            backStack.add(ExcludedFoldersSettingsRoute)
                        }
                    )
                }
            }
        }
    }
}