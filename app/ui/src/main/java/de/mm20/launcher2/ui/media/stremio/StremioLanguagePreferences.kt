package de.mm20.launcher2.ui.media.stremio

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.stremio.StremioPlaybackSettings
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.ListPreferenceItem
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory

@Composable
internal fun StremioLanguagePreferences(
    settings: StremioPlaybackSettings,
    languages: List<Pair<String, String>>,
    onChanged: (StremioPlaybackSettings) -> Unit,
) {
    val choices = listOf(ListPreferenceItem(stringResource(I18nR.string.dl_t_select_none), "")) +
        languages.map { ListPreferenceItem(it.second, it.first) }
    val audioChoices = listOf(
        ListPreferenceItem(stringResource(I18nR.string.stremio_audio_media_default), StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT),
        ListPreferenceItem(stringResource(I18nR.string.stremio_audio_no_primary), ""),
    ) + languages.map { ListPreferenceItem(it.second, it.first) }
    PreferenceCategory(title = stringResource(I18nR.string.media_settings_playback_audio), iconPadding = false) {
        ListPreference(title = stringResource(I18nR.string.dl_category_audio) + " · " + stringResource(I18nR.string.au3_appearance_cs_primary), value = settings.audio,
            items = audioChoices, onValueChanged = { onChanged(settings.copy(audio = it)) })
        if (settings.audio == StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT) {
            Text(stringResource(I18nR.string.stremio_audio_media_default_summary), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
        }
        ListPreference(title = stringResource(I18nR.string.dl_category_audio) + " · " + stringResource(I18nR.string.au3_appearance_cs_secondary), value = settings.audioFallback,
            items = choices, enabled = settings.audio != StremioPlaybackSettings.AUDIO_MEDIA_DEFAULT,
            onValueChanged = { onChanged(settings.copy(audioFallback = it)) })
        ListPreference(title = stringResource(I18nR.string.hc_subtitles) + " · " + stringResource(I18nR.string.au3_appearance_cs_primary), value = settings.subtitles,
            items = choices, onValueChanged = { onChanged(settings.copy(subtitles = it)) })
        ListPreference(title = stringResource(I18nR.string.hc_subtitles) + " · " + stringResource(I18nR.string.au3_appearance_cs_secondary), value = settings.subtitleFallback,
            items = choices, enabled = settings.subtitles.isNotBlank(), onValueChanged = { onChanged(settings.copy(subtitleFallback = it)) })
    }
}
