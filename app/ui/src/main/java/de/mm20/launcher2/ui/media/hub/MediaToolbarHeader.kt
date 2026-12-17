package de.mm20.launcher2.ui.media.hub

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
    settingsIcon: Int = BaseR.drawable.more_vert_24px,
) {
    val backStack = LocalBackStack.current
    var showGlobalSettings by rememberSaveable { mutableStateOf(false) }
    if (showGlobalSettings) {
        MediaSettingsDialog(onDismiss = { showGlobalSettings = false })
    }
    MediaLibraryHeader(
        title = title,
        status = status,
        leading = {
            if (backStack.size > 1) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back))
                }
            }
            Box {
                IconButton(onClick = onOpenSources, modifier = Modifier.testTag("media-source-selector")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(sourceIcon), stringResource(I18nR.string.fit_sources_tab), Modifier.size(20.dp))
                        Icon(painterResource(BaseR.drawable.arrow_drop_down_20px), null, Modifier.size(14.dp))
                    }
                }
                sourceMenu()
            }
        },
        actions = {
            actions()
            IconButton(onClick = { showGlobalSettings = true }) {
                Icon(painterResource(settingsIcon), stringResource(I18nR.string.telos_media_settings))
            }
        },
    )
}
