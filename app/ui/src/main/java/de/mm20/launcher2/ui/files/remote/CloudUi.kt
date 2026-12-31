package de.mm20.launcher2.ui.files.remote

import de.mm20.launcher2.services.files.remote.RemoteType
import de.mm20.launcher2.services.files.remote.RemoteConnection
import de.mm20.launcher2.services.files.remote.OAuth
import de.mm20.launcher2.services.files.remote.OAuthProviders
import de.mm20.launcher2.services.files.remote.Pkce
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sign-in fields of the cloud storages: the ID of the app the user registered, and the sign-in itself. */
@Composable
internal fun CloudFields(c: RemoteConnection, onChange: (RemoteConnection) -> Unit, onStatus: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val provider = remember(c.type) { OAuthProviders.of(c.type) }
    val waitingText = stringResource(I18nR.string.au_files_oauth_waiting)
    val browserFailedText = stringResource(I18nR.string.au_files_oauth_browser_failed)
    val signedInText = stringResource(I18nR.string.au_files_oauth_signed_in)
    val failedFormat = stringResource(I18nR.string.au_files_oauth_failed, "%s")

    Text(provider.consoleHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(
        value = c.clientId, onValueChange = { onChange(c.copy(clientId = it.trim())) }, singleLine = true,
        label = { Text(if (c.type == RemoteType.Dropbox) stringResource(I18nR.string.hf_remote_app_key) else stringResource(I18nR.string.hf_remote_client_id)) }, modifier = Modifier.fillMaxWidth(),
    )
    if (provider.needsSecret) {
        OutlinedTextField(
            value = c.clientSecret, onValueChange = { onChange(c.copy(clientSecret = it.trim())) }, singleLine = true,
            label = { Text(stringResource(I18nR.string.hc_client_secret)) }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (c.refreshToken.isNotEmpty()) stringResource(I18nR.string.hf_remote_signed_in) else stringResource(I18nR.string.hf_remote_not_signed_in), Modifier.weight(1f))
        if (c.refreshToken.isNotEmpty()) TextButton(onClick = { onChange(c.copy(refreshToken = "")) }) { Text(stringResource(I18nR.string.hc_sign_out)) }
        Button(
            enabled = c.clientId.isNotBlank() && (!provider.needsSecret || c.clientSecret.isNotBlank()),
            onClick = {
                val verifier = Pkce.verifier()
                val state = Pkce.state()
                onStatus(waitingText, true)
                scope.launch {
                    // the small server has to listen before the browser is opened
                    val code = async(Dispatchers.IO) { runCatching { OAuth.waitForCode(state) } }
                    delay(400)
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OAuth.authorizeUrl(c, verifier, state))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { onStatus(browserFailedText, false); return@launch }
                    code.await().mapCatching { withContext(Dispatchers.IO) { OAuth.exchange(c, it, verifier) } }
                        .onSuccess { onChange(c.copy(refreshToken = it)); onStatus(signedInText, true) }
                        .onFailure { onStatus(failedFormat.replace("%s", it.message.orEmpty()), false) }
                }
            },
        ) { Text(if (c.refreshToken.isNotEmpty()) stringResource(I18nR.string.hf_remote_sign_in_again) else stringResource(I18nR.string.hf_remote_sign_in)) }
    }
}
