package de.mm20.launcher2.ui.settings.webapps
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MaterialTheme
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.mm20.launcher2.data.customattrs.CustomIcon
import de.mm20.launcher2.preferences.ui.SearchUiSettings
import de.mm20.launcher2.preferences.ui.WebAppBrowsingSettings
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.search.WebReader
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.common.IconPicker
import de.mm20.launcher2.ui.component.BottomSheet
import de.mm20.launcher2.ui.component.DismissableBottomSheet
import de.mm20.launcher2.ui.component.withPrivateKeyboard
import de.mm20.launcher2.ui.ktx.toPixels
import de.mm20.launcher2.ui.webapp.WebAppProfiles
import de.mm20.launcher2.webappshortcuts.CustomTabsBrowsers
import de.mm20.launcher2.webappshortcuts.webAppIconData
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private enum class IconPickerTab { IconPack, Photo, Favicon }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun EditWebAppShortcutSheet(
    expanded: Boolean,
    existing: WebAppShortcut?,
    onSave: (label: String, url: String, iconUri: String?, faviconUrl: String?, rendererPackage: String?, showInGrid: Boolean, showInPanel: Boolean, iconSource: WebAppShortcut.IconSource, customCss: String?, notificationsEnabled: Boolean, groupId: String?, adBlockMode: WebAppShortcut.AdBlockMode, cookieOptions: WebAppShortcut.CookieOptions) -> Unit,
    onDismiss: () -> Unit,
    onImportIcon: suspend (uri: Uri, sizePx: Int) -> String?,
    onFindFavicon: suspend (url: String) -> String?,
    onExportIconPackIcon: suspend (customIcon: CustomIcon?, sizePx: Int) -> String?,
) {
    val browsingSettings: WebAppBrowsingSettings = koinInject()
    val groupsEnabled by browsingSettings.groupsEnabled.collectAsState(false)
    val groups by browsingSettings.groups.collectAsState(emptyList())

    BottomSheet(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        var label by rememberSaveable(existing) { mutableStateOf(existing?.label ?: "") }
        var url by rememberSaveable(existing) { mutableStateOf(existing?.url ?: "https://") }
        var iconUri by rememberSaveable(existing) { mutableStateOf(existing?.iconUri) }
        var faviconUrl by rememberSaveable(existing) { mutableStateOf(existing?.faviconUrl) }
        var rendererPackage by rememberSaveable(existing) { mutableStateOf(existing?.rendererPackage) }
        var showInGrid by rememberSaveable(existing) { mutableStateOf(existing?.showInGrid ?: true) }
        var showInPanel by rememberSaveable(existing) { mutableStateOf(existing?.showInPanel ?: false) }
        var iconSource by remember(existing) { mutableStateOf(existing?.iconSource ?: WebAppShortcut.IconSource.Website) }
        var customCss by rememberSaveable(existing) { mutableStateOf(existing?.customCss ?: "") }
        var notificationsEnabled by rememberSaveable(existing) { mutableStateOf(existing?.notificationsEnabled ?: false) }
        var groupId by remember(existing, groups) { 
            mutableStateOf(existing?.let { e -> groups.find { it.appKeys.contains(e.key) }?.id }) 
        }
        var adBlockMode by remember(existing) { mutableStateOf(existing?.adBlockMode ?: WebAppShortcut.AdBlockMode.Global) }
        var showAdBlockMenu by remember { mutableStateOf(false) }
        var cookieOptions by remember(existing) { mutableStateOf(existing?.cookieOptions ?: WebAppShortcut.CookieOptions()) }
        var showCookieMenu by remember { mutableStateOf(false) }
        var showThirdPartyMenu by remember { mutableStateOf(false) }
        val profilesSupported = remember { WebAppProfiles.isSupported() }
        var findingFavicon by remember { mutableStateOf(false) }
        var showRendererMenu by remember { mutableStateOf(false) }
        var showIconSourceMenu by remember { mutableStateOf(false) }
        var showGroupMenu by remember { mutableStateOf(false) }
        var showIconPicker by remember { mutableStateOf(false) }
        var iconPickerTab by remember { mutableStateOf(IconPickerTab.IconPack) }

        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val iconSizePx = 48.dp.toPixels().toInt()
        val supportedBrowsers = remember { CustomTabsBrowsers.findSupportedBrowsers(context) }
        val searchUiSettings: SearchUiSettings = koinInject()
        val privateKeyboard by remember { searchUiSettings.privateKeyboard }.collectAsState(false)

        val pickIconLauncher =
            rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) {
                    scope.launch {
                        val path = onImportIcon(uri, iconSizePx)
                        if (path != null) {
                            iconUri = path
                            iconSource = WebAppShortcut.IconSource.Custom
                        }
                    }
                }
            }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(
                    if (existing == null) I18nR.string.web_app_shortcut_create
                    else I18nR.string.web_app_shortcut_edit
                ),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val iconModel = webAppIconData(rendererPackage, iconUri, faviconUrl)
                if (iconModel != null) {
                    AsyncImage(
                        model = iconModel,
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
                OutlinedButton(onClick = { showIconPicker = true }) {
                    Text(stringResource(I18nR.string.web_app_shortcut_pick_icon))
                }
            }

            OutlinedTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(I18nR.string.web_app_shortcut_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    .withPrivateKeyboard(privateKeyboard),
            )

            OutlinedTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                value = url,
                onValueChange = { url = it; findingFavicon = false },
                label = { Text(stringResource(I18nR.string.web_app_shortcut_url)) },
                singleLine = true,
                // Explicitly Uri, never routed through withPrivateKeyboard: that helper's only way
                // to get IME_FLAG_NO_PERSONALIZED_LEARNING set is KeyboardType.Password, which is
                // exactly what was making Android's autofill/password-manager treat this field as
                // a credential to save on every edit. A URL isn't a credential.
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
                trailingIcon = if (findingFavicon) {
                    { CircularProgressIndicator(modifier = Modifier.size(20.dp)) }
                } else null,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.web_app_shortcut_icon_source),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showIconSourceMenu = true }) {
                    Text(
                        when (iconSource) {
                            WebAppShortcut.IconSource.Website -> stringResource(I18nR.string.web_app_shortcut_icon_source_website)
                            WebAppShortcut.IconSource.System -> stringResource(I18nR.string.web_app_shortcut_icon_source_system)
                            WebAppShortcut.IconSource.Custom -> stringResource(I18nR.string.web_app_shortcut_icon_source_custom)
                        }
                    )
                }
                DropdownMenuPopup(
                    expanded = showIconSourceMenu,
                    onDismissRequest = { showIconSourceMenu = false },
                ) {
                    // DropdownMenuGroup wraps its content in an opaque Surface - a bare
                    // DropdownMenuPopup has no background of its own, so this menu rendered
                    // see-through onto whatever was behind the sheet.
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        WebAppShortcut.IconSource.entries.forEach { source ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when (source) {
                                            WebAppShortcut.IconSource.Website -> stringResource(I18nR.string.web_app_shortcut_icon_source_website)
                                            WebAppShortcut.IconSource.System -> stringResource(I18nR.string.web_app_shortcut_icon_source_system)
                                            WebAppShortcut.IconSource.Custom -> stringResource(I18nR.string.web_app_shortcut_icon_source_custom)
                                        }
                                    )
                                },
                                onClick = {
                                    iconSource = source
                                    showIconSourceMenu = false
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.search_filter_apps),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Checkbox(checked = showInGrid, onCheckedChange = { showInGrid = it })
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.preference_screen_web_apps_panel),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Checkbox(checked = showInPanel, onCheckedChange = { showInPanel = it })
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.web_app_shortcut_renderer),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showRendererMenu = true }) {
                    Text(
                        WebReader.from(rendererPackage)?.let { it.network + " · " + stringResource(I18nR.string.ermis_text_view) }
                            ?: rendererPackage?.let { webAppBrowserLabel(context, it) }
                            ?: stringResource(I18nR.string.web_app_shortcut_renderer_embedded)
                    )
                }
                DropdownMenuPopup(
                    expanded = showRendererMenu,
                    onDismissRequest = { showRendererMenu = false },
                ) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.web_app_shortcut_renderer_embedded)) },
                            onClick = {
                                rendererPackage = null
                                showRendererMenu = false
                            },
                        )
                        WebReader.entries.forEach { reader ->
                            DropdownMenuItem(
                                text = { Text(reader.network + " · HTTPS · " + stringResource(I18nR.string.ermis_text_view)) },
                                onClick = {
                                    rendererPackage = reader.id
                                    faviconUrl = null
                                    notificationsEnabled = false
                                    showRendererMenu = false
                                },
                            )
                        }
                        if (supportedBrowsers.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.web_app_shortcut_renderer_none_detected)) },
                                enabled = false,
                                onClick = {},
                            )
                        }
                        for (pkg in supportedBrowsers) {
                            DropdownMenuItem(
                                text = { Text(webAppBrowserLabel(context, pkg)) },
                                onClick = {
                                    rendererPackage = pkg
                                    showRendererMenu = false
                                },
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                value = customCss,
                onValueChange = { customCss = it },
                label = { Text(stringResource(I18nR.string.web_app_shortcut_custom_css)) },
                supportingText = { Text(stringResource(I18nR.string.web_app_shortcut_custom_css_summary)) },
                minLines = 3,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.web_app_shortcut_enable_notifications),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Checkbox(checked = notificationsEnabled, onCheckedChange = { notificationsEnabled = it })
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.web_app_shortcut_ad_block),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                val adBlockLabels = mapOf(
                    WebAppShortcut.AdBlockMode.Global to stringResource(I18nR.string.web_app_shortcut_ad_block_global),
                    WebAppShortcut.AdBlockMode.On to stringResource(I18nR.string.web_app_shortcut_ad_block_on),
                    WebAppShortcut.AdBlockMode.Off to stringResource(I18nR.string.web_app_shortcut_ad_block_off),
                )
                TextButton(onClick = { showAdBlockMenu = true }) {
                    Text(adBlockLabels.getValue(adBlockMode))
                }
                DropdownMenuPopup(
                    expanded = showAdBlockMenu,
                    onDismissRequest = { showAdBlockMenu = false },
                ) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        for ((mode, text) in adBlockLabels) {
                            DropdownMenuItem(
                                text = { Text(text) },
                                onClick = {
                                    adBlockMode = mode
                                    showAdBlockMenu = false
                                },
                            )
                        }
                    }
                }
            }
            Text(
                text = stringResource(I18nR.string.web_app_shortcut_ad_block_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val cookieLabels = mapOf(
                WebAppShortcut.CookieMode.Global to stringResource(I18nR.string.web_app_shortcut_ad_block_global),
                WebAppShortcut.CookieMode.Accept to stringResource(I18nR.string.au5_webapps3_cookie_accept),
                WebAppShortcut.CookieMode.Block to stringResource(I18nR.string.au5_webapps3_cookie_block),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.au4_webapps2_cookies),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showCookieMenu = true }) {
                    Text(cookieLabels.getValue(cookieOptions.cookies))
                }
                DropdownMenuPopup(
                    expanded = showCookieMenu,
                    onDismissRequest = { showCookieMenu = false },
                ) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        for ((mode, text) in cookieLabels) {
                            DropdownMenuItem(
                                text = { Text(text) },
                                onClick = {
                                    cookieOptions = cookieOptions.copy(cookies = mode)
                                    showCookieMenu = false
                                },
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(I18nR.string.au4_webapps2_third_party_cookies),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showThirdPartyMenu = true }) {
                    Text(cookieLabels.getValue(cookieOptions.thirdPartyCookies))
                }
                DropdownMenuPopup(
                    expanded = showThirdPartyMenu,
                    onDismissRequest = { showThirdPartyMenu = false },
                ) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        for ((mode, text) in cookieLabels) {
                            DropdownMenuItem(
                                text = { Text(text) },
                                onClick = {
                                    cookieOptions = cookieOptions.copy(thirdPartyCookies = mode)
                                    showThirdPartyMenu = false
                                },
                            )
                        }
                    }
                }
            }
            Text(
                text = stringResource(
                    if (profilesSupported) I18nR.string.au5_webapps3_cookies_isolated
                    else I18nR.string.au5_webapps3_cookies_unsupported
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (existing != null) {
                TextButton(onClick = {
                    WebAppProfiles.clear(existing.key) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(I18nR.string.au5_webapps3_clear_done),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }) {
                    Text(stringResource(I18nR.string.au5_webapps3_clear_this))
                }
            }

            if (groupsEnabled && groups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(I18nR.string.web_app_group_label),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showGroupMenu = true }) {
                        Text(
                            groupId?.let { id -> groups.find { it.id == id }?.name }
                                ?: stringResource(I18nR.string.web_app_group_none)
                        )
                    }
                    DropdownMenuPopup(
                        expanded = showGroupMenu,
                        onDismissRequest = { showGroupMenu = false },
                    ) {
                        DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.web_app_group_none)) },
                                onClick = {
                                    groupId = null
                                    showGroupMenu = false
                                },
                            )
                            groups.forEach { group ->
                                DropdownMenuItem(
                                    text = { Text(group.name) },
                                    onClick = {
                                        groupId = group.id
                                        showGroupMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
                TextButton(
                    enabled = label.isNotBlank() &&
                        (!WebReader.reserved(rendererPackage) || !url.trim().startsWith("http://", true)) &&
                        url.trim().removePrefix("https://").removePrefix("http://").isNotBlank(),
                    onClick = {
                        onSave(
                            label.trim(), url.trim(), iconUri, faviconUrl, rendererPackage,
                            showInGrid, showInPanel, iconSource, customCss.trim().ifBlank { null },
                            notificationsEnabled, groupId, adBlockMode, cookieOptions
                        )
                    }
                ) {
                    Text(stringResource(I18nR.string.save))
                }
            }
        }

        if (showIconPicker) TelosBottomSheet(
            onDismissRequest = { showIconPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column {
                PrimaryScrollableTabRow(selectedTabIndex = iconPickerTab.ordinal, edgePadding = 0.dp) {
                    Tab(
                        selected = iconPickerTab == IconPickerTab.IconPack,
                        onClick = { iconPickerTab = IconPickerTab.IconPack },
                        text = { Text(stringResource(I18nR.string.web_app_icon_picker_tab_icon_pack)) },
                    )
                    Tab(
                        selected = iconPickerTab == IconPickerTab.Photo,
                        onClick = { iconPickerTab = IconPickerTab.Photo },
                        text = { Text(stringResource(I18nR.string.web_app_icon_picker_tab_photo)) },
                    )
                    Tab(
                        selected = iconPickerTab == IconPickerTab.Favicon,
                        onClick = { iconPickerTab = IconPickerTab.Favicon },
                        text = { Text(stringResource(I18nR.string.web_app_icon_picker_tab_favicon)) },
                    )
                }
                // The lazy icon grid receives the space left after the tabs and system bars.
                Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 560.dp)) {
                    when (iconPickerTab) {
                        IconPickerTab.IconPack -> {
                            IconPicker(
                                searchable = WebAppIconPickerTarget,
                                onSelect = { customIcon ->
                                    scope.launch {
                                        val path = onExportIconPackIcon(customIcon, iconSizePx)
                                        if (path != null) {
                                            iconUri = path
                                            iconSource = WebAppShortcut.IconSource.Custom
                                        }
                                        showIconPicker = false
                                    }
                                },
                            )
                        }

                        IconPickerTab.Photo -> {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                OutlinedButton(onClick = {
                                    pickIconLauncher.launch("image/*")
                                    showIconPicker = false
                                }) {
                                    Text(stringResource(I18nR.string.web_app_shortcut_pick_icon))
                                }
                            }
                        }

                        IconPickerTab.Favicon -> {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (findingFavicon) {
                                    CircularProgressIndicator()
                                } else {
                                    TextButton(
                                        enabled = url.isNotBlank() && !WebReader.reserved(rendererPackage),
                                        onClick = {
                                            findingFavicon = true
                                            scope.launch {
                                                val favicon = onFindFavicon(url)
                                                findingFavicon = false
                                                if (favicon != null) {
                                                    faviconUrl = favicon
                                                    iconSource = WebAppShortcut.IconSource.Website
                                                }
                                                showIconPicker = false
                                            }
                                        },
                                    ) {
                                        Text(stringResource(I18nR.string.web_app_shortcut_detect_icon))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun webAppBrowserLabel(context: Context, packageName: String): String {
    return try {
        context.packageManager.getApplicationInfo(packageName, 0)
            .loadLabel(context.packageManager)
            .toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }
}
