package de.mm20.launcher2.ui.settings.media
import de.mm20.launcher2.i18n.R as I18nR

import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.BuildConfig
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.MissingPermissionBanner
import de.mm20.launcher2.ui.component.RestrictedSettingsBanner
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import de.mm20.launcher2.ui.component.preferences.CheckboxPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.comms.media.video.VideoPrefs
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.preferences.VirtualAppLockPreference
import de.mm20.launcher2.ui.component.preferences.VirtualAppTabLockPreference
import kotlinx.serialization.Serializable

@Serializable
data object MediaIntegrationSettingsRoute: NavKey

@Composable
fun MediaIntegrationSettingsScreen() {
    val context = LocalContext.current
    val viewModel: MediaIntegrationSettingsScreenVM = viewModel()
    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle(null)
    val hasAttemptedPermissionRequest by
        viewModel.hasAttemptedPermissionRequest.collectAsStateWithLifecycle(false)
    val loading by viewModel.loading

    val density = LocalDensity.current

    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(null) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.onResume(density = density.density)
        }
    }

    PreferenceScreen(
        stringResource(I18nR.string.preference_media_integration),
        helpUrl = "https://koukomin.github.io/Telos-Launcher/docs/user-guide/integrations/mediacontrol"
    ) {
        item {
            PreferenceCategory(title = stringResource(I18nR.string.preference_password_protection)) {
                VirtualAppLockPreference(appId = "media", title = stringResource(I18nR.string.preference_password_protection))
                VirtualAppTabLockPreference(tabId = "media_music", title = "Music")
                VirtualAppTabLockPreference(tabId = "media_radio", title = "Radio")
                VirtualAppTabLockPreference(tabId = "media_video", title = "Video")
                VirtualAppTabLockPreference(tabId = "media_stremio", title = "Stremio")
                VirtualAppTabLockPreference(tabId = "media_tv", title = "TV")
            }
        }
        if (loading) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (hasPermission == false) {
            item {
                MissingPermissionBanner(
                    text = stringResource(I18nR.string.missing_permission_music_widget),
                    onClick = {
                        viewModel.requestNotificationPermission(context as AppCompatActivity)
                    },
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.shapes.medium
                        )
                        .padding(16.dp)
                )
            }
            if (hasAttemptedPermissionRequest) {
                item {
                    RestrictedSettingsBanner(
                        modifier = Modifier
                            .background(
                                MaterialTheme.colorScheme.surface,
                                MaterialTheme.shapes.medium
                            )
                            .padding(16.dp)
                    )
                }
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.media_pause_screen_off_category)) {
                var videoPause by remember {
                    mutableStateOf(VideoPrefs.pauseOnScreenOff(context, VideoPrefs.SCREEN_VIDEO))
                }
                var stremioPause by remember {
                    mutableStateOf(VideoPrefs.pauseOnScreenOff(context, VideoPrefs.SCREEN_STREMIO))
                }
                var youtubePause by remember {
                    mutableStateOf(VideoPrefs.pauseOnScreenOff(context, VideoPrefs.SCREEN_YOUTUBE))
                }
                SwitchPreference(
                    title = stringResource(I18nR.string.media_pause_screen_off_video),
                    summary = stringResource(I18nR.string.media_pause_screen_off_summary),
                    value = videoPause,
                    onValueChanged = {
                        videoPause = it
                        VideoPrefs.setPauseOnScreenOff(context, VideoPrefs.SCREEN_VIDEO, it)
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.media_pause_screen_off_stremio),
                    summary = stringResource(I18nR.string.media_pause_screen_off_summary),
                    value = stremioPause,
                    onValueChanged = {
                        stremioPause = it
                        VideoPrefs.setPauseOnScreenOff(context, VideoPrefs.SCREEN_STREMIO, it)
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.media_pause_screen_off_youtube),
                    summary = stringResource(I18nR.string.media_pause_screen_off_youtube_summary),
                    value = youtubePause,
                    onValueChanged = {
                        youtubePause = it
                        VideoPrefs.setPauseOnScreenOff(context, VideoPrefs.SCREEN_YOUTUBE, it)
                    },
                )
            }
        }
        item {
            PreferenceCategory(
                stringResource(I18nR.string.preference_category_media_apps)
            ) {
                val apps by viewModel.appList
                for (app in apps) {
                    val icon by app.icon.collectAsState(null)
                    CheckboxPreference(
                        icon = {
                            ShapedLauncherIcon(size = 32.dp, icon = { icon })
                        },
                        title = app.label,
                        value = app.isChecked,
                        onValueChanged = {
                            viewModel.onAppChecked(app, it)
                        }
                    )
                }
            }
        }

        if (BuildConfig.DEBUG) {
            item {
                PreferenceCategory(stringResource(I18nR.string.preference_category_debug)) {
                    Preference(
                        title = stringResource(I18nR.string.hc_reset_widget),
                        summary = stringResource(I18nR.string.hc_clear_all_music_data),
                        onClick = {
                            viewModel.resetWidget()
                        }
                    )
                }
            }
        }
    }
}