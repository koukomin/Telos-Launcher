package de.mm20.launcher2.ui.appmanagement

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import de.mm20.launcher2.appmanagement.BrowserAppInfo
import de.mm20.launcher2.appmanagement.TelosLinkRouter
import de.mm20.launcher2.appmanagement.TelosUrlSanitizer
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.ui.LinkRouterSettings
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.theme.LauncherTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class TelosLinkRouterActivity : ComponentActivity(), KoinComponent {

    private val freezeManager: FreezeManager get() = get()
    private val linkRouterSettings: LinkRouterSettings get() = get()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rawUrl = intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""

        CoroutineScope(Dispatchers.IO).launch {
            val strip = linkRouterSettings.stripTrackingParams.first()
            val cleanUrl = if (strip) TelosUrlSanitizer.sanitizeUrl(rawUrl) else rawUrl
            val knownPackages: Set<String> = linkRouterSettings.knownBrowserPackages.first()
            val defaultPkg: String? = linkRouterSettings.defaultBrowserPackage.first()

            val browsers = TelosLinkRouter.discoverBrowsers(this@TelosLinkRouterActivity, freezeManager, knownPackages)
            val updatedKnown = java.util.HashSet(knownPackages)
            for (b in browsers) {
                updatedKnown.add(b.packageName)
            }
            if (updatedKnown != knownPackages) {
                linkRouterSettings.setKnownBrowserPackages(updatedKnown)
            }

            // Direct route if default browser is configured and valid
            if (defaultPkg != null && defaultPkg.length > 0 && defaultPkg != packageName && browsers.any { it.packageName == defaultPkg }) {
                TelosLinkRouter.openUrlInPackage(this@TelosLinkRouterActivity, freezeManager, defaultPkg, cleanUrl)
                withContext(Dispatchers.Main) { finish() }
                return@launch
            }

            withContext(Dispatchers.Main) {
                setContent {
                    LauncherTheme {
                        LinkRouterSheet(
                            initialUrl = cleanUrl,
                            browsers = browsers,
                            onSelectBrowser = { pkg, finalUrl ->
                                CoroutineScope(Dispatchers.IO).launch {
                                    TelosLinkRouter.openUrlInPackage(this@TelosLinkRouterActivity, freezeManager, pkg, finalUrl)
                                    withContext(Dispatchers.Main) { finish() }
                                }
                            },
                            onExpandRedirect = { currentUrl, onExpanded ->
                                CoroutineScope(Dispatchers.IO).launch {
                                    val expanded = TelosLinkRouter.expandRedirectUrl(currentUrl)
                                    withContext(Dispatchers.Main) { onExpanded(expanded) }
                                }
                            },
                            onDismiss = { finish() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkRouterSheet(
    initialUrl: String,
    browsers: List<BrowserAppInfo>,
    onSelectBrowser: (String, String) -> Unit,
    onExpandRedirect: (String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var isExpanding by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    painter = painterResource(id = de.mm20.launcher2.base.R.drawable.ic_glyph_link_router),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = stringResource(I18nR.string.telos_link_router_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = currentUrl,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    OutlinedButton(
                        onClick = {
                            isExpanding = true
                            onExpandRedirect(currentUrl) { expanded ->
                                currentUrl = expanded
                                isExpanding = false
                            }
                        },
                        enabled = !isExpanding,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(if (isExpanding) "..." else stringResource(I18nR.string.telos_link_router_expand))
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(browsers) { browser ->
                    val iconDrawable = browser.icon
                    Surface(
                        onClick = { onSelectBrowser(browser.packageName, currentUrl) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (iconDrawable != null) {
                                Image(
                                    bitmap = iconDrawable.toBitmap(48, 48).asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Text(
                                text = browser.label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            if (browser.isFrozen) {
                                Text(
                                    text = "❄️ " + stringResource(I18nR.string.freeze_dashboard_frozen_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
