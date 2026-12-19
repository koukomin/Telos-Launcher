package de.mm20.launcher2.ui.settings.cloud

import de.mm20.launcher2.ui.component.virtualAppPopup
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading

@Composable
internal fun CloudSignOutButton(
    @StringRes dialogTitle: Int,
    @StringRes dialogMessage: Int,
    onSignOut: () -> Unit,
) {
    var confirmSignOut by remember { mutableStateOf(false) }
    if (confirmSignOut) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { confirmSignOut = false },
            title = { TelosCyberHeading { Text(stringResource(dialogTitle)) } },
            text = { Text(stringResource(dialogMessage)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    onSignOut()
                }) { Text(stringResource(I18nR.string.au4_confirms_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(I18nR.string.au4_confirms_cancel)) } },
        )
    }
    Button(
        modifier = Modifier.padding(top = 32.dp),
        onClick = {
            confirmSignOut = true
        },
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(
            painterResource(BaseR.drawable.logout_20px),
            modifier = Modifier
                .padding(end = ButtonDefaults.IconSpacing)
                .size(ButtonDefaults.IconSize),
            contentDescription = null,
        )
        Text(text = stringResource(I18nR.string.preference_signout))
    }
}
