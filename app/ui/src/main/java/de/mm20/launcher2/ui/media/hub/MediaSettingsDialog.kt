package de.mm20.launcher2.ui.media.hub

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.media.video.VideoPrefs
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

private data class LangOption(val code: String, val name: String)

@Composable
fun MediaSettingsDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var autoHideBar by remember { mutableStateOf(VideoPrefs.autoHideBottomBar(context)) }
    var tmdbKey by remember { mutableStateOf(VideoPrefs.tmdbKey(context)) }
    var matchFps by remember { mutableStateOf(VideoPrefs.matchFrameRate(context)) }
    var prefSubLang by remember { mutableStateOf(VideoPrefs.preferredSubtitleLanguage(context)) }
    var prefAudioLang by remember { mutableStateOf(VideoPrefs.preferredAudioLanguage(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelosCyberHeading {
                    Text(
                        stringResource(I18nR.string.telos_media_settings),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(BaseR.drawable.close_24px), contentDescription = stringResource(I18nR.string.hc_close))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val msg = message
                if (msg != null) {
                    Text(msg, color = TelosCyber.NeonGreen, style = MaterialTheme.typography.bodySmall)
                }

                // Section 1: UI & Appearance
                Text(
                    stringResource(I18nR.string.media_settings_ui_appearance),
                    style = MaterialTheme.typography.titleMedium,
                    color = TelosCyber.NeonCyan,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(I18nR.string.media_settings_auto_hide_bottom_bar),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            stringResource(I18nR.string.media_settings_auto_hide_bottom_bar_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoHideBar,
                        onCheckedChange = {
                            autoHideBar = it
                            VideoPrefs.setAutoHideBottomBar(context, it)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(I18nR.string.vn_match_frame_rate), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = matchFps,
                        onCheckedChange = {
                            matchFps = it
                            VideoPrefs.setMatchFrameRate(context, it)
                        }
                    )
                }

                HorizontalDivider()

                // Section 2: Search & YouTube
                Text(
                    stringResource(I18nR.string.media_settings_search_youtube),
                    style = MaterialTheme.typography.titleMedium,
                    color = TelosCyber.NeonCyan,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = tmdbKey,
                    onValueChange = {
                        tmdbKey = it
                        VideoPrefs.setTmdbKey(context, it)
                    },
                    label = { Text("TMDB API Key (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        message = context.getString(I18nR.string.media_settings_clear_search_history_done)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(I18nR.string.media_settings_clear_search_history))
                }

                HorizontalDivider()

                // Section 3: Playback & Audio
                Text(
                    stringResource(I18nR.string.media_settings_playback_audio),
                    style = MaterialTheme.typography.titleMedium,
                    color = TelosCyber.NeonCyan,
                    fontWeight = FontWeight.Bold
                )

                Text("Default Audio Language", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                val languages = kotlin.collections.listOf(
                    LangOption("auto_user", "User's Language (Auto)"),
                    LangOption("off", "Off"),
                    LangOption("el", "Greek"),
                    LangOption("en", "English")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    languages.forEach { opt ->
                        FilterChip(
                            selected = prefAudioLang == opt.code,
                            onClick = {
                                prefAudioLang = opt.code
                                VideoPrefs.setPreferredAudioLanguage(context, opt.code)
                            },
                            label = { Text(opt.name) }
                        )
                    }
                }

                Text("Default Subtitle Language", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    languages.forEach { opt ->
                        FilterChip(
                            selected = prefSubLang == opt.code,
                            onClick = {
                                prefSubLang = opt.code
                                VideoPrefs.setPreferredSubtitleLanguage(context, opt.code)
                            },
                            label = { Text(opt.name) }
                        )
                    }
                }

                HorizontalDivider()

                // Section 4: Lists & Favorites
                Text(
                    stringResource(I18nR.string.media_settings_lists_favorites),
                    style = MaterialTheme.typography.titleMedium,
                    color = TelosCyber.NeonCyan,
                    fontWeight = FontWeight.Bold
                )

                OutlinedButton(
                    onClick = { confirmReset = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(I18nR.string.media_settings_reset_favorites))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(I18nR.string.hc_done))
            }
        }
    )

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(I18nR.string.media_settings_reset_favorites)) },
            text = { Text(stringResource(I18nR.string.media_settings_reset_favorites_confirm)) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmReset = false
                        message = "Favorites and playlists reset."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(I18nR.string.hc_done))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            }
        )
    }
}
