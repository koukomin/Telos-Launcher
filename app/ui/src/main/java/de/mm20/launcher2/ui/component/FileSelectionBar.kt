package de.mm20.launcher2.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun FileSelectionBar(count: Int, onCut: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit, onShare: () -> Unit, onClose: () -> Unit, extra: @Composable RowScope.() -> Unit = {}) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(painterResource(BaseR.drawable.close_24px), stringResource(I18nR.string.hc_close)) }
            Text(stringResource(I18nR.string.au_files_selected_count, count), style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = onCut) { Icon(painterResource(BaseR.drawable.content_cut_24px), stringResource(I18nR.string.hc_cut)) }
            IconButton(onClick = onCopy) { Icon(painterResource(BaseR.drawable.content_copy_24px), stringResource(I18nR.string.hc_copy)) }
            IconButton(onClick = onDelete) { Icon(painterResource(BaseR.drawable.delete_24px), stringResource(I18nR.string.hc_delete)) }
            IconButton(onClick = onShare) { Icon(painterResource(BaseR.drawable.share_24px), stringResource(I18nR.string.hc_share)) }
            extra()
        }
    }
}
