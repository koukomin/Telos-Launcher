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
    TelosCommandHud(emptyList(), searchQuery = query, onSearchQueryChange = { query = it }, searchPlaceholder = "Search remotes")
    val known = gallery.values.flatMap { it.keys }.toSet()
    val categories = (gallery + (stringResource(I18nR.string.hc_more) to extra.filterKeys { it !in known }))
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
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var auth by remember { mutableStateOf("") }
    TelosCyberSectionLabel("${providerMark(type)} · $type")
    Field("Remote name", name) { name = it }
    if (type == "internxt") {
        Field("Internxt email", email) { email = it }
        Field(stringResource(I18nR.string.hc_password), pass, secret = true) { pass = it }
        Text("Size-only comparison can miss same-size edits.")
    } else {
        if (type in oauthProviders) {
            Button({ scope.launch {
                auth = "…"
                try { token = RemoteTools(context).authorize(type); auth = "✓" }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { auth = "⚠" }
            } }, enabled = auth != "…") { Text("Connect $type $auth") }
        }
        val hint = when (type) {
            "webdav" -> "url=https://… · vendor=nextcloud · user=… · pass=…"
            "crypt" -> "remote=base:folder · password=…"
            "sftp", "smb" -> "host=… · user=… · pass=…"
            "onedrive" -> "drive_id=… · drive_type=personal"
            else -> "key=value"
        }
        Text("$hint · one per line")
        Field("rclone options", options, secret = true, lines = 3) { options = it }
    }
    if (type != "crypt") Toggle("Zero-knowledge encryption", vault) { vault = it }
    if (vault) Field("Vault password · 10+ characters", password, true) { password = it }
    Button({
        val fields = if (type == "internxt") "email=$email\npass=$pass" else options
        save(name, fields + if (token.isBlank()) "" else "\ntoken=$token", password.takeIf { vault })
    }, enabled = name.isNotBlank() && (!vault || password.length >= 10) && (type != "internxt" || (email.isNotBlank() && pass.isNotBlank()))) {
        Text("Create remote")
    }
}
