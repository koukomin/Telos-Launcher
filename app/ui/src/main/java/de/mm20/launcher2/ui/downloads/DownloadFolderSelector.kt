package de.mm20.launcher2.ui.downloads

import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun DownloadFolderSelector(
    folder: String?,
    defaultFolder: String,
    onChoose: () -> Unit,
    onReset: () -> Unit,
) {
    Text(stringResource(I18nR.string.dl_folder), style = MaterialTheme.typography.labelLarge)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(BaseR.drawable.folder_24px), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            folder?.let { Uri.parse(it).lastPathSegment?.substringAfterLast(':') ?: it }
                ?: defaultFolder.takeIf { it.isNotEmpty() }?.let { Uri.parse(it).lastPathSegment?.substringAfterLast(':') }
                ?: stringResource(I18nR.string.dl_folder_default),
            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
        )
        TextButton(onClick = onChoose) { Text(stringResource(I18nR.string.dl_folder_choose)) }
        if (folder != null) TextButton(onClick = onReset) { Text(stringResource(I18nR.string.dl_reset)) }
    }
}
