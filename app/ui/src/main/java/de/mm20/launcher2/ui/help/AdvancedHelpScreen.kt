package de.mm20.launcher2.ui.help

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.serialization.Serializable

@Serializable
data object AdvancedHelpRoute : NavKey

internal enum class AdvancedRequirement(val labelRes: Int) {
    None(I18nR.string.adv_req_none),
    Permission(I18nR.string.adv_req_permission),
    Shizuku(I18nR.string.adv_req_shizuku),
    Root(I18nR.string.adv_req_root),
}

internal data class AdvancedTopic(
    val key: String,
    val titleRes: Int,
    val whatRes: Int,
    val whyRes: Int,
    val requirement: AdvancedRequirement,
    val riskRes: Int,
    val troubleRes: Int,
    val route: String?,
)

internal object AdvancedHelpCatalog {
    val topics = listOf(
        AdvancedTopic("freeze", I18nR.string.adv_freeze_title, I18nR.string.adv_freeze_what,
            I18nR.string.adv_freeze_why, AdvancedRequirement.Shizuku,
            I18nR.string.adv_freeze_risk, I18nR.string.adv_freeze_trouble,
            SettingsDeepLinkContract.ROUTE_APPS),
        AdvancedTopic("shizuku", I18nR.string.adv_shizuku_title, I18nR.string.adv_shizuku_what,
            I18nR.string.adv_shizuku_why, AdvancedRequirement.Shizuku,
            I18nR.string.adv_shizuku_risk, I18nR.string.adv_shizuku_trouble,
            SettingsDeepLinkContract.ROUTE_SYSTEM),
        AdvancedTopic("assistant", I18nR.string.adv_assistant_title, I18nR.string.adv_assistant_what,
            I18nR.string.adv_assistant_why, AdvancedRequirement.Permission,
            I18nR.string.adv_assistant_risk, I18nR.string.adv_assistant_trouble, null),
        AdvancedTopic("store", I18nR.string.adv_store_title, I18nR.string.adv_store_what,
            I18nR.string.adv_store_why, AdvancedRequirement.None,
            I18nR.string.adv_store_risk, I18nR.string.adv_store_trouble,
            SettingsDeepLinkContract.ROUTE_STORE),
        AdvancedTopic("backup", I18nR.string.adv_backup_title, I18nR.string.adv_backup_what,
            I18nR.string.adv_backup_why, AdvancedRequirement.None,
            I18nR.string.adv_backup_risk, I18nR.string.adv_backup_trouble,
            SettingsDeepLinkContract.ROUTE_BACKUP),
        AdvancedTopic("vm", I18nR.string.adv_vm_title, I18nR.string.adv_vm_what,
            I18nR.string.adv_vm_why, AdvancedRequirement.None,
            I18nR.string.adv_vm_risk, I18nR.string.adv_vm_trouble, null),
    )
}

/**
 * Power-user catalog: searchable, each topic explains what/why, requirements
 * (none/permission/Shizuku/root), risks, troubleshooting, and deep-links to
 * the real setting. Freeze gets the full treatment.
 */
@Composable
fun AdvancedHelpScreen() {
    val backStack = LocalBackStack.current
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf("freeze") }
    val needle = query.trim().lowercase()
    val textMap = AdvancedHelpCatalog.topics.associateWith { topic ->
        (stringResource(topic.titleRes) + " " + stringResource(topic.whatRes) + " " +
            stringResource(topic.riskRes)).lowercase()
    }
    val visible = remember(needle, textMap) {
        AdvancedHelpCatalog.topics.filter { needle.isEmpty() || textMap[it]?.contains(needle) == true }
    }
    VirtualAppWindow {
        Column(
            Modifier.fillMaxSize().background(Color.Transparent)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)),
        ) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (backStack.size > 1) {
                    IconButton(onClick = { backStack.removeLastOrNull() }) {
                        Icon(painterResource(BaseR.drawable.arrow_back_24px),
                            stringResource(I18nR.string.hc_back))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(I18nR.string.adv_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(I18nR.string.adv_subtitle), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 840.dp)
                    .fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                label = { Text(stringResource(I18nR.string.adv_search)) },
            )
            LazyColumn(
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = 840.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(visible, key = { it.key }) { topic ->
                    val isOpen = expanded == topic.key
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                MaterialTheme.shapes.large)
                            .clickable(role = Role.Button) { expanded = if (isOpen) "" else topic.key }
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(topic.titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(stringResource(topic.requirement.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        if (isOpen) {
                            Section(I18nR.string.adv_what, topic.whatRes)
                            Section(I18nR.string.adv_why, topic.whyRes)
                            Section(I18nR.string.adv_requires, topic.requirement.labelRes)
                            Section(I18nR.string.adv_risk, topic.riskRes)
                            Section(I18nR.string.adv_trouble, topic.troubleRes)
                            if (topic.route != null) {
                                OutlinedButton(onClick = { openHelpRoute(context, topic.route) }) {
                                    Text(stringResource(I18nR.string.adv_open))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(labelRes: Int, bodyRes: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(labelRes), style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyMedium)
    }
}
