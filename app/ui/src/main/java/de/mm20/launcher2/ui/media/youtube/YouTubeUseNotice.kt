package de.mm20.launcher2.ui.media.youtube

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup

/** Each source displays the information once, including when opened from shared Media search. */
internal class YouTubeNoticePreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("telos_youtube_use_notice", Context.MODE_PRIVATE)
    private fun key(music: Boolean) = if (music) "music_v1" else "video_v1"

    fun seen(music: Boolean): Boolean = preferences.getBoolean(key(music), false)
    fun acknowledge(music: Boolean) { preferences.edit().putBoolean(key(music), true).apply() }
}

@Composable
internal fun YouTubeUseNoticeDialog(onAcknowledge: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.tweaks_warning_title)) } },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(stringResource(I18nR.string.telos_youtube_use_notice))
            }
        },
        confirmButton = { TextButton(onClick = onAcknowledge) { Text(stringResource(I18nR.string.widgets_tutorial_done)) } },
    )
}
