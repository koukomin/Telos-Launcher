package de.mm20.launcher2.ui.network.wireguard

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.impl.wg.WgConfValidationResult
import de.mm20.launcher2.network.impl.wg.WgProvider
import de.mm20.launcher2.network.impl.wg.WgProviderPresets
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WireguardQuickImportSheet(
    onDismiss: () -> Unit,
    onPickFile: (customDns: String?) -> Unit,
    onPickQr: (customDns: String?) -> Unit,
    onImportConfText: (confText: String, suggestedName: String?) -> Unit,
) {
    val context = LocalContext.current
    var provider by remember { mutableStateOf(WgProvider.Surfshark) }
    var customDns by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    // Clipboard conf (contains a private key) is held only in memory, never
    // in saved state, and cleared on confirm/cancel.
    var pendingClipboard by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val dnsValid = customDns.isBlank() || isValidDnsOverride(customDns.trim())

    fun importFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        when (val check = WgProviderPresets.validateConfText(raw)) {
            is WgConfValidationResult.Invalid -> {
                errorText = validationErrorMessage(context, check.reason)
            }
            is WgConfValidationResult.Valid -> {
                errorText = null
                // Confirm before importing a private key from the clipboard;
                // the user may have copied it from an untrusted source, and a
                // same-name tunnel may already exist.
                pendingClipboard = WgProviderPresets.applyDnsOverride(raw, customDns) to check.suggestedName
            }
        }
    }

    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(I18nR.string.nwg_quick_import_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = provider == WgProvider.Surfshark,
                    onClick = { provider = WgProvider.Surfshark; errorText = null },
                    label = { Text("Surfshark") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = provider == WgProvider.ProtonVpn,
                    onClick = { provider = WgProvider.ProtonVpn; errorText = null },
                    label = { Text("Proton VPN") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            Text(
                text = if (provider == WgProvider.Surfshark) {
                    stringResource(I18nR.string.nwg_quick_import_surfshark_hint)
                } else {
                    stringResource(I18nR.string.nwg_quick_import_proton_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = customDns,
                onValueChange = { customDns = it; errorText = null },
                label = { Text(stringResource(I18nR.string.nwg_quick_import_dns_override)) },
                placeholder = { Text(stringResource(I18nR.string.netui_c_wg_dns_placeholder)) },
                supportingText = {
                    Text(
                        stringResource(
                            if (dnsValid) I18nR.string.netui_c_wg_dns_hint
                            else I18nR.string.netui_c_wg_dns_invalid,
                        ),
                    )
                },
                isError = !dnsValid,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            if (errorText != null) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = dnsValid,
                    onClick = { onPickFile(customDns.takeIf { it.isNotBlank() }); onDismiss() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(BaseR.drawable.description_24px), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(I18nR.string.nwg_add_file))
                }
                OutlinedButton(
                    enabled = dnsValid,
                    onClick = { importFromClipboard() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(BaseR.drawable.content_copy_24px), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(I18nR.string.nwg_quick_import_clipboard))
                }
                OutlinedButton(
                    enabled = dnsValid,
                    onClick = { onPickQr(customDns.takeIf { it.isNotBlank() }); onDismiss() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(BaseR.drawable.add_24px), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(I18nR.string.nwg_add_qr))
                }
            }
        }
    }
    pendingClipboard?.let { (confText, suggestedName) ->
        AlertDialog(
            onDismissRequest = { pendingClipboard = null },
            title = { Text(stringResource(I18nR.string.netui_c_wg_clipboard_confirm_title)) },
            text = { Text(stringResource(I18nR.string.netui_c_wg_clipboard_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingClipboard = null
                        onImportConfText(confText, suggestedName)
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.netui_c_wg_import)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClipboard = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}

/** Conservative client-side check: IPv4, IPv6-ish (contains ':'), or hostname. */
internal fun isValidDnsOverride(value: String): Boolean =
    value.split(',').map(String::trim).all(::isValidDnsResolver)

private fun isValidDnsResolver(value: String): Boolean {
    if (value.any { it.isWhitespace() }) return false
    if (value.contains(':')) return value.all { it.isLetterOrDigit() || it in ":.%[]_-" }
    val ipv4 = value.split('.')
    if (ipv4.size == 4 && ipv4.all { it.isNotEmpty() && it.all(Char::isDigit) }) {
        return ipv4.all { (it.toIntOrNull() ?: 256) in 0..255 }
    }
    return value.length in 1..253 && value.all { it.isLetterOrDigit() || it in "._-" } &&
        value.first().isLetterOrDigit() && value.last().isLetterOrDigit()
}

private fun validationErrorMessage(context: Context, reason: WgConfValidationResult.Invalid.Reason): String = when (reason) {
    WgConfValidationResult.Invalid.Reason.Empty -> context.getString(I18nR.string.nwg_quick_import_err_empty)
    WgConfValidationResult.Invalid.Reason.MissingInterface,
    WgConfValidationResult.Invalid.Reason.MissingPeer -> context.getString(I18nR.string.nwg_quick_import_err_sections)
    WgConfValidationResult.Invalid.Reason.MissingPrivateKey -> context.getString(I18nR.string.nwg_err_missing, "PrivateKey")
    WgConfValidationResult.Invalid.Reason.InvalidPrivateKey -> context.getString(I18nR.string.nwg_err_invalid_key, "PrivateKey")
    WgConfValidationResult.Invalid.Reason.MissingAddress -> context.getString(I18nR.string.nwg_err_missing, "Address")
    WgConfValidationResult.Invalid.Reason.MissingPublicKey -> context.getString(I18nR.string.nwg_err_missing, "PublicKey")
    WgConfValidationResult.Invalid.Reason.InvalidPublicKey -> context.getString(I18nR.string.nwg_err_invalid_key, "PublicKey")
    WgConfValidationResult.Invalid.Reason.InvalidEndpoint -> context.getString(I18nR.string.nwg_err_invalid_value, "Endpoint")
}
