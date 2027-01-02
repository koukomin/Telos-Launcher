package de.mm20.launcher2.ui.network.dns

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.network.api.DnsKind
import de.mm20.launcher2.network.api.DnsServer
import de.mm20.launcher2.network.api.InsecureDnsUrlException
import de.mm20.launcher2.network.impl.dns.DnsCatalog
import de.mm20.launcher2.network.impl.dns.NextDns
import kotlinx.coroutines.launch
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

private val FORM_KINDS = listOf(
    DnsKind.Doh, DnsKind.Dot, DnsKind.DnsCrypt, DnsKind.Odoh, DnsKind.DnsProxy, DnsKind.Plain,
)

/** Add or edit a custom server of any kind, with validation and a latency test. */
@Composable
fun DnsServerForm(
    initial: DnsServer,
    isNew: Boolean,
    validate: (DnsServer) -> Result<Unit>,
    test: suspend (DnsServer) -> Result<Long>,
    onSave: (DnsServer, (Result<Unit>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // Keyed by the edited server so state never leaks from one draft into another.
    var kind by remember(initial.id, isNew) {
        mutableStateOf(if (initial.kind == DnsKind.System) DnsKind.Doh else initial.kind)
    }
    var name by remember(initial.id, isNew) { mutableStateOf(initial.name) }
    var url by remember(initial.id, isNew) { mutableStateOf(initial.url) }
    var relay by remember(initial.id, isNew) { mutableStateOf(initial.relay.orEmpty()) }
    var bootstrap by remember(initial.id, isNew) { mutableStateOf(initial.bootstrapIps.joinToString(", ")) }
    var error by remember(initial.id, isNew) { mutableStateOf(false) }
    var nameError by remember(initial.id, isNew) { mutableStateOf(false) }
    var insecure by remember(initial.id, isNew) { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var testResult by remember(initial.id, isNew) { mutableStateOf<Result<Long>?>(null) }

    fun build() = initial.copy(
        kind = kind,
        name = name.trim(),
        url = url.trim(),
        relay = relay.trim().ifEmpty { null },
        bootstrapIps = bootstrap.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() },
    )

    fun save() {
        if (saving || testing) return
        val server = build()
        nameError = server.name.isEmpty()
        val v = validate(server)
        insecure = v.exceptionOrNull() is InsecureDnsUrlException
        if (v.isFailure) error = true
        if (nameError || v.isFailure) return
        saving = true
        onSave(server) { r ->
            saving = false
            if (r.isFailure) {
                insecure = r.exceptionOrNull() is InsecureDnsUrlException
                error = true
            }
        }
    }

    val urlLabel = stringResource(
        when (kind) {
            DnsKind.Doh -> I18nR.string.net_dns_field_doh
            DnsKind.Dot -> I18nR.string.net_dns_field_dot
            DnsKind.DnsCrypt -> I18nR.string.net_dns_field_stamp
            DnsKind.Odoh -> I18nR.string.net_dns_field_odoh_target
            DnsKind.DnsProxy -> I18nR.string.net_dns_field_proxy
            else -> I18nR.string.net_dns_field_plain
        }
    )

    TelosDialog(
        scrollableBody = false,
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text(stringResource(if (isNew) I18nR.string.net_dns_form_add else I18nR.string.net_dns_form_edit))  } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FORM_KINDS.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k; error = false; insecure = false; testResult = null },
                            label = { Text(kindLabel(k)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; nameError = false },
                    singleLine = true,
                    label = { Text(stringResource(I18nR.string.net_dns_field_name)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text(stringResource(I18nR.string.netui_b_dns_name_required)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = false; insecure = false; testResult = null },
                    label = { Text(urlLabel) }, modifier = Modifier.fillMaxWidth(),
                    isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    supportingText = if (error) ({ Text(stringResource(if (insecure) I18nR.string.au2_netsec_http_not_allowed else I18nR.string.net_dns_invalid)) }) else null,
                )
                if (kind == DnsKind.DnsCrypt) {
                    Text(stringResource(I18nR.string.net_dns_field_relay), style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = relay.isEmpty(),
                            onClick = { relay = ""; testResult = null },
                            label = { Text(stringResource(I18nR.string.net_dns_relay_none)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        DnsCatalog.dnscryptRelays.forEach { r ->
                            FilterChip(
                                selected = relay == r.stamp,
                                onClick = { relay = r.stamp; testResult = null },
                                label = { Text(r.name) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                if (kind == DnsKind.DnsCrypt || kind == DnsKind.Odoh) {
                    OutlinedTextField(
                        value = relay,
                        onValueChange = { relay = it; error = false; testResult = null },
                        label = { Text(stringResource(if (kind == DnsKind.Odoh) I18nR.string.net_dns_field_odoh_relay else I18nR.string.net_dns_field_relay_stamp)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    )
                }
                if (kind == DnsKind.Doh || kind == DnsKind.Dot) {
                    OutlinedTextField(
                        value = bootstrap,
                        onValueChange = { bootstrap = it; testResult = null },
                        label = { Text(stringResource(I18nR.string.net_dns_field_bootstrap)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                    )
                }
                when {
                    testing -> Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(stringResource(I18nR.string.net_dns_test_running))
                    }
                    testResult != null -> {
                        val r = testResult!!
                        Text(
                            r.fold(
                                { stringResource(I18nR.string.net_dns_test_ok, it) },
                                { stringResource(I18nR.string.net_dns_test_fail, it.message ?: it.toString()) },
                            ),
                            color = if (r.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                Text(stringResource(I18nR.string.net_dns_vpn_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { save() },
                enabled = !saving && !testing,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(if (saving) I18nR.string.netui_b_dns_saving else I18nR.string.net_dns_save))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    enabled = !testing && !saving,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        val s = build()
                        nameError = s.name.isEmpty()
                        val v = validate(s)
                        if (v.isFailure || nameError) {
                            insecure = v.exceptionOrNull() is InsecureDnsUrlException
                            if (v.isFailure) error = true
                            return@TextButton
                        }
                        testing = true
                        testResult = null
                        scope.launch {
                            try {
                                val result = test(s)
                                if (build() == s) testResult = result
                            } finally {
                                testing = false
                            }
                        }
                    },
                ) { Text(stringResource(I18nR.string.net_dns_action_test)) }
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.net_dns_cancel)) }
            }
        },
    )
}

/** Guided entry for NextDNS: configuration ID and optional device name. */
@Composable
fun NextDnsDialog(onAdd: (DnsServer) -> Unit, onDismiss: () -> Unit) {
    var id by remember { mutableStateOf("") }
    var device by remember { mutableStateOf("") }
    var dot by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val nameTemplate = stringResource(I18nR.string.net_dns_nextdns_name, "%s")
    val trimmedId = id.trim()
    val trimmedDevice = device.trim()

    fun add() {
        if (!NextDns.isValidId(trimmedId)) {
            error = true
        } else {
            val name = nameTemplate.replace("%s", trimmedId)
            onAdd(
                if (dot) NextDns.dot(trimmedId, trimmedDevice, name)
                else NextDns.doh(trimmedId, trimmedDevice, name)
            )
        }
    }

    TelosDialog(
        scrollableBody = false,
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.net_dns_nextdns))  } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(I18nR.string.net_dns_nextdns_intro), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = id, onValueChange = { id = it; error = false }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.net_dns_nextdns_id)) }, modifier = Modifier.fillMaxWidth(),
                    isError = error,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    supportingText = if (error) ({ Text(stringResource(I18nR.string.net_dns_nextdns_bad_id)) }) else null,
                )
                OutlinedTextField(
                    value = device, onValueChange = { device = it }, singleLine = true,
                    label = { Text(stringResource(I18nR.string.net_dns_nextdns_device)) }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !dot,
                        onClick = { dot = false },
                        label = { Text("DoH") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = dot,
                        onClick = { dot = true },
                        label = { Text("DoT") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                if (NextDns.isValidId(trimmedId)) {
                    Text(
                        if (dot) NextDns.dotUrl(trimmedId, trimmedDevice) else NextDns.dohUrl(trimmedId, trimmedDevice),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(stringResource(I18nR.string.net_dns_vpn_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { add() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(I18nR.string.net_dns_nextdns_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(I18nR.string.net_dns_cancel))
            }
        },
    )
}
