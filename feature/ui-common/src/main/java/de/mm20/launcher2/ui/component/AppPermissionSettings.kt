package de.mm20.launcher2.ui.component

import android.content.Context
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ktx.startActivitySafe

/** Opens Android's app settings only after an explicit user action. */
internal fun Context.openPermissionSettings() {
    if (!startActivitySafe {
            action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            data = Uri.fromParts("package", packageName, null)
        }) {
        startActivitySafe { action = Settings.ACTION_SETTINGS }
    }
}

@Composable
internal fun AppPermissionSettingsButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(I18nR.string.au_video_open_settings))
    }
}
