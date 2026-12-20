package de.mm20.launcher2.ui.webapp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.ViewGroup
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.preferences.ui.WebAppBrowsingSettings
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.ui.applock.WebAppLockActivity
import de.mm20.launcher2.ui.applock.WebAppOpenGrants
import de.mm20.launcher2.ui.applock.WebAppAccess
import de.mm20.launcher2.ui.applock.WEB_APP_AUTH_GRANT
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideSettings
import de.mm20.launcher2.ui.overlays.OverlayHost
import de.mm20.launcher2.ui.settings.SettingsActivity
import de.mm20.launcher2.ui.settings.webapps.EditWebAppShortcutSheet
import de.mm20.launcher2.ui.theme.LauncherTheme
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.webappspanel.WebAppsPanelManager
import de.mm20.launcher2.webapp.WebAppLaunchContract
import de.mm20.launcher2.webapp.WebAppLockLaunchContract
import de.mm20.launcher2.webappshortcuts.WebAppShortcutRepository
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.koin.core.component.get
import org.koin.compose.koinInject
import org.koin.android.ext.android.inject

/**
 * The embedded WebView renderer for a WebAppShortcut (the default, and the silent fallback when
 * a chosen Custom Tabs browser is no longer installed/no longer supports Custom Tabs). Reached
 * only via an implicit intent by class name - see [WebAppLaunchContract] and
 * [de.mm20.launcher2.webappshortcuts.WebAppShortcutImpl.launch].
 */
class WebAppActivity : BaseActivity() {
    private val appLockSettings: AppLockSettings by inject()
    private val savedShortcuts: SavableSearchableRepository by inject()
    private val browsingSettings: WebAppBrowsingSettings by inject()
    private var authenticatedKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val url = intent.getStringExtra(WebAppLaunchContract.EXTRA_URL) ?: return finish()
        val label = intent.getStringExtra(WebAppLaunchContract.EXTRA_LABEL) ?: ""
        val customCss = intent.getStringExtra(WebAppLaunchContract.EXTRA_CUSTOM_CSS)
        val shortcutKey = intent.getStringExtra(WebAppLaunchContract.EXTRA_KEY)

        lifecycleScope.launch {
            try {
                val locked = if (shortcutKey == null) emptySet() else appLockSettings.lockedWebAppShortcuts.first()
                when (WebAppOpenGrants.access(shortcutKey, locked, savedInstanceState?.getString(AUTHENTICATED_KEY),
                    intent.getStringExtra(WEB_APP_AUTH_GRANT))) {
                    WebAppAccess.NeedsAuthentication -> {
                        requestUnlock(requireNotNull(shortcutKey), url, label, customCss)
                        return@launch
                    }
                    WebAppAccess.Authenticated -> authenticatedKey = shortcutKey
                    WebAppAccess.Unlocked -> Unit
                }
                showWebView(url, label, customCss, shortcutKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                finish() // Never load a saved shortcut if its lock state could not be read.
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        authenticatedKey?.let { outState.putString(AUTHENTICATED_KEY, it) }
        super.onSaveInstanceState(outState)
    }

    private fun requestUnlock(key: String, url: String, label: String, customCss: String?) {
        startActivity(Intent(this, WebAppLockActivity::class.java).apply {
            putExtra(WebAppLockLaunchContract.EXTRA_KEY, key)
            putExtra(WebAppLockLaunchContract.EXTRA_URL, url)
            putExtra(WebAppLockLaunchContract.EXTRA_LABEL, label)
            putExtra(WebAppLockLaunchContract.EXTRA_CUSTOM_CSS, customCss)
        })
        finish()
    }

    private fun showWebView(url: String, label: String, customCss: String?, shortcutKey: String?) {
        createNotificationChannel()

        setContent {
            LauncherTheme {
                ProvideSettings {
                    // EditWebAppShortcutSheet (like every other BottomSheet in the app) renders
                    // itself via Overlay/LocalOverlayManager, which without an OverlayHost ancestor
                    // falls back to a fresh, unwatched OverlayManager - the sheet would register
                    // itself but nothing would ever draw it, so the "Edit this web app" menu
                    // action would silently no-op.
                    OverlayHost(modifier = Modifier.fillMaxSize()) {
                        if (shortcutKey != null) {
                            val saved: de.mm20.launcher2.searchable.SavableSearchableRepository = koinInject()
                            val items by remember(saved, shortcutKey) {
                                saved.getByKeys(listOf(shortcutKey))
                            }.collectAsStateWithLifecycle(initialValue = null)
                            val pin = items?.singleOrNull() as? WebAppShortcut ?: return@OverlayHost
                            if (de.mm20.launcher2.search.WebReader.reserved(pin.rendererPackage)) {
                                ProtectedReader(pin, onClose = { finish() })
                                return@OverlayHost
                            }
                        }
                        WebAppScreen(
                            url = url,
                            label = label,
                            customCss = customCss,
                            shortcutKey = shortcutKey,
                            initialAuthenticated = shortcutKey != null && authenticatedKey == shortcutKey,
                            onLockRequired = { key -> requestUnlock(key, url, label, customCss) },
                            onOpenExternally = { openExternally(it) },
                            onClose = { finish() },
                        )
                    }
                }
            }
        }
    }

    private fun openExternally(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = getString(I18nR.string.notification_channel_web_apps)
            val descriptionText = getString(I18nR.string.notification_channel_web_apps_description)
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    inner class WebAppNotificationBridge(
        private val label: String,
        private val shortcutKey: String?,
        private val shortcutUrl: String,
        private val shortcutCss: String?,
    ) {
        @JavascriptInterface
        fun showNotification(title: String, body: String, tag: String?) {
            val key = shortcutKey ?: return
            val canPost = runCatching {
                // Removing a JavaScript interface only takes effect after the next page load.
                kotlinx.coroutines.runBlocking {
                    val current = savedShortcuts.getByKeys(listOf(key)).first().singleOrNull() as? WebAppShortcut
                    if (!canPostWebAppNotification(current, shortcutUrl)) return@runBlocking false
                    !browsingSettings.groupsEnabled.first() ||
                        browsingSettings.groups.first().firstOrNull { key in it.appKeys }?.notificationsEnabled != false
                }
            }.getOrDefault(false)
            if (!canPost) return

            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val launchIntent = Intent(this@WebAppActivity, WebAppLockActivity::class.java).apply {
                putExtra(WebAppLockLaunchContract.EXTRA_KEY, key)
                putExtra(WebAppLockLaunchContract.EXTRA_URL, shortcutUrl)
                putExtra(WebAppLockLaunchContract.EXTRA_LABEL, label)
                putExtra(WebAppLockLaunchContract.EXTRA_CUSTOM_CSS, shortcutCss)
                action = Intent.ACTION_VIEW
                data = android.net.Uri.Builder().scheme("telos-webapp-notification")
                    .authority(packageName).appendPath(key).build()
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }

            val pendingIntent = PendingIntent.getActivity(
                this@WebAppActivity,
                key.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(this@WebAppActivity, CHANNEL_ID)
                .setSmallIcon(BaseR.drawable.language_24px)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText(label)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            runCatching { nm.notify(webAppNotificationTag(key, shortcutUrl, tag), 0, notification) }
        }
    }

    companion object {
        private const val CHANNEL_ID = "web_app_notifications"
        private const val AUTHENTICATED_KEY = "de.mm20.launcher2.webapp.AUTHENTICATED_KEY"
    }
}

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebAppScreen(
    url: String,
    label: String,
    customCss: String?,
    shortcutKey: String?,
    initialAuthenticated: Boolean,
    onLockRequired: (String) -> Unit,
    onOpenExternally: (String) -> Unit,
    onClose: () -> Unit,
) {
    var currentUrl by remember { mutableStateOf(url) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showAppMenu by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }
    var swipedKey by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val switchScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val browsingSettings: WebAppBrowsingSettings = koinInject()
    val appLockSettings: AppLockSettings = koinInject()
    val webAppShortcutRepository: WebAppShortcutRepository = koinInject()
    val panelManager: WebAppsPanelManager = koinInject()

    val adBlockEnabled by browsingSettings.adBlockEnabled.collectAsStateWithLifecycle(true)
    val adBlockEnabledState = rememberUpdatedState(adBlockEnabled)
    val adBlocker = remember { WebAdBlocker(context) }
    val zoomControlsEnabled by browsingSettings.zoomControlsEnabled.collectAsStateWithLifecycle(true)
    val telosStyleEnabled by browsingSettings.telosStyleEnabled.collectAsStateWithLifecycle(false)
    val trackingParamStrippingEnabled by browsingSettings.trackingParamStrippingEnabled.collectAsStateWithLifecycle(true)
    val trackingParamStrippingEnabledState = rememberUpdatedState(trackingParamStrippingEnabled)
    val topBarAtBottom by browsingSettings.topBarAtBottom.collectAsStateWithLifecycle(false)
    val swipeToSwitchEnabled by browsingSettings.swipeToSwitchEnabled.collectAsStateWithLifecycle(true)
    val groupsEnabled by browsingSettings.groupsEnabled.collectAsStateWithLifecycle(false)
    val groups by browsingSettings.groups.collectAsStateWithLifecycle(emptyList())
    val lockedShortcuts by remember(appLockSettings) {
        appLockSettings.lockedWebAppShortcuts.map<Set<String>, Set<String>?> { it }
    }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(shortcutKey, lockedShortcuts, initialAuthenticated) {
        if (shortcutKey != null && !initialAuthenticated && shortcutKey in lockedShortcuts.orEmpty()) {
            onLockRequired(shortcutKey)
        }
    }
    if (shortcutKey != null && !initialAuthenticated && shortcutKey in lockedShortcuts.orEmpty()) return

    val userAgentMode by browsingSettings.userAgentMode.collectAsStateWithLifecycle("default")
    val customUserAgent by browsingSettings.customUserAgent.collectAsStateWithLifecycle("")
    val cookiesEnabled by browsingSettings.cookiesEnabled.collectAsStateWithLifecycle(true)
    val thirdPartyCookiesEnabled by browsingSettings.thirdPartyCookiesEnabled.collectAsStateWithLifecycle(false)
    val defaultUserAgent = remember { android.webkit.WebSettings.getDefaultUserAgent(context) }

    val activity = LocalActivity.current as WebAppActivity

    // Each shortcut - including the one this screen was launched with - gets its own WebView, so
    // its back/forward history is never contaminated by a different web app's navigation. Swiping
    // only changes which already-created WebView is attached to the container below; it's never a
    // shared loadUrl() the way it used to be. Only shortcuts using the embedded renderer are
    // included - one configured for Custom Tabs can't be shown here at all.
    val shortcutUpdates = remember(webAppShortcutRepository) { webAppShortcutRepository.search("", false) }
    val shortcuts by shortcutUpdates.collectAsStateWithLifecycle(emptyList())
    val savedItems: de.mm20.launcher2.searchable.SavableSearchableRepository = koinInject()
    val visibilityUpdates = remember(savedItems) {
        savedItems.getKeys(
            includeTypes = listOf("webappshortcut"),
            minVisibility = de.mm20.launcher2.searchable.VisibilityLevel.Default,
        ).map { it.toSet() }
    }
    val visibleKeys by visibilityUpdates.collectAsStateWithLifecycle(emptySet())
    val embeddedShortcuts = remember(shortcuts, groups, groupsEnabled, shortcutKey, visibleKeys) {
        val allEmbedded = shortcuts.filter {
            it.rendererPackage == null && (it.key == shortcutKey || it.key in visibleKeys)
        }.sortedBy { it.order }
        if (!groupsEnabled || shortcutKey == null) return@remember allEmbedded

        val currentGroup = groups.find { it.appKeys.contains(shortcutKey) }
        if (currentGroup == null) {
            // Only show ungrouped apps
            allEmbedded.filter { pkg -> groups.none { it.appKeys.contains(pkg.key) } }
        } else {
            // Only show apps in the same group
            allEmbedded.filter { currentGroup.appKeys.contains(it.key) }
        }
    }
    val currentEmbeddedShortcuts = rememberUpdatedState(embeddedShortcuts)
    val initialIndex = remember(embeddedShortcuts, shortcutKey) {
        embeddedShortcuts.indexOfFirst { it.key == shortcutKey }.coerceAtLeast(0)
    }
    val activeShortcut = embeddedShortcuts.firstOrNull { it.key == swipedKey }?.takeIf {
        it.key == shortcutKey || (lockedShortcuts != null && it.key !in lockedShortcuts!!)
    }
    val editTarget = activeShortcut
        ?: embeddedShortcuts.find { it.key == shortcutKey }

    // Stable identity for the screen's own initial content - falls back to the url itself if this
    // screen wasn't launched with a shortcut key at all (defensive; shouldn't happen in practice).
    val initialKey = remember(shortcutKey, url) { shortcutKey ?: "url:$url" }
    val activeKey = activeShortcut?.key ?: initialKey

    // Per-key metadata lookups, kept live via rememberUpdatedState so an edit to a shortcut (CSS,
    // notifications, label) takes effect on that web app's next page load without needing to
    // recreate its WebView. Resolved against the FULL shortcuts list (not the group-filtered
    // [embeddedShortcuts]) so the initial shortcut always resolves even if group filtering would
    // otherwise exclude it from the swipe list.
    val shortcutsState = rememberUpdatedState(shortcuts)
    fun shortcutForKey(key: String) =
        shortcutsState.value.find { it.key == (if (key == initialKey) shortcutKey else key) }
    fun cssForKey(key: String): String? =
        shortcutForKey(key)?.customCss ?: customCss.takeIf { key == initialKey }
    /** Per web app ad blocker mode wins over the global setting unless it is set to Global. */
    fun adBlockEnabledForKey(key: String): Boolean =
        when (shortcutForKey(key)?.adBlockMode) {
            WebAppShortcut.AdBlockMode.On -> true
            WebAppShortcut.AdBlockMode.Off -> false
            else -> adBlockEnabledState.value
        }
    fun notificationsEnabledForKey(key: String): Boolean =
        shortcutForKey(key)?.notificationsEnabled ?: false
    fun labelForKey(key: String): String =
        shortcutForKey(key)?.let { it.labelOverride ?: it.label } ?: label

    val displayLabel = labelForKey(activeKey)
    val activeNotificationsEnabled = notificationsEnabledForKey(activeKey)

    if (activeNotificationsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val permissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { _ -> }

        LaunchedEffect(activeKey) {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val webViewEntries = remember { mutableMapOf<String, WebView>() }
    val scheme = MaterialTheme.colorScheme
    val telosScript = remember(telosStyleEnabled, scheme) {
        telosWebStyleScript(if (telosStyleEnabled) TelosWebPalette(
            scheme.surface.toArgb(), scheme.onSurface.toArgb(), scheme.primary.toArgb(),
            scheme.onPrimary.toArgb(), scheme.outline.toArgb(), scheme.surface.luminance() < 0.5f,
        ) else null)
    }
    val telosScriptState = rememberUpdatedState(telosScript)
    LaunchedEffect(telosScript, activeKey) {
        webViewEntries.values.forEach { it.evaluateJavascript(telosScript, null) }
    }
    // Cookie manager of each web app's own profile; a key is absent when profiles are unavailable
    // (then the shared, process wide CookieManager and the global cookie settings apply).
    val profileCookieManagers = remember { mutableMapOf<String, CookieManager>() }
    val cookiesEnabledState = rememberUpdatedState(cookiesEnabled)
    val thirdPartyCookiesEnabledState = rememberUpdatedState(thirdPartyCookiesEnabled)
    fun applyCookiePolicy(key: String, webView: WebView) {
        val profileManager = profileCookieManagers[key]
        val manager = profileManager ?: CookieManager.getInstance()
        val options = if (profileManager != null) shortcutForKey(key)?.cookieOptions else null
        val accept = when (options?.cookies) {
            WebAppShortcut.CookieMode.Accept -> true
            WebAppShortcut.CookieMode.Block -> false
            else -> cookiesEnabledState.value
        }
        val thirdParty = when (options?.thirdPartyCookies) {
            WebAppShortcut.CookieMode.Accept -> true
            WebAppShortcut.CookieMode.Block -> false
            else -> thirdPartyCookiesEnabledState.value
        }
        manager.setAcceptCookie(accept)
        manager.setAcceptThirdPartyCookies(webView, accept && thirdParty)
    }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    val activeKeyState = rememberUpdatedState(activeKey)

    // Observe policy for the entire lifetime of these WebViews. An offscreen app can still
    // have in-flight loads while the activity is stopped or another shortcut is displayed.
    var permittedKeys by remember { mutableStateOf(emptySet<String>()) }
    fun releaseView(key: String) {
        val view = webViewEntries.remove(key) ?: return
        if (activeWebView === view) activeWebView = null
        profileCookieManagers.remove(key)
        view.stopLoading()
        view.removeJavascriptInterface("WebAppNotificationBridge")
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }
    LaunchedEffect(shortcutUpdates, visibilityUpdates, appLockSettings, shortcutKey, initialAuthenticated) {
        combine(shortcutUpdates, visibilityUpdates, appLockSettings.lockedWebAppShortcuts) { apps, visible, locks ->
            buildSet {
                if (shortcutKey == null) add(initialKey)
                apps.forEach { app ->
                    if (canKeepEmbeddedWebApp(
                            renderer = app.rendererPackage,
                            isInitialShortcut = app.key == shortcutKey,
                            visible = app.key in visible,
                            locked = app.key in locks,
                            initialAuthenticated = initialAuthenticated,
                        )
                    ) add(app.key)
                }
            }
        }.catch { emit(emptySet()) }.collect { permitted ->
            permittedKeys = permitted
            webViewEntries.keys.filterNot(permitted::contains).forEach(::releaseView)
        }
    }
    DisposableEffect(Unit) {
        onDispose { webViewEntries.keys.toList().forEach(::releaseView) }
    }

    BackHandler(enabled = true) {
        val wv = activeWebView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    val swipeThresholdPx = with(density) { 72.dp.toPx() }

    fun switchTo(index: Int) {
        val target = embeddedShortcuts.getOrNull(index) ?: return
        if (target.key == shortcutKey) {
            swipedKey = target.key
        } else {
            switchScope.launch {
                try {
                    if (target.key in appLockSettings.lockedWebAppShortcuts.first()) {
                        target.launch(context, null)
                    } else {
                        if (currentEmbeddedShortcuts.value.any { it.key == target.key }) swipedKey = target.key
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the current page if the lock state cannot be read.
                }
            }
        }
    }

    // A hand-rolled Row instead of CenterAlignedTopAppBar: that composable's navigationIcon slot
    // is sized for exactly one icon, so a second one (the back arrow, alongside close) ended up
    // overlapping it instead of sitting beside it - there's no supported way to widen that slot.
    val topBar: @Composable () -> Unit = {
        Surface(
            modifier = if (telosStyleEnabled) Modifier.telosTechSurface(
                borderColor = scheme.primary, shape = MaterialTheme.shapes.medium,
            ) else Modifier,
            color = if (telosStyleEnabled) Color.Transparent else scheme.surface,
            contentColor = scheme.onSurface,
            tonalElevation = 3.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Insets sit outside the content's minimum height; labels may grow with text scale.
                    .windowInsetsPadding(if (topBarAtBottom) WindowInsets.navigationBars else WindowInsets.statusBars)
                    .heightIn(min = 64.dp)
                    .pointerInput(embeddedShortcuts, swipeToSwitchEnabled, lockedShortcuts) {
                        if (!swipeToSwitchEnabled || embeddedShortcuts.size <= 1) return@pointerInput
                        var dragAccumulator = 0f
                        detectHorizontalDragGestures(
                            onDragEnd = { dragAccumulator = 0f },
                            onDragCancel = { dragAccumulator = 0f },
                        ) { change, dragAmount ->
                            change.consume()
                            dragAccumulator += dragAmount
                            val base = embeddedShortcuts.indexOfFirst { it.key == swipedKey }.takeIf { it >= 0 } ?: initialIndex
                            if (dragAccumulator > swipeThresholdPx) {
                                dragAccumulator = 0f
                                switchTo((base - 1 + embeddedShortcuts.size) % embeddedShortcuts.size)
                            } else if (dragAccumulator < -swipeThresholdPx) {
                                dragAccumulator = 0f
                                switchTo((base + 1) % embeddedShortcuts.size)
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        painterResource(BaseR.drawable.close_24px),
                        contentDescription = stringResource(I18nR.string.menu_back),
                    )
                }
                IconButton(onClick = { activeWebView?.goBack() }, enabled = canGoBack) {
                    Icon(
                        painterResource(BaseR.drawable.arrow_back_24px),
                        contentDescription = stringResource(I18nR.string.web_app_go_back),
                    )
                }
                Box(Modifier.weight(1f)) {
                    if (embeddedShortcuts.size > 1) {
                        val description = "$displayLabel · ${stringResource(I18nR.string.preference_category_app_lock_web_apps)}"
                        TextButton(onClick = { showAppMenu = true }, modifier = Modifier.fillMaxWidth()
                            .semantics { contentDescription = description }) {
                            Text(displayLabel, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                        }
                    } else {
                        Text(displayLabel, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleLarge)
                    }
                    DropdownMenu(expanded = showAppMenu, onDismissRequest = { showAppMenu = false },
                        containerColor = virtualAppPopup()) {
                        embeddedShortcuts.forEachIndexed { index, shortcut ->
                            DropdownMenuItem(text = { Text(shortcut.labelOverride ?: shortcut.label) }, onClick = {
                                showAppMenu = false
                                switchTo(index)
                            })
                        }
                    }
                }
                IconButton(onClick = { activeWebView?.goForward() }, enabled = canGoForward) {
                    Icon(
                        painterResource(BaseR.drawable.arrow_forward_24px),
                        contentDescription = stringResource(I18nR.string.web_app_go_forward),
                    )
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            painterResource(BaseR.drawable.more_vert_24px),
                            contentDescription = stringResource(I18nR.string.action_more_actions),
                        )
                    }
                    DropdownMenuPopup(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                    ) {
                        // DropdownMenuGroup wraps its content in an opaque Surface (unlike a bare
                        // DropdownMenuPopup, which has no background of its own) - without it,
                        // this menu rendered see-through onto whatever the WebView underneath was
                        // showing, so e.g. white page content made the menu's own text unreadable.
                        DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.web_app_open_externally)) },
                                onClick = {
                                    showMenu = false
                                    if (activeKey in permittedKeys && activeWebView != null) onOpenExternally(currentUrl)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.dl_p3_download_with_telos)) },
                                onClick = {
                                    showMenu = false
                                    if (activeKey in permittedKeys && activeWebView != null) {
                                        de.mm20.launcher2.ui.downloads.openInTelosDownloads(context, currentUrl)
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.web_app_settings)) },
                                onClick = {
                                    showMenu = false
                                    context.startActivity(
                                        Intent(context, SettingsActivity::class.java).apply {
                                            putExtra(
                                                SettingsActivity.EXTRA_ROUTE,
                                                SettingsActivity.ROUTE_WEB_APPS,
                                            )
                                        }
                                    )
                                },
                            )
                            if (editTarget != null) {
                                var watchEnabled by remember(editTarget.key) {
                                    mutableStateOf(WebAppPageWatch.enabled(context, editTarget.key))
                                }
                                if (watchEnabled || (editTarget.key in visibleKeys &&
                                        editTarget.key !in lockedShortcuts.orEmpty() && WebAppPageWatch.eligible(editTarget))) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(I18nR.string.hc_check_for_updates) + " · " +
                                            stringResource(I18nR.string.hc_background)) },
                                        trailingIcon = { Checkbox(checked = watchEnabled, onCheckedChange = null) },
                                        onClick = {
                                            runCatching {
                                                WebAppPageWatch.setEnabled(context, editTarget, !watchEnabled)
                                            }
                                            watchEnabled = WebAppPageWatch.enabled(context, editTarget.key)
                                            showMenu = false
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(I18nR.string.web_app_shortcut_edit)) },
                                    onClick = {
                                        showMenu = false
                                        showEditSheet = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = { if (!topBarAtBottom) topBar() },
        bottomBar = { if (topBarAtBottom) topBar() },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { container ->
                    // Zoom controls setting applies live to every already created WebView
                    val resolvedUserAgent = de.mm20.launcher2.ui.settings.webapps.WebAppUserAgents
                        .resolve(userAgentMode, customUserAgent) ?: defaultUserAgent
                    // Cookie policy is applied per web app (own profile) before any load.
                    webViewEntries.forEach { (entryKey, it) ->
                        it.settings.setSupportZoom(zoomControlsEnabled)
                        it.settings.builtInZoomControls = zoomControlsEnabled
                        if (it.settings.userAgentString != resolvedUserAgent) {
                            it.settings.userAgentString = resolvedUserAgent
                        }
                        applyCookiePolicy(entryKey, it)
                    }
                    val key = activeKey
                    if (key !in permittedKeys) {
                        container.removeAllViews()
                        return@AndroidView
                    }
                    val isNewWebView = key !in webViewEntries
                    val wv = webViewEntries.getOrPut(key) {
                        val keyNotificationsEnabled = notificationsEnabledForKey(key)
                        WebView(container.context).apply {
                            // The profile must be chosen before anything else touches the WebView.
                            WebAppProfiles.attach(this, shortcutForKey(key)?.key)?.let {
                                profileCookieManagers[key] = it
                            }
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.setSupportZoom(zoomControlsEnabled)
                            settings.builtInZoomControls = zoomControlsEnabled
                            settings.displayZoomControls = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.userAgentString = resolvedUserAgent
                            applyCookiePolicy(key, this)

                            if (keyNotificationsEnabled) {
                                val bridgeKey = if (key == initialKey) shortcutKey else key
                                val bridgeUrl = if (key == initialKey) url else shortcutForKey(key)?.url ?: url
                                val bridge = activity.WebAppNotificationBridge(
                                    labelForKey(key), bridgeKey, bridgeUrl, cssForKey(key),
                                )
                                addJavascriptInterface(bridge, "WebAppNotificationBridge")
                                val origin = webAppNotificationOrigin(bridgeUrl)
                                if (origin != null &&
                                    WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
                                    WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                                ) {
                                    // WebView places this channel before document-start scripts.
                                    // Keep the later bridge for older WebViews and redirected pages.
                                    runCatching {
                                        WebViewCompat.addWebMessageListener(this, "TelosEarlyNotification", setOf(origin)) {
                                                _, message, _, isMainFrame, _ ->
                                            if (isMainFrame) {
                                                val payload = runCatching {
                                                    message.data?.takeIf { it.length <= 32_768 }?.let(::JSONObject)
                                                }.getOrNull()
                                                if (payload != null) {
                                                    activity.lifecycleScope.launch(Dispatchers.IO) {
                                                        bridge.showNotification(
                                                            payload.optString("title"), payload.optString("body"), payload.optString("tag"),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        WebViewCompat.addDocumentStartJavaScript(this, notificationPolyfillScript(), setOf(origin))
                                    }
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                    super.onPageFinished(view, loadedUrl)
                                    view?.evaluateJavascript(telosScriptState.value, null)
                                    // Background WebViews (of a web app the user swiped away
                                    // from) can still finish loading in-flight requests; only
                                    // the currently active one should update the toolbar state.
                                    if (key != activeKeyState.value) return
                                    if (loadedUrl != null) currentUrl = loadedUrl
                                    canGoBack = view?.canGoBack() ?: false
                                    canGoForward = view?.canGoForward() ?: false
                                    val css = cssForKey(key)
                                    if (!css.isNullOrBlank()) {
                                        view?.evaluateJavascript(injectCssScript(css), null)
                                    }
                                    if (keyNotificationsEnabled) {
                                        view?.evaluateJavascript(notificationPolyfillScript(), null)
                                    }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): WebResourceResponse? {
                                    if (adBlockEnabledForKey(key) && adBlocker.shouldBlock(request.url.host)) {
                                        return adBlocker.blockedResponse()
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): Boolean {
                                    if (trackingParamStrippingEnabledState.value && request.isForMainFrame && request.method == "GET") {
                                        val original = request.url.toString()
                                        val stripped = TrackingParamStripper.strip(original)
                                        if (stripped != original) {
                                            view.loadUrl(stripped)
                                            return true
                                        }
                                    }
                                    return super.shouldOverrideUrlLoading(view, request)
                                }
                            }
                            setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
                                try {
                                    val fileName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType)
                                    val request = DownloadManager.Request(downloadUrl.toUri())
                                        .setMimeType(mimeType)
                                        .addRequestHeader("User-Agent", userAgent)
                                        .setDescription(fileName)
                                        .setTitle(fileName)
                                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                    // getCookie() is null without cookies and addRequestHeader() throws on null
                                    (profileCookieManagers[key] ?: CookieManager.getInstance()).getCookie(downloadUrl)?.let { request.addRequestHeader("cookie", it) }
                                    context.getSystemService<DownloadManager>()?.enqueue(request)
                                    Toast.makeText(
                                        context,
                                        context.getString(I18nR.string.web_app_download_started, fileName),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } catch (e: Exception) {
                                    // blob:/data: URLs and other non-HTTP schemes cannot be handled by DownloadManager
                                    android.util.Log.w("WebAppActivity", "Download failed", e)
                                }
                            }
                            val targetUrl = if (key == initialKey) {
                                url
                            } else {
                                shortcutForKey(key)?.url ?: url
                            }
                            loadUrl(
                                if (trackingParamStrippingEnabled) TrackingParamStripper.strip(targetUrl)
                                else targetUrl,
                            )
                        }
                    }
                    if (container.getChildAt(0) !== wv) {
                        activeWebView?.let {
                            it.onPause()
                            it.pauseTimers()
                        }
                        container.removeAllViews()
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        container.addView(wv)
                        wv.onResume()
                        wv.resumeTimers()
                        activeWebView = wv
                        // A WebView we're switching back to already finished loading in the
                        // past - nothing will re-fire onPageFinished, so pull its current nav
                        // state directly instead of waiting for an event that isn't coming.
                        if (!isNewWebView) {
                            currentUrl = wv.url ?: currentUrl
                            canGoBack = wv.canGoBack()
                            canGoForward = wv.canGoForward()
                        }
                    }
                },
            )
        }
    }

    if (editTarget != null) {
        EditWebAppShortcutSheet(
            expanded = showEditSheet,
            existing = editTarget,
            onSave = { newLabel, newUrl, iconUri, faviconUrl, rendererPackage, showInGrid, showInPanel, iconSource, newCustomCss, newNotificationsEnabled, newGroupId, newAdBlockMode, newCookieOptions ->
                webAppShortcutRepository.update(
                    editTarget, newLabel, newUrl, iconUri, faviconUrl, rendererPackage,
                    showInGrid, showInPanel, editTarget.order, iconSource, newCustomCss,
                    newNotificationsEnabled, newAdBlockMode, newCookieOptions,
                )
                val browsingSettings: de.mm20.launcher2.preferences.ui.WebAppBrowsingSettings = org.koin.java.KoinJavaComponent.getKoin().get()
                kotlinx.coroutines.MainScope().launch {
                    val groups: List<de.mm20.launcher2.preferences.WebAppGroup> = browsingSettings.groups.first()
                    val currentGroups = groups.map { g ->
                        if (g.id == newGroupId) {
                            if (!g.appKeys.contains(editTarget.key)) g.copy(appKeys = g.appKeys + editTarget.key) else g
                        } else {
                            g.copy(appKeys = g.appKeys - editTarget.key)
                        }
                    }
                    browsingSettings.setGroups(currentGroups)
                }
                showEditSheet = false
            },
            onDismiss = { showEditSheet = false },
            onImportIcon = { uri, sizePx -> panelManager.importIcon(uri, sizePx) },
            onFindFavicon = { favUrl -> panelManager.findFavicon(favUrl) },
            onExportIconPackIcon = { customIcon, sizePx -> panelManager.exportIconPackIcon(customIcon, sizePx) },
        )
    }
}

/** A `<style>` tag keyed by id, so re-running this on every page load (incl. in-page navigation)
 * replaces the previous content instead of stacking duplicate tags. */
private fun injectCssScript(css: String): String {
    val quotedCss = JSONObject.quote(css)
    return """
        (function() {
            var style = document.getElementById('__kvaesitso_custom_css');
            if (!style) {
                style = document.createElement('style');
                style.id = '__kvaesitso_custom_css';
                document.head.appendChild(style);
            }
            style.textContent = $quotedCss;
        })();
    """.trimIndent()
}

private fun notificationPolyfillScript(): String {
    return """
        (function() {
            if (window !== window.top) return;
            if (window.Notification && window.Notification.__kvaesitso_polyfill) return;

            var early = window.TelosEarlyNotification;
            if (!early && typeof WebAppNotificationBridge === 'undefined') return;

            function notify(title, options) {
                var payload = {
                    title: String(title),
                    body: options && options.body != null ? String(options.body) : '',
                    tag: options && options.tag != null ? String(options.tag) : ''
                };
                if (early) {
                    early.postMessage(JSON.stringify(payload));
                } else {
                    WebAppNotificationBridge.showNotification(payload.title, payload.body, payload.tag);
                }
            }

            window.Notification = function(title, options) {
                this.title = title;
                this.body = options && options.body != null ? options.body : '';
                this.tag = options && options.tag != null ? options.tag : '';
                notify(title, options);
            };

            window.Notification.__kvaesitso_polyfill = true;
            window.Notification.requestPermission = function(callback) {
                var promise = Promise.resolve('granted');
                if (callback) promise.then(callback);
                return promise;
            };
            Object.defineProperty(window.Notification, 'permission', {
                get: function() { return 'granted'; }
            });

            // Registration objects returned by ready, getRegistration, and register share this prototype.
            // This script runs in the loaded page; independent background workers are unchanged.
            if (typeof ServiceWorkerRegistration !== 'undefined' &&
                    typeof ServiceWorkerRegistration.prototype.showNotification === 'function') {
                ServiceWorkerRegistration.prototype.showNotification = function(title, options) {
                    return Promise.resolve().then(function() { notify(title, options); });
                };
            }
        })();
    """.trimIndent()
}


internal fun canKeepEmbeddedWebApp(
    renderer: String?,
    isInitialShortcut: Boolean,
    visible: Boolean,
    locked: Boolean,
    initialAuthenticated: Boolean,
): Boolean {
    if (de.mm20.launcher2.search.WebReader.reserved(renderer)) return false
    if (isInitialShortcut) return !locked || initialAuthenticated
    return renderer == null && visible && !locked
}
