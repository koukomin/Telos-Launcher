package de.mm20.launcher2.ui.settings.comms

import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.getSystemService
import androidx.activity.compose.rememberLauncherForActivityResult
import de.mm20.launcher2.ktx.tryStartActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.ui.component.preferences.ListPreference
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.rememberCoroutineScope


@Composable
internal fun T9AlphabetSettings(t9Alphabet: String, onT9AlphabetChange: (String) -> Unit) {
            RdPreferenceCategory(title = stringResource(I18nR.string.hc_t9_search_settings)) {
                ListPreference(
                    title = stringResource(I18nR.string.hc_t9_language_alphabet),
                    items = listOf(
                        stringResource(I18nR.string.au3_commsfreeze_t9_latin) to "latin",
                        stringResource(I18nR.string.au3_commsfreeze_t9_greek) to "greek",
                        stringResource(I18nR.string.au3_commsfreeze_t9_cyrillic) to "cyrillic"
                    ),
                    value = t9Alphabet,
                    onValueChanged = { onT9AlphabetChange(it) }
                )
            }
}
