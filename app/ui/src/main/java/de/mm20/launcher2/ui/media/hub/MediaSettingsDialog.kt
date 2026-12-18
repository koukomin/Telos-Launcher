package de.mm20.launcher2.ui.media.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.media.video.VideoPrefs
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.ListPreferenceItem
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import java.util.Locale

@Composable
fun MediaSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var tmdbKey by remember { mutableStateOf(VideoPrefs.tmdbKey(context)) }
    var matchFps by remember { mutableStateOf(VideoPrefs.matchFrameRate(context)) }
    var prefSubLang by remember { mutableStateOf(VideoPrefs.preferredSubtitleLanguage(context)) }
    var prefAudioLang by remember { mutableStateOf(VideoPrefs.preferredAudioLanguage(context)) }
    val languages = remember(locale) {
        Locale.getISOLanguages().map { ListPreferenceItem(Locale.forLanguageTag(it).getDisplayLanguage(locale), it) }
            .sortedBy { it.first }
    }
    val automatic = stringResource(I18nR.string.wallpaper_content_auto) + " · " + stringResource(I18nR.string.search_android_language)
    val defaultAudio = stringResource(I18nR.string.au3_appearance_font_default) + " · " + stringResource(I18nR.string.dl_category_audio)
    val choices = listOf(ListPreferenceItem(automatic, VideoPrefs.LANG_AUTO_USER)) + languages

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.telos_media_settings), style = MaterialTheme.typography.titleLarge) } },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(I18nR.string.media_settings_ui_appearance), style = MaterialTheme.typography.titleMedium)
                SwitchPreference(
                    title = stringResource(I18nR.string.vn_match_frame_rate),
                    value = matchFps,
                    onValueChanged = { matchFps = it; VideoPrefs.setMatchFrameRate(context, it) },
                )
                Text(stringResource(I18nR.string.media_settings_search_youtube), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = tmdbKey,
                    onValueChange = { tmdbKey = it; VideoPrefs.setTmdbKey(context, it) },
                    label = { Text(stringResource(I18nR.string.hc_tmdb_api_key)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(I18nR.string.media_settings_playback_audio), style = MaterialTheme.typography.titleMedium)
                ListPreference(
                    title = stringResource(I18nR.string.dl_category_audio) + " · " + stringResource(I18nR.string.search_android_language),
                    value = prefAudioLang,
                    items = listOf(ListPreferenceItem(defaultAudio, VideoPrefs.LANG_OFF)) + choices,
                    onValueChanged = { prefAudioLang = it; VideoPrefs.setPreferredAudioLanguage(context, it) },
                )
                ListPreference(
                    title = stringResource(I18nR.string.hc_subtitles) + " · " + stringResource(I18nR.string.search_android_language),
                    value = prefSubLang,
                    items = listOf(ListPreferenceItem(stringResource(I18nR.string.dl_t_select_none), VideoPrefs.LANG_OFF)) + choices,
                    onValueChanged = { prefSubLang = it; VideoPrefs.setPreferredSubtitleLanguage(context, it) },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_done)) } },
    )
}
