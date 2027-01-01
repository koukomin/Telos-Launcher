package de.mm20.launcher2.ui.ermis

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.layout.UiSpacing
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.Serializable

@Serializable
data object PrivacyMailboxesRoute : NavKey

private enum class PrivacyMailbox(
    val id: String,
    val label: String,
    val inbox: String,
    val instructions: String,
    @DrawableRes val icon: Int,
    @StringRes val summary: Int,
) {
    Proton(
        "proton",
        "Proton Mail",
        "https://mail.proton.me/",
        "https://proton.me/mail/bridge",
        R.drawable.ic_privacy_mail_proton,
        I18nR.string.privacy_mailboxes_proton_help,
    ),
    Tuta(
        "tuta",
        "Tuta Mail",
        "https://app.tuta.com/",
        "https://tuta.com/blog/desktop-clients-tutanota#security-first-approach-no-imap-no-compromises",
        R.drawable.ic_privacy_mail_tuta,
        I18nR.string.privacy_mailboxes_tuta_help,
    ),
}

/** The saved set only contains provider identifiers, separate from Ermis's native accounts. */
private class PrivacyMailboxSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ermis_web_mailboxes", Context.MODE_PRIVATE)

    val providers: Flow<Set<String>> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY || key == null) trySend(saved())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(saved())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.buffer(Channel.CONFLATED)

    fun toggle(provider: PrivacyMailbox) {
        val current = saved()
        val updated = if (provider.id in current) current - provider.id else current + provider.id
        prefs.edit().putStringSet(KEY, updated).apply()
    }

    /** Synchronous snapshot, so the first frame already shows Add/Remove correctly. */
    fun current(): Set<String> = saved()

    private fun saved(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    private companion object {
        const val KEY = "providers"
    }
}

private fun openPrivacyMailLink(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    if (!context.tryStartActivity(intent)) {
        Toast.makeText(context, I18nR.string.au_files_oauth_browser_failed, Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun SavedPrivacyMailboxButtons() {
    val context = LocalContext.current
    val settings = remember(context) { PrivacyMailboxSettings(context) }
    val saved by settings.providers.collectAsStateWithLifecycle(initialValue = remember(settings) { settings.current() })
    for (provider in PrivacyMailbox.entries) {
        if (provider.id in saved) {
            TextButton(onClick = { openPrivacyMailLink(context, provider.inbox) }) {
                Text(provider.label)
            }
        }
    }
}

@Composable
fun PrivacyMailboxesScreen() {
    val context = LocalContext.current
    val settings = remember(context) { PrivacyMailboxSettings(context) }
    val saved by settings.providers.collectAsStateWithLifecycle(initialValue = remember(settings) { settings.current() })

    PreferenceScreen(title = { Text(stringResource(I18nR.string.privacy_mailboxes_title)) }) {
        item {
            Text(
                text = stringResource(I18nR.string.privacy_mailboxes_summary),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = UiSpacing.Content),
            )
        }
        items(PrivacyMailbox.entries, key = { it.id }) { provider ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Content),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(UiSpacing.Content),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.Small),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
                    ) {
                        Image(painterResource(provider.icon), contentDescription = null, modifier = Modifier.size(UiSpacing.TouchTarget))
                        Text(provider.label, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(stringResource(provider.summary), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                        FilledTonalButton(
                            modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                            onClick = { openPrivacyMailLink(context, provider.inbox) },
                        ) {
                            Text(stringResource(I18nR.string.web_app_open_externally))
                        }
                        OutlinedButton(
                            modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                            onClick = { settings.toggle(provider) },
                        ) {
                            Text(stringResource(if (provider.id in saved) I18nR.string.hc_remove else I18nR.string.hc_add))
                        }
                        TextButton(
                            modifier = Modifier.heightIn(min = UiSpacing.TouchTarget),
                            onClick = { openPrivacyMailLink(context, provider.instructions) },
                        ) {
                            Text(stringResource(I18nR.string.help))
                        }
                    }
                }
            }
        }
    }
}
