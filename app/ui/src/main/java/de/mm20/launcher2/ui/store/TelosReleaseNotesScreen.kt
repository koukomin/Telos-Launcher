package de.mm20.launcher2.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.store.fetcher.StoreFetcherRegistry
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseArtifact
import de.mm20.launcher2.ui.component.markdown.MarkdownText
import de.mm20.launcher2.ui.media.MediaFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object TelosReleaseNotesRoute : NavKey

/** The Store's release source is shared with update checks and does not change tracked apps. */
@Composable
fun TelosReleaseNotesScreen() {
    val fetcher: StoreFetcherRegistry = koinInject()
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var release by remember { mutableStateOf<ReleaseArtifact?>(null) }

    LaunchedEffect(fetcher, attempt) {
        loading = true
        release = withContext(Dispatchers.IO) {
            fetcher.resolveLatestRelease(AppSource.GitHub("koukomin", "Telos-Launcher")).getOrNull()
        }
        loading = false
    }

    MediaFrame(title = stringResource(I18nR.string.hf_store_title), subtitle = "Telos") {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (loading) {
                CircularProgressIndicator()
            } else {
                val current = release
                if (current == null) {
                    Text(stringResource(I18nR.string.au_store_msg_source_unreachable, "Telos"))
                    Button(onClick = { attempt++ }) { Text(stringResource(I18nR.string.hc_retry)) }
                } else {
                    Text(
                        stringResource(I18nR.string.hf_store_latest) + ": " + current.version,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(stringResource(I18nR.string.hf_store_changelog), style = MaterialTheme.typography.titleMedium)
                    val notes = current.changelog?.takeIf { it.isNotBlank() }
                    if (notes == null) {
                        Text(stringResource(I18nR.string.virtual_telemetry_unavailable))
                    } else {
                        MarkdownText(text = notes, onTextChange = {})
                    }
                }
            }
        }
    }
}
