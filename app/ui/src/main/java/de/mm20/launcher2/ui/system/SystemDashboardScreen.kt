package de.mm20.launcher2.ui.system

import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.component.LocalVirtualTabBackDispatcher
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.TelosDeviceHero
import de.mm20.launcher2.ui.component.TelosFeatureCard
import de.mm20.launcher2.ui.component.TelosFeatureSection
import de.mm20.launcher2.ui.component.TelosHubFeature
import de.mm20.launcher2.ui.component.PerAppFontScaleDialog
import de.mm20.launcher2.ui.component.TelosSearchBar
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.theme.transparency.transparency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.sin

@Serializable
data class SystemDashboardRoute(val tab: String = "", val requestId: Long = 0L) : NavKey

internal fun systemTabIndex(tab: String): Int = when (tab.lowercase()) {
    "tweaks" -> 1
    "shield", "privacy", "security" -> 2
    "shizuku" -> 3
    "battery" -> 4
    else -> 0
}

internal data class ProcRow(val pid: Int, val name: String, val ramKb: Long?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemDashboardScreen(initialTab: String = "", requestId: Long = 0L) {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val scheme = MaterialTheme.colorScheme
    var cpu by remember { mutableStateOf<Float?>(null) }
    var ramUsed by remember { mutableStateOf(0L) }
    var ramTotal by remember { mutableStateOf(0L) }
    var processes by remember { mutableStateOf<List<ProcRow>>(emptyList()) }
    val uiSettings: UiSettings = koinInject()
    val systemWidgetOn by uiSettings.systemWidgetEnabled.collectAsState(false)
    var currentTab by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(systemTabIndex(initialTab))
    }
    var appliedRequestId by rememberSaveable { mutableStateOf<Long?>(null) }
    var hubQuery by rememberSaveable { mutableStateOf("") }
    var showHubSearch by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showFontSize by remember { mutableStateOf(false) }
    val sysPrefs = remember { context.applicationContext.getSharedPreferences("telos_system_ui", Context.MODE_PRIVATE) }
    var hideShizukuWhenRoot by remember { mutableStateOf(sysPrefs.getBoolean("hide_shizuku_when_root", true)) }
    var rootAvailable by remember { mutableStateOf<Boolean?>(null) }
    var startingShizuku by remember { mutableStateOf(false) }
    val shizukuStatus by de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost.status.collectAsState()
    LaunchedEffect(Unit) {
        rootAvailable = withContext(Dispatchers.IO) {
            runCatching { de.mm20.launcher2.ktx.PrivilegedShell.rootAvailable() }.getOrDefault(false)
        }
        de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost.refresh(context)
    }
    val showShizukuOnHome = (rootAvailable != true) || !hideShizukuWhenRoot
    val homeListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val tabHistory = rememberVirtualTabHistory(currentTab) { currentTab = it }
    val tabDispatcher = LocalVirtualTabBackDispatcher.current
    val hostRoute = remember(backStack) { backStack.lastOrNull() }
    BackHandler(enabled = currentTab != 0 && !tabHistory.canGoBack && backStack.lastOrNull() == hostRoute) {
        currentTab = 0
    }
    androidx.compose.runtime.LaunchedEffect(initialTab, requestId) {
        if (appliedRequestId == requestId) return@LaunchedEffect
        appliedRequestId = requestId
        if (initialTab.equals("apps", ignoreCase = true)) {
            backStack.add(de.mm20.launcher2.ui.apps.AppsRoute)
        } else if (initialTab.isNotBlank()) {
            currentTab = systemTabIndex(initialTab)
        }
    }
    val pulse = rememberInfiniteTransition(label = "sysPulse")
    val t by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "t")

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, currentTab) {
        if (currentTab != 0) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previousCpu: Pair<Long, Long>? = null
            while (true) {
                val (currentCpu, memory, running) = withContext(Dispatchers.IO) {
                    val memoryInfo = runCatching {
                        val manager = context.getSystemService<ActivityManager>() ?: return@runCatching null
                        ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
                    }.getOrNull()
                    Triple(readCpu(), memoryInfo, runningProcs(context, limit = 40))
                }
                cpu = cpuUsage(previousCpu, currentCpu)
                previousCpu = currentCpu
                ramTotal = memory?.totalMem?.coerceAtLeast(0L) ?: 0L
                ramUsed = ((memory?.totalMem ?: 0L) - (memory?.availMem ?: 0L)).coerceIn(0L, ramTotal)
                processes = running
                delay(1500)
            }
        }
    }

    de.mm20.launcher2.ui.component.VirtualAppWindow {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.22f * MaterialTheme.transparency.surface), Color.Transparent)))) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * (0.18f + 0.04f * sin(t * Math.PI * 2).toFloat())
            val c = Offset(size.width * 0.82f, size.height * 0.12f)
            drawCircle(scheme.primary.copy(alpha = 0.12f), r, c, style = Stroke(width = 6f))
            drawCircle(scheme.tertiary.copy(alpha = 0.10f), r * 1.4f, c, style = Stroke(width = 3f))
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val canNavigateBack = de.mm20.launcher2.ui.component.scaffold.rememberCanShowTelosBackButton()
            val navigateBack = de.mm20.launcher2.ui.component.scaffold.rememberTelosNavigateBack()
            val showBack = currentTab != 0 || canNavigateBack
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showBack) {
                    IconButton(onClick = {
                        if (tabDispatcher?.back(backStack.lastOrNull()) != true) {
                            if (currentTab != 0) currentTab = 0 else navigateBack()
                        }
                    }) {
                        Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back))
                    }
                }
                TelosCyberAppBarTitle(
                    title = stringResource(when (currentTab) {
                        1 -> I18nR.string.preference_screen_tweaks
                        2 -> I18nR.string.security_hub_tab_title
                        3 -> I18nR.string.telos_shizuku_title
                        4 -> I18nR.string.battery_tab
                        5 -> I18nR.string.privacy_watchdog_title
                        else -> I18nR.string.telos_system_label
                    }),
                    status = stringResource(I18nR.string.net_hub_status),
                    statusColor = TelosCyber.NeonCyan,
                    modifier = Modifier.weight(1f).padding(start = if (showBack) 0.dp else 8.dp),
                )
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.au3_searchset_more_options))
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = virtualAppPopup()) {
                        if (currentTab == 0) {
                            DropdownMenuItem(text = { Text(stringResource(I18nR.string.hc_search)) }, onClick = {
                                showMenu = false
                                showHubSearch = true
                                scope.launch { homeListState.animateScrollToItem(1) }
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(I18nR.string.per_app_font_size)) }, onClick = {
                            showMenu = false
                            showFontSize = true
                        })
                        if (rootAvailable == true) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (hideShizukuWhenRoot) I18nR.string.telos_system_show_shizuku_root
                                            else I18nR.string.telos_system_hide_shizuku_root,
                                        )
                                    )
                                },
                                onClick = {
                                    hideShizukuWhenRoot = !hideShizukuWhenRoot
                                    sysPrefs.edit().putBoolean("hide_shizuku_when_root", hideShizukuWhenRoot).apply()
                                    showMenu = false
                                },
                            )
                        }
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                de.mm20.launcher2.ui.component.scaffold.LocalTelosChromeOwner provides true,
            ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
            if (currentTab == 1) {
                de.mm20.launcher2.ui.settings.tweaks.TweaksSettingsScreen()
            } else if (currentTab == 2) {
                de.mm20.launcher2.ui.settings.security.TelosSecurityHubBody(Modifier.fillMaxSize())
            } else if (currentTab == 3) {
                SystemShizukuTab()
            } else if (currentTab == 4) {
                SystemBatteryTab()
            } else if (currentTab == 5) {
                SystemWatchdogTab()
            } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = homeListState,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (showShizukuOnHome) {
                    item {
                        val running = shizukuStatus.running
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .telosTechSurface(
                                    borderColor = if (running) TelosCyber.NeonGreen else TelosCyber.NeonCyan,
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                                )
                                .clickable { tabHistory.select(3) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(BaseR.drawable.settings_24px),
                                contentDescription = null,
                                tint = if (running) TelosCyber.NeonGreen else TelosCyber.NeonCyan,
                                modifier = Modifier.size(24.dp),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(I18nR.string.telos_shizuku_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(if (running) I18nR.string.net_hub_state_on else I18nR.string.net_hub_state_off),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (running) TelosCyber.NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (!running) {
                                Button(
                                    enabled = !startingShizuku,
                                    onClick = {
                                        startingShizuku = true
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                val method = if (rootAvailable == true) {
                                                    de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost.StartMethod.Root
                                                } else {
                                                    de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost.StartMethod.Wireless
                                                }
                                                de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost.start(context, method)
                                                de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost.refresh(context)
                                            }
                                            startingShizuku = false
                                        }
                                    },
                                ) {
                                    if (startingShizuku) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(stringResource(I18nR.string.net_hub_start))
                                    }
                                }
                            } else {
                                androidx.compose.material3.OutlinedButton(onClick = { tabHistory.select(3) }) {
                                    Text(stringResource(I18nR.string.hc_open))
                                }
                            }
                        }
                    }
                }
                item {
                    var storage by remember { mutableStateOf<Pair<Long, Long>?>(null) }
                    LaunchedEffect(Unit) {
                        storage = withContext(Dispatchers.IO) {
                            runCatching {
                                val stats = android.os.StatFs(android.os.Environment.getDataDirectory().path)
                                val total = stats.blockCountLong * stats.blockSizeLong
                                val free = stats.availableBlocksLong * stats.blockSizeLong
                                total to (total - free).coerceAtLeast(0L)
                            }.getOrNull()
                        }
                    }
                    val ramLine = if (ramTotal > 0) {
                        "${Formatter.formatFileSize(context, ramUsed)} / ${Formatter.formatFileSize(context, ramTotal)}"
                    } else null
                    val storageLine = storage?.let { (total, used) ->
                        "${Formatter.formatFileSize(context, used)} / ${Formatter.formatFileSize(context, total)}"
                    }
                    TelosDeviceHero(
                        modelLine = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
                        androidLine = "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT} · ${Build.HARDWARE}",
                        uptime = stringResource(I18nR.string.telos_system_uptime, de.mm20.launcher2.i18n.TelosFormatter.formatUptimeHoursMinutes(SystemClock.elapsedRealtime())),
                        ramLine = ramLine,
                        storageLine = storageLine,
                        batteryLine = null,
                    )
                }
                if (showHubSearch) item {
                    TelosSearchBar(
                        value = hubQuery,
                        onValueChange = { hubQuery = it },
                        placeholder = stringResource(I18nR.string.search_bar_placeholder),
                        autoFocus = true,
                        trailing = {
                            IconButton(onClick = { hubQuery = ""; showHubSearch = false }) {
                                Icon(painterResource(BaseR.drawable.close_24px), stringResource(I18nR.string.hc_close))
                            }
                        },
                    )
                }
                item {
                    val display = listOf(
                        TelosHubFeature("tweaks", stringResource(I18nR.string.preference_screen_tweaks), stringResource(I18nR.string.tweaks_banner), "aod refresh clock display", BaseR.drawable.settings_24px, TelosCyber.NeonOrange) { tabHistory.select(1) },
                        TelosHubFeature("appearance", stringResource(I18nR.string.preference_screen_appearance), stringResource(I18nR.string.preference_screen_appearance_summary), "theme wallpaper blur", BaseR.drawable.palette_24px, TelosCyber.NeonCyan) { backStack.add(de.mm20.launcher2.ui.settings.appearance.AppearanceSettingsRoute) },
                    )
                    TelosFeatureSection(stringResource(I18nR.string.tweaks_cat_display), display, hubQuery, TelosCyber.NeonOrange)
                }
                item {
                    val sound = listOf(
                        TelosHubFeature("sound", stringResource(I18nR.string.tweaks_cat_sound), stringResource(I18nR.string.tweaks_disable_safe_volume_sum), "volume vibrate call", BaseR.drawable.volume_up_24px, TelosCyber.NeonMagenta) { tabHistory.select(1) },
                    )
                    TelosFeatureSection(stringResource(I18nR.string.tweaks_cat_sound), sound, hubQuery, TelosCyber.NeonMagenta)
                }
                item {
                    val power = listOf(
                        TelosHubFeature("battery", stringResource(I18nR.string.battery_tab), stringResource(I18nR.string.battery_master_summary), "battery power sleep", BaseR.drawable.battery_6_bar_24px, TelosCyber.NeonOrange) { tabHistory.select(4) },
                    )
                    TelosFeatureSection(stringResource(I18nR.string.battery_tab), power, hubQuery, TelosCyber.NeonOrange)
                }
                item {
                    val security = buildList {
                        add(TelosHubFeature("shield", stringResource(I18nR.string.security_hub_tab_title), stringResource(I18nR.string.security_hub_summary), "lock privacy shield", BaseR.drawable.lock_24px, TelosCyber.NeonMagenta) { tabHistory.select(2) })
                        add(TelosHubFeature("watchdog", stringResource(I18nR.string.privacy_watchdog_title), stringResource(I18nR.string.privacy_watchdog_subtitle), "privacy mic camera", BaseR.drawable.visibility_24px, TelosCyber.NeonGreen) { tabHistory.select(5) })
                        if (showShizukuOnHome) {
                            add(TelosHubFeature("shizuku", stringResource(I18nR.string.telos_shizuku_title), stringResource(I18nR.string.telos_backup_shizuku_required), "adb root shell", BaseR.drawable.settings_24px, TelosCyber.NeonCyan) { tabHistory.select(3) })
                        }
                        add(TelosHubFeature("dhizuku", "Dhizuku", stringResource(I18nR.string.preference_screen_freeze_summary), "dhizuku device owner freeze", BaseR.drawable.ac_unit_24px, TelosCyber.NeonCyan) { backStack.add(de.mm20.launcher2.ui.settings.dhizuku.DhizukuSettingsRoute) })
                    }
                    TelosFeatureSection(stringResource(I18nR.string.security_hub_tab_title), security, hubQuery, TelosCyber.NeonMagenta)
                }
                item {
                    val tools = listOf(
                        TelosHubFeature("apps", stringResource(I18nR.string.hc_apps), stringResource(I18nR.string.telos_apps_help_desc), "apps freeze appops art firewall", BaseR.drawable.apps_24px, TelosCyber.NeonGreen) { backStack.add(de.mm20.launcher2.ui.apps.AppsRoute) },
                        TelosHubFeature("network", stringResource(I18nR.string.net_hub_title), stringResource(I18nR.string.telos_network_help_desc), "vpn dns firewall", BaseR.drawable.wifi_24px, TelosCyber.NeonCyan) { backStack.add(de.mm20.launcher2.ui.network.NetworkRoute) },
                        TelosHubFeature("flashlight", stringResource(I18nR.string.telos_flashlight_app_label), stringResource(I18nR.string.command_palette_flashlight_sub), "torch light", BaseR.drawable.light_mode_24px, TelosCyber.NeonOrange) { backStack.add(de.mm20.launcher2.ui.tools.FlashlightRoute) },
                        TelosHubFeature("keyboard", stringResource(I18nR.string.settings_keyboard), stringResource(I18nR.string.keyboard_enable_summary), "ime haptic", BaseR.drawable.settings_24px, TelosCyber.NeonMagenta) { backStack.add(de.mm20.launcher2.ui.keyboard.TelosKeyboardRoute) },
                        TelosHubFeature("island", stringResource(I18nR.string.preference_screen_dynamic_island), stringResource(I18nR.string.preference_screen_dynamic_island_summary), "island overlay call timer media", BaseR.drawable.notifications_24px, TelosCyber.NeonMagenta) { backStack.add(de.mm20.launcher2.ui.settings.dynamicisland.DynamicIslandSettingsRoute) },
                    )
                    TelosFeatureSection(stringResource(I18nR.string.system_hub_tools), tools, hubQuery, TelosCyber.NeonCyan)
                }
                item { BatteryCard() }
                item {
                    TelosFeatureCard(
                        title = stringResource(I18nR.string.hc_system_widget_enable),
                        summary = stringResource(I18nR.string.hc_system_widget_enable_summary),
                        icon = BaseR.drawable.widgets_24px,
                        accent = TelosCyber.NeonCyan,
                        checked = systemWidgetOn,
                        onCheckedChange = { uiSettings.setSystemWidgetEnabled(it) },
                        onClick = { uiSettings.setSystemWidgetEnabled(!systemWidgetOn) },
                    )
                }
                item {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stack = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.stackPreference(
                            maxWidth.value, LocalDensity.current.fontScale,
                        )
                        val unavailable = stringResource(I18nR.string.virtual_telemetry_unavailable)
                        val processor = cpu
                        val ramFraction = if (ramTotal > 0) ramUsed.toFloat() / ramTotal else null
                        val gauges: @Composable (Modifier) -> Unit = { modifier ->
                            de.mm20.launcher2.ui.component.CyberRadialGauge(
                                title = stringResource(I18nR.string.telos_system_cpu),
                                value = processor ?: 0f,
                                valueText = processor?.let { "${(it * 100).toInt()}%" } ?: "—",
                                subtitle = if (processor == null) unavailable else stringResource(I18nR.string.telos_system_cpu),
                                modifier = modifier,
                                primaryColor = TelosCyber.NeonCyan,
                                accentColor = TelosCyber.NeonMagenta,
                            )
                            de.mm20.launcher2.ui.component.CyberRadialGauge(
                                title = stringResource(I18nR.string.telos_system_ram),
                                value = ramFraction ?: 0f,
                                valueText = ramFraction?.let { "${(it * 100).toInt()}%" } ?: "—",
                                subtitle = if (ramFraction == null) unavailable else
                                    "${Formatter.formatFileSize(context, ramUsed)} / ${Formatter.formatFileSize(context, ramTotal)}",
                                modifier = modifier,
                                primaryColor = TelosCyber.NeonGreen,
                                accentColor = TelosCyber.NeonCyan,
                            )
                        }
                        if (stack) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { gauges(Modifier.fillMaxWidth()) }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { gauges(Modifier.weight(1f)) }
                        }
                    }
                }
                item { GraphicsApiPreferenceCategory() }
                item { TelosCyberSectionLabel(stringResource(I18nR.string.telos_system_processes), accent = TelosCyber.NeonOrange) }
                items(processes.take(40), key = { it.pid }) { p ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${p.pid}  ${p.name}", modifier = Modifier.weight(1f), maxLines = 1)
                        Text(p.ramKb?.let { Formatter.formatFileSize(context, it * 1024) } ?: "—")
                    }
                }
            }
            }
            }
            }
        }
    }
    if (showFontSize) {
        PerAppFontScaleDialog(
            appKey = "system",
            appName = stringResource(I18nR.string.telos_system_label),
            onDismiss = { showFontSize = false },
        )
    }
    }
}

private fun readCpu(): Pair<Long, Long>? = runCatching {
    File("/proc/stat").bufferedReader().use { parseCpuStat(it.readLine()) }
}.getOrNull()

/** /proc/stat includes guest time in user/nice already; summing it twice inflates load. */
internal fun parseCpuStat(line: String?): Pair<Long, Long>? {
    val columns = line?.trim()?.split(Regex("\\s+")) ?: return null
    if (columns.firstOrNull() != "cpu") return null
    val counters = columns.drop(1).take(8).map { it.toLongOrNull() ?: return null }
    if (counters.size < 4 || counters.any { it < 0 }) return null
    return (counters[3] + (counters.getOrNull(4) ?: 0)) to counters.sum()
}

internal fun cpuUsage(previous: Pair<Long, Long>?, current: Pair<Long, Long>?): Float? {
    if (previous == null || current == null) return null
    val total = current.second - previous.second
    val idle = current.first - previous.first
    if (total <= 0 || idle < 0 || idle > total) return null
    return (1f - idle.toFloat() / total).coerceIn(0f, 1f)
}

internal fun runningProcs(context: Context, limit: Int = Int.MAX_VALUE): List<ProcRow> {
    val am = context.getSystemService<ActivityManager>() ?: return emptyList()
    val processes = runCatching { am.runningAppProcesses }.getOrNull().orEmpty()
        .sortedBy { it.processName }.take(limit)
    // Android restricts other UIDs; zero PSS from that restriction is not real zero RAM.
    val memory = runCatching { am.getProcessMemoryInfo(processes.map { it.pid }.toIntArray()) }.getOrNull()
    return processes.mapIndexed { index, process ->
        ProcRow(process.pid, process.processName, memory?.getOrNull(index)?.totalPss?.toLong()?.takeIf { it > 0 })
    }
}

@Composable
private fun BatteryCard() {
    val context = LocalContext.current
    var batteryInfo by remember { mutableStateOf<BatteryStats?>(null) }
    var showDetails by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
                val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
                val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
                val tech = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"
                batteryInfo = BatteryStats(pct, status, health, plugged, voltage, temp, tech)
            }
        }
    }

    batteryInfo?.let { info ->
        val statusText = when (info.status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> stringResource(I18nR.string.battery_status_charging)
            BatteryManager.BATTERY_STATUS_DISCHARGING -> stringResource(I18nR.string.battery_status_discharging)
            BatteryManager.BATTERY_STATUS_FULL -> stringResource(I18nR.string.battery_status_full)
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> stringResource(I18nR.string.battery_status_not_charging)
            else -> stringResource(I18nR.string.freeze_hub_unknown)
        }
        val healthText = when (info.health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> stringResource(I18nR.string.battery_health_good)
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> stringResource(I18nR.string.battery_health_overheat)
            BatteryManager.BATTERY_HEALTH_DEAD -> stringResource(I18nR.string.battery_health_dead)
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> stringResource(I18nR.string.battery_health_over_voltage)
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> stringResource(I18nR.string.battery_health_failure)
            else -> stringResource(I18nR.string.freeze_hub_unknown)
        }
        val pluggedText = when (info.plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> stringResource(I18nR.string.battery_plugged_ac)
            BatteryManager.BATTERY_PLUGGED_USB -> stringResource(I18nR.string.battery_plugged_usb)
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> stringResource(I18nR.string.battery_plugged_wireless)
            else -> stringResource(I18nR.string.battery_plugged_unplugged)
        }
        val tempC = info.temp / 10f
        Column(
            Modifier
                .fillMaxWidth()
                .telosTechSurface(borderColor = TelosCyber.NeonCyan, shape = MaterialTheme.shapes.medium)
                .padding(de.mm20.launcher2.ui.layout.UiSpacing.Content),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().clickable { showDetails = true },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(I18nR.string.battery_power_hub), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${info.percent}% · $statusText ($pluggedText)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(I18nR.string.battery_health_line, healthText, tempC.toString(), info.voltage),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CircularProgressIndicator(
                    progress = { info.percent / 100f },
                    modifier = Modifier.size(48.dp),
                    strokeWidth = 5.dp,
                )
            }
        }

        if (showDetails) {
            TelosBottomSheet(onDismissRequest = { showDetails = false }, sheetState = rememberModalBottomSheetState()) {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(I18nR.string.battery_details_health), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    InfoLine(stringResource(I18nR.string.battery_charge_level), "${info.percent}%")
                    InfoLine(stringResource(I18nR.string.battery_status), statusText)
                    InfoLine(stringResource(I18nR.string.battery_health), healthText)
                    InfoLine(stringResource(I18nR.string.battery_power_source), pluggedText)
                    InfoLine(stringResource(I18nR.string.battery_temperature), "${tempC}°C (${(tempC * 9 / 5 + 32)}°F)")
                    InfoLine(stringResource(I18nR.string.battery_voltage), "${info.voltage} mV")
                    InfoLine(stringResource(I18nR.string.battery_technology), info.tech)
                    Button(onClick = { showDetails = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(stringResource(I18nR.string.close))
                    }
                }
            }
        }
    }
}

private data class BatteryStats(
    val percent: Int,
    val status: Int,
    val health: Int,
    val plugged: Int,
    val voltage: Int,
    val temp: Int,
    val tech: String,
)

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}
