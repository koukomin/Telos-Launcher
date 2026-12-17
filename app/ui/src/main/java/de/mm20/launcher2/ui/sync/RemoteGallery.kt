package de.mm20.launcher2.ui.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.*
import kotlinx.coroutines.*

@Composable
internal fun RemoteGallery(extra: Map<String, String>, select: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    TelosCommandHud(emptyList(), searchQuery = query, onSearchQueryChange = { query = it }, searchPlaceholder = stringResource(I18nR.string.hc_search))
    val known = gallery.values.flatMap { it.keys }.toSet()
    val localized = gallery.map { (category, entries) ->
        val title = stringResource(when (category) {
            "Popular cloud" -> I18nR.string.tsync_gallery_popular
            "Self-hosted & privacy" -> I18nR.string.tsync_gallery_private
            else -> I18nR.string.tsync_gallery_special
        })
        val vault = stringResource(I18nR.string.tsync_encrypted_vault)
        val local = stringResource(I18nR.string.tsync_local_folder)
        title to entries.mapValues { (key, name) -> when (key) { "crypt" -> vault; "local" -> local; else -> name } }
    }.toMap()
    val categories = (localized + (stringResource(I18nR.string.hc_more) to extra.filterKeys { it !in known }))
        .mapValues { (_, entries) -> entries.filter { (key, name) -> key.contains(query.trim(), true) || name.contains(query.trim(), true) } }
        .filterValues { it.isNotEmpty() }
    if (categories.isEmpty()) {
        Column(Modifier.fillMaxWidth().telosTechSurface().padding(16.dp)) {
            Text(stringResource(I18nR.string.ts_no_results, query))
            TextButton({ query = "" }) { Text(stringResource(I18nR.string.hc_cancel)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth.value / (160 * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            categories.forEach { (category, entries) ->
                TelosCyberSectionLabel(category)
                entries.toList().chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (key, name) ->
                            Column(
                                Modifier.weight(1f).heightIn(min = 96.dp).telosTechSurface()
                                    .clickable(role = Role.Button) { select(key) }.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SyncBadge(key)
                                Text(name, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RemoteEditor(type: String, save: (String, String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(type) }
    var options by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var vault by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    val fields = remember(type) { providerFields(type) }
    val values = remember(type) { mutableStateMapOf<String, String>() }
    var advanced by remember(type) { mutableStateOf(fields.isEmpty() && type !in oauthProviders) }
    var attempted by remember { mutableStateOf(false) }
    var auth by remember { mutableStateOf("") }
    var authFailure by remember { mutableStateOf<SyncFailure?>(null) }
    TelosCyberSectionLabel("${providerMark(type)} · $type")
    Field(stringResource(I18nR.string.nwg_name), name) { name = it }
    if (type == "internxt") Text(stringResource(I18nR.string.tsync_internxt_warning))
    if (type in oauthProviders) {
            Button({ scope.launch {
                auth = "…"
                authFailure = null
                try { token = RemoteTools(context).authorize(type); auth = "✓" }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { auth = "⚠"; authFailure = syncFailure(e) }
            } }, enabled = auth != "…") { Text("${stringResource(I18nR.string.ermis_connect)} $type $auth") }
        authFailure?.let { Text(stringResource(it.message), color = MaterialTheme.colorScheme.error) }
    }
    if (type == "s3") Strip {
        s3Presets.forEach { (name, provider) ->
            TelosTechPill(name, values["provider"] == provider, {
                if (values["provider"] != provider) {
                    values.remove("endpoint")
                    values.remove("region")
                    values.remove("access_key_id")
                    values.remove("secret_access_key")
                    values["provider"] = provider
                }
            })
        }
    }
    fields.forEach { field ->
        val suffix = if ((type == "s3" && field.key in setOf("endpoint", "region")) ||
            (type == "sftp" && field.key == "host_keys") || (type == "smb" && field.key == "domain")) " · ${field.key}" else ""
        Field(stringResource(field.label) + suffix, values[field.key].orEmpty(), secret = field.secret) { values[field.key] = it }
    }
    TextButton({ advanced = !advanced }) { Text(stringResource(I18nR.string.websearch_dialog_advanced)) }
    if (advanced) Field(stringResource(I18nR.string.tsync_remote_options) + " · key=value", options, secret = true, lines = 3) { options = it }
    if (type != "crypt") Toggle(stringResource(I18nR.string.tsync_zero_knowledge), vault) { vault = it }
    if (vault) Field(stringResource(I18nR.string.tsync_vault_password) + " · 10+", password, true) { password = it }
    val input = runCatching { providerOptions(fields, values, options, type) }.getOrNull()
    val valid = name.matches(Regex("[a-zA-Z][a-zA-Z0-9_-]{1,63}")) && input != null &&
        (!vault || password.length >= 10) && (token.isBlank() || options.lineSequence().none { it.substringBefore('=').trim() == "token" })
    if (attempted && !valid) {
        val field = when {
            !name.matches(Regex("[a-zA-Z][a-zA-Z0-9_-]{1,63}")) -> I18nR.string.nwg_name
            vault && password.length < 10 -> I18nR.string.hc_password
            else -> fields.firstOrNull { field ->
                val value = values[field.key].orEmpty()
                (field.required && value.isBlank()) || '\n' in value || '\r' in value ||
                    (field.key == "port" && value.isNotBlank() && value.toIntOrNull()?.let { it in 1..65535 } != true) ||
                    (field.key in setOf("url", "endpoint") && value.isNotBlank() && !value.startsWith("https://")) ||
                    (field.key == "endpoint" && type == "s3" && values["provider"] in setOf("Cloudflare", "Minio") && value.isBlank())
            }?.label
        }
        val message = stringResource(I18nR.string.tsync_error_input)
        Text(if (field != null) stringResource(field) + " · " + message else message, color = MaterialTheme.colorScheme.error)
    }
    Button({
        attempted = true
        if (valid) save(name, input!! + if (token.isBlank()) "" else "\ntoken=$token", password.takeIf { vault })
    }) {
        Text(stringResource(I18nR.string.hf_files_create))
    }
}
