package de.mm20.launcher2.ui.media.hub

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.media.MediaLibraryHeader
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun MediaToolbarHeader(
    title: String,
    onBack: () -> Unit,
    onOpenSources: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    sourceMenu: @Composable () -> Unit = {},
    status: String? = null,
    sourceIcon: Int = BaseR.drawable.video_library_24px,
    compactSources: Boolean = false,
    sourceHasMenu: Boolean = false,
    extraSettings: @Composable (onClose: () -> Unit) -> Unit = {},
) {
    val backStack = LocalBackStack.current
    var showGlobalSettings by rememberSaveable { mutableStateOf(false) }
    var showHeadsetSettings by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    if (showGlobalSettings) {
        MediaSettingsDialog(onDismiss = { showGlobalSettings = false })
    }
    if (showHeadsetSettings) HeadsetSettingsDialog { showHeadsetSettings = false }
    val sharedSettings = remember {
        MediaHubSettingsActions(openMedia = { showGlobalSettings = true }, openHeadset = { showHeadsetSettings = true })
    }
    val showBack = de.mm20.launcher2.ui.component.scaffold.rememberCanShowTelosBackButton()
    CompositionLocalProvider(LocalMediaHubSettingsActions provides sharedSettings) {
        MediaLibraryHeader(
            title = title,
            status = status,
            leading = {
                if (showBack) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back))
                    }
                }
                if (!compactSources) Box {
                    IconButton(onClick = onOpenSources, modifier = Modifier.testTag("media-source-selector")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(sourceIcon), stringResource(I18nR.string.fit_sources_tab), Modifier.size(20.dp))
                            Icon(painterResource(BaseR.drawable.arrow_drop_down_20px), null, Modifier.size(14.dp))
                        }
                    }
                    sourceMenu()
                }
            },
            titleContent = if (compactSources) {
                {
                    Box {
                        TextButton(onClick = onOpenSources, modifier = Modifier.fillMaxWidth().testTag("media-source-selector"),
                            contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(painterResource(BaseR.drawable.arrow_drop_down_20px), null, Modifier.size(20.dp))
                        }
                        sourceMenu()
                    }
                }
            } else null,
            actions = {
                actions()
                if (!sourceHasMenu) Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.hc_more))
                    }
                    de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                    ) {
                        extraSettings { showMenu = false }
                        MediaHubSettingsItems { showMenu = false }
                    }
                }
            },
        )
    }
}
