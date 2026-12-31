package de.mm20.launcher2.ui.media.hub

import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR

class MediaHubSettingsActions(val openMedia: () -> Unit, val openHeadset: () -> Unit)

val LocalMediaHubSettingsActions = staticCompositionLocalOf<MediaHubSettingsActions?> { null }

/** App-wide settings are added to the active source's menu only inside the Media hub. */
@Composable
fun MediaHubSettingsItems(onClose: () -> Unit) {
    val actions = LocalMediaHubSettingsActions.current ?: return
    DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_media_settings)) }, onClick = {
        onClose(); actions.openMedia()
    })
    DropdownMenuItem(text = { Text(stringResource(I18nR.string.telos_headset_playback_title)) }, onClick = {
        onClose(); actions.openHeadset()
    })
}
