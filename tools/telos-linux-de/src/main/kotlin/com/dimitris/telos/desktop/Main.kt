package com.dimitris.telos.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private val TelosBg = Color(0xFF141A24)
private val TelosSurface = Color(0xFF202020)
private val TelosCard = Color(0xFF2B2B2B)
private val TelosBorder = Color(0xFF3C3C3C)
private val TelosIndigo = Color(0xFF0067C0)
private val TelosIndigoSoft = Color(0xFF60CDFF)
private val TelosEmerald = Color(0xFF6CCB5F)
private val TelosAmber = Color(0xFFFCE100)
private val TelosText = Color(0xFFF3F3F3)
private val TelosMuted = Color(0xFFB4B4B4)

private val TelosColors = darkColorScheme(
    primary = TelosIndigo,
    secondary = TelosIndigoSoft,
    background = TelosBg,
    surface = TelosSurface,
    onPrimary = Color.White,
    onBackground = TelosText,
    onSurface = TelosText,
)

private data class PendingAndroidLaunch(
    val label: String,
    val packageName: String? = null,
    val apkPath: String? = null,
)

fun main(args: Array<String>) = application {
    val startFullscreen = args.contains("--session") || args.contains("--fullscreen")
    Window(
        onCloseRequest = ::exitApplication,
        title = "Telos Desktop",
        state = WindowState(
            placement = if (startFullscreen) WindowPlacement.Fullscreen else WindowPlacement.Maximized
        ),
        undecorated = startFullscreen,
    ) {
        MaterialTheme(colorScheme = TelosColors) {
            TelosDesktopShell(onExitSession = ::exitApplication)
        }
    }
}

@Composable
private fun TelosDesktopShell(onExitSession: () -> Unit) {
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(ConfigStore.load()) }
    var envStatus by remember { mutableStateOf(AndroidRuntimeManager.detectStatus()) }
    var allApps by remember { mutableStateOf<List<DesktopApp>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf<AppSource?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }

    var pendingLaunch by remember { mutableStateOf<PendingAndroidLaunch?>(null) }
    var showRuntimeModal by remember { mutableStateOf(false) }
    var showNotesDialog by remember { mutableStateOf(false) }
    var showCalcDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showMonitorDialog by remember { mutableStateOf(false) }
    var showClipboardDialog by remember { mutableStateOf(false) }
    var showSpectacleDialog by remember { mutableStateOf(false) }
    var showPowerDialog by remember { mutableStateOf(false) }
    var showFilesDialog by remember { mutableStateOf(false) }
    var showSystemDialog by remember { mutableStateOf(false) }
    var showNetworkDialog by remember { mutableStateOf(false) }
    var showUltraCenter by remember { mutableStateOf(false) }
    var showOsk by remember(config.oskEnabled) { mutableStateOf(config.oskEnabled) }
    var systemStats by remember { mutableStateOf(SystemStats()) }
    var installLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var isInstalling by remember { mutableStateOf(false) }

    val uiLang = remember(config.uiLanguage) { resolveUiLanguage(config.uiLanguage) }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy") }
    val hasPlayer = remember { SystemControls.hasPlayerCtl() }
    val hasKdeConnect = remember { SystemControls.hasKdeConnect() }

    val activePreset = remember(config.accentId) {
        TELOS_ACCENT_PRESETS.firstOrNull { it.id == config.accentId } ?: TELOS_ACCENT_PRESETS.first()
    }
    val accentPrimary = Color(activePreset.primaryHex)
    val accentSoft = Color(activePreset.softHex)

    fun updateConfig(next: TelosDesktopConfig) {
        config = next
        scope.launch(Dispatchers.IO) { ConfigStore.save(next) }
    }

    fun togglePin(appId: String) {
        val updated = if (config.pinnedAppIds.contains(appId)) {
            config.pinnedAppIds - appId
        } else {
            config.pinnedAppIds + appId
        }
        updateConfig(config.copy(pinnedAppIds = updated))
    }

    fun refreshAppsAndStatus() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { DesktopAppScanner.scanAll() }
            val st = withContext(Dispatchers.IO) { AndroidRuntimeManager.detectStatus() }
            allApps = loaded
            envStatus = st
        }
    }

    LaunchedEffect(Unit) {
        refreshAppsAndStatus()
        withContext(Dispatchers.IO) {
            SystemControls.applyKeyboardSettings(
                config.keyboardLayouts,
                config.keyboardSwitchOption,
                config.euroSignOption,
                config.keyboardRepeatDelayMs,
                config.keyboardRepeatRate,
            )
            if (config.dndEnabled) SystemControls.setDnd(true)
            if (config.wallpaperPath.isNotBlank() || config.wallpaperColorHex.isNotBlank()) {
                SystemControls.applyWallpaper(config.wallpaperPath, config.wallpaperMode, config.wallpaperColorHex)
            }
            if (config.nightLightEnabled) {
                SystemControls.applyNightLight(true, config.nightLightTempK)
            }
        }
        var ticks = 0
        while (true) {
            now = LocalDateTime.now()
            if (config.showDesktopWidgets || showMonitorDialog || ticks == 0) {
                systemStats = withContext(Dispatchers.IO) { SystemMonitorReader.read() }
            }
            if (config.clipboardHistoryEnabled) {
                withContext(Dispatchers.IO) { ClipboardHistory.pollCurrent() }
            }
            ticks++
            delay(if (config.lowRamMode) 8_000L else 3_000L)
        }
    }

    val quickMathRegex = remember { Regex("^[0-9().+\\-*/%^\\s]+$") }
    val mathPreview = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.startsWith("=") || (quickMathRegex.matches(q) && q.any { it in "+-*/^%" })) {
            evaluateMathExpression(q)
        } else ""
    }
    val isShellQuery = remember(searchQuery) { searchQuery.trim().startsWith(">") }
    val isUrlQuery = remember(searchQuery) {
        val q = searchQuery.trim()
        q.startsWith("http://") || q.startsWith("https://")
    }
    val pinnedApps = remember(allApps, config.pinnedAppIds) {
        config.pinnedAppIds.mapNotNull { pid -> allApps.firstOrNull { it.id == pid } }
    }

    val filteredApps = remember(allApps, searchQuery, activeFilter) {
        allApps.filter { app ->
            val matchesSource = activeFilter == null || app.source == activeFilter
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                app.name.lowercase().contains(q) ||
                app.comment.lowercase().contains(q) ||
                (app.packageName?.lowercase()?.contains(q) == true)
            matchesSource && matchesQuery
        }
    }

    fun triggerAndroidLaunch(pending: PendingAndroidLaunch) {
        val def = config.defaultAndroidRuntime
        val canUseDefault = when (def) {
            AndroidRuntime.WAYDROID -> envStatus.waydroidInstalled
            AndroidRuntime.ATL -> envStatus.atlInstalled
            AndroidRuntime.ASK -> false
        }
        if (canUseDefault) {
            val (ok, msg) = if (pending.apkPath != null) {
                AndroidRuntimeManager.launchApkFile(pending.apkPath, def)
            } else {
                AndroidRuntimeManager.launchAndroidPackage(pending.packageName!!, def)
            }
            statusBanner = msg
            if (!ok) {
                pendingLaunch = pending
                showRuntimeModal = true
            }
        } else {
            pendingLaunch = pending
            showRuntimeModal = true
        }
    }

    fun launchApp(app: DesktopApp) {
        when (app.source) {
            AppSource.VIRTUAL -> when (app.virtualId) {
                "files" -> showFilesDialog = true
                "calculator" -> showCalcDialog = true
                "notes" -> showNotesDialog = true
                "system" -> showSystemDialog = true
                "network" -> showNetworkDialog = true
                "android-hub" -> {
                    pendingLaunch = null
                    showRuntimeModal = true
                }
            }
            AppSource.ANDROID -> {
                if (app.packageName != null) {
                    triggerAndroidLaunch(PendingAndroidLaunch(label = app.name, packageName = app.packageName))
                }
            }
            else -> {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { DesktopAppScanner.launchLinuxApp(app) }
                    statusBanner = if (ok) "Launched ${app.name}" else "Failed to launch ${app.name}"
                }
            }
        }
    }

    fun pickAndOpenApk() {
        val chooser = JFileChooser().apply {
            dialogTitle = "Select Android APK to Run or Install"
            fileFilter = FileNameExtensionFilter("Android Package (*.apk)", "apk")
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            val f = chooser.selectedFile
            triggerAndroidLaunch(PendingAndroidLaunch(label = f.name, apkPath = f.absolutePath))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A1020), TelosBg, Color(0xFF060910))
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp)) {
            // Top Desktop Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TelosIndigo.copy(alpha = 0.2f))
                            .border(1.dp, TelosIndigoSoft.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, tint = TelosIndigoSoft, modifier = Modifier.size(19.dp))
                    }
                    Column {
                        Text("Telos Desktop", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TelosText)
                        Text(envStatus.distroLabel, fontSize = 11.sp, color = TelosMuted)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Android Runtime Status Button
                    Surface(
                        color = TelosCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .border(1.dp, TelosBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                pendingLaunch = null
                                showRuntimeModal = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Android, contentDescription = null, tint = TelosEmerald, modifier = Modifier.size(16.dp))
                            Text(
                                text = when {
                                    envStatus.waydroidInstalled && envStatus.atlInstalled -> "Waydroid + ATL"
                                    envStatus.waydroidInstalled -> "Waydroid Ready"
                                    envStatus.atlInstalled -> "ATL Ready"
                                    else -> "Android Runtimes"
                                },
                                fontSize = 12.sp,
                                color = TelosText,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { pickAndOpenApk() },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(I18n.t(uiLang, "run_apk"), fontSize = 12.sp)
                    }

                    IconButton(onClick = { showFilesDialog = true }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = I18n.t(uiLang, "files"), tint = TelosMuted)
                    }

                    IconButton(onClick = {
                        val next = !showOsk
                        showOsk = next
                        updateConfig(config.copy(oskEnabled = next))
                    }) {
                        Icon(
                            Icons.Rounded.Keyboard,
                            contentDescription = I18n.t(uiLang, "keyboard"),
                            tint = if (showOsk) accentSoft else TelosMuted,
                        )
                    }

                    IconButton(onClick = { showClipboardDialog = true }) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = I18n.t(uiLang, "clipboard"), tint = TelosMuted)
                    }

                    IconButton(onClick = { showMonitorDialog = true }) {
                        Icon(Icons.Rounded.MonitorHeart, contentDescription = I18n.t(uiLang, "monitor"), tint = TelosMuted)
                    }

                    IconButton(onClick = { showSystemDialog = true }) {
                        Icon(Icons.Rounded.Memory, contentDescription = I18n.t(uiLang, "system"), tint = accentSoft)
                    }

                    IconButton(onClick = { showNetworkDialog = true }) {
                        Icon(Icons.Rounded.Wifi, contentDescription = I18n.t(uiLang, "network"), tint = TelosEmerald)
                    }

                    IconButton(onClick = { showSpectacleDialog = true }) {
                        Icon(Icons.Rounded.ScreenshotMonitor, contentDescription = I18n.t(uiLang, "screenshot"), tint = TelosMuted)
                    }

                    IconButton(onClick = { showUltraCenter = true }) {
                        Icon(Icons.Rounded.DashboardCustomize, contentDescription = "Ultra Control Center", tint = accentSoft)
                    }

                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = I18n.t(uiLang, "settings"), tint = accentSoft)
                    }

                    IconButton(onClick = { refreshAppsAndStatus() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh apps", tint = TelosMuted)
                    }

                    IconButton(onClick = { showPowerDialog = true }) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = I18n.t(uiLang, "power"), tint = TelosMuted)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Telos Clock + Search Bar (matching Kvaesitso/Telos home aesthetic)
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = now.format(timeFormatter),
                    fontSize = 52.sp,
                    fontWeight = FontWeight.Light,
                    color = TelosText,
                )
                Text(
                    text = now.format(dateFormatter),
                    fontSize = 13.sp,
                    color = TelosMuted,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(I18n.t(uiLang, "search_placeholder"), color = TelosMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = accentSoft) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TelosMuted)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = TelosCard,
                        unfocusedContainerColor = TelosCard,
                        focusedBorderColor = accentPrimary,
                        unfocusedBorderColor = TelosBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(0.72f),
                )

                // KRunner instant action strip (math / shell / URL)
                if (mathPreview.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = accentPrimary.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .border(1.dp, accentSoft.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable {
                                ClipboardHistory.copyToClipboard(mathPreview)
                                statusBanner = "Copied result: $mathPreview"
                            }
                    ) {
                        Text(
                            "= $mathPreview  (click to copy)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TelosText,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                } else if (isShellQuery && searchQuery.trim().length > 1) {
                    val cmd = searchQuery.trim().removePrefix(">").trim()
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        val ok = SystemControls.runShellCommand(cmd)
                        statusBanner = if (ok) "Executed: $cmd" else "Failed: $cmd"
                    }) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run shell: $cmd", fontSize = 12.sp)
                    }
                } else if (isUrlQuery) {
                    val url = searchQuery.trim()
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        SystemControls.openUrl(url)
                        statusBanner = "Opened $url"
                    }) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open URL: $url", fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Category Filters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChipItem("${I18n.t(uiLang, "all")} (${allApps.size})", activeFilter == null) { activeFilter = null }
                Spacer(Modifier.width(8.dp))
                FilterChipItem(I18n.t(uiLang, "virtual"), activeFilter == AppSource.VIRTUAL) { activeFilter = AppSource.VIRTUAL }
                Spacer(Modifier.width(8.dp))
                FilterChipItem(I18n.t(uiLang, "linux"), activeFilter == AppSource.LINUX) { activeFilter = AppSource.LINUX }
                Spacer(Modifier.width(8.dp))
                FilterChipItem(I18n.t(uiLang, "flatpak"), activeFilter == AppSource.FLATPAK) { activeFilter = AppSource.FLATPAK }
                Spacer(Modifier.width(8.dp))
                FilterChipItem(I18n.t(uiLang, "android"), activeFilter == AppSource.ANDROID) { activeFilter = AppSource.ANDROID }
            }

            if (statusBanner != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = TelosIndigo.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(statusBanner!!, fontSize = 12.sp, color = TelosText)
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = null,
                            tint = TelosMuted,
                            modifier = Modifier.size(14.dp).clickable { statusBanner = null }
                        )
                    }
                }
            }

            // Plasma Desktop Widgets Row (System Health + Quick Toggles)
            if (config.showDesktopWidgets && searchQuery.isBlank()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        color = TelosCard.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, TelosBorder, RoundedCornerShape(14.dp))
                            .clickable { showMonitorDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WidgetMetric("CPU", "${systemStats.cpuPercent}%", accentSoft)
                            WidgetMetric("RAM", "${systemStats.ramPercent}%", TelosEmerald)
                            WidgetMetric("Disk", "${systemStats.diskPercent}%", TelosAmber)
                            if (systemStats.batteryPercent != null) {
                                WidgetMetric("Battery", "${systemStats.batteryPercent}%", Color(0xFF38BDF8))
                            }
                        }
                    }
                    Surface(
                        color = TelosCard.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, TelosBorder, RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = {
                                val next = !config.nightLightEnabled
                                updateConfig(config.copy(nightLightEnabled = next))
                                statusBanner = SystemControls.applyNightLight(next, config.nightLightTempK)
                            }) { Text(I18n.t(uiLang, if (config.nightLightEnabled) "night_on" else "night_light"), fontSize = 11.5.sp, color = if (config.nightLightEnabled) TelosAmber else TelosText) }
                            TextButton(onClick = {
                                val next = !config.dndEnabled
                                updateConfig(config.copy(dndEnabled = next))
                                statusBanner = SystemControls.setDnd(next)
                            }) { Text(I18n.t(uiLang, if (config.dndEnabled) "dnd_on" else "dnd"), fontSize = 11.5.sp, color = if (config.dndEnabled) TelosAmber else TelosText) }
                            TextButton(onClick = {
                                SystemControls.toggleMute()
                                statusBanner = "Toggled audio mute"
                            }) { Text(I18n.t(uiLang, "mute"), fontSize = 11.5.sp, color = TelosText) }
                            if (hasPlayer) {
                                IconButton(onClick = { SystemControls.mediaControl("previous") }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = TelosText, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { SystemControls.mediaControl("play-pause") }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = accentSoft, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { SystemControls.mediaControl("next") }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = TelosText, modifier = Modifier.size(16.dp))
                                }
                            }
                            TextButton(onClick = { SystemControls.lockScreen() }) { Text(I18n.t(uiLang, "lock"), fontSize = 11.5.sp, color = TelosText) }
                            TextButton(onClick = { showSpectacleDialog = true }) { Text(I18n.t(uiLang, "capture"), fontSize = 11.5.sp, color = TelosText) }
                            if (hasKdeConnect) {
                                TextButton(onClick = { SystemControls.openKdeConnect() }) { Text("KDE Connect", fontSize = 11.5.sp, color = accentSoft) }
                            }
                        }
                    }
                }
            }

            // Pinned Favorites Strip (Kickoff / Taskbar Favorites)
            if (pinnedApps.isNotEmpty() && searchQuery.isBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.PushPin, contentDescription = null, tint = accentSoft, modifier = Modifier.size(14.dp))
                    Text("${I18n.t(uiLang, "pinned")}:", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TelosMuted)
                    pinnedApps.take(8).forEach { app ->
                        Surface(
                            color = TelosCard,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .border(1.dp, accentSoft.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .clickable { launchApp(app) }
                        ) {
                            Text(app.name, fontSize = 12.sp, color = TelosText, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), maxLines = 1)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Unified Apps Grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 164.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(filteredApps, key = { it.id }) { app ->
                    AppCard(
                        app = app,
                        pinned = config.pinnedAppIds.contains(app.id),
                        onTogglePin = { togglePin(app.id) },
                        onClick = { launchApp(app) },
                    )
                }
            }
        }

        // Modern Android Runtime Picker Dialog (Waydroid vs ATL | Distro Repo vs Built-in Installer)
        if (showRuntimeModal) {
            AndroidRuntimePickerDialog(
                pending = pendingLaunch,
                env = envStatus,
                config = config,
                isInstalling = isInstalling,
                logs = installLogs,
                onDismiss = {
                    showRuntimeModal = false
                    pendingLaunch = null
                },
                onSaveDefault = { rt ->
                    config = config.copy(defaultAndroidRuntime = rt)
                    ConfigStore.save(config)
                },
                onInstall = { rt, src ->
                    scope.launch {
                        isInstalling = true
                        installLogs = listOf("Preparing ${rt.title} via ${src.label}...")
                        val ok = withContext(Dispatchers.IO) {
                            AndroidRuntimeManager.installRuntime(rt, src) { line ->
                                installLogs = (installLogs + line).takeLast(120)
                            }
                        }
                        envStatus = withContext(Dispatchers.IO) { AndroidRuntimeManager.detectStatus() }
                        isInstalling = false
                        if (ok) {
                            statusBanner = "${rt.title} installed! Ready to launch Android apps."
                            refreshAppsAndStatus()
                        }
                    }
                },
                onLaunchWith = { rt, remember ->
                    if (remember) {
                        config = config.copy(defaultAndroidRuntime = rt)
                        ConfigStore.save(config)
                    }
                    val target = pendingLaunch
                    if (target != null) {
                        val (_, msg) = if (target.apkPath != null) {
                            AndroidRuntimeManager.launchApkFile(target.apkPath, rt)
                        } else {
                            AndroidRuntimeManager.launchAndroidPackage(target.packageName!!, rt)
                        }
                        statusBanner = msg
                    }
                    showRuntimeModal = false
                    pendingLaunch = null
                },
            )
        }

        if (showCalcDialog) {
            QuickCalculatorDialog(onDismiss = { showCalcDialog = false })
        }
        if (showNotesDialog) {
            QuickNotesDialog(onDismiss = { showNotesDialog = false })
        }
        if (showSettingsDialog) {
            SystemSettingsDialog(
                config = config,
                accentSoft = accentSoft,
                onUpdateConfig = { updateConfig(it) },
                onStatus = { statusBanner = it },
                onDismiss = { showSettingsDialog = false },
            )
        }
        if (showMonitorDialog) {
            SystemMonitorDialog(
                accentSoft = accentSoft,
                onDismiss = { showMonitorDialog = false },
            )
        }
        if (showClipboardDialog) {
            ClipboardDialog(
                accentSoft = accentSoft,
                onCopied = { statusBanner = it },
                onDismiss = { showClipboardDialog = false },
            )
        }
        if (showSpectacleDialog) {
            SpectacleDialog(
                accentSoft = accentSoft,
                onCapture = { mode, delaySec ->
                    scope.launch {
                        val msg = withContext(Dispatchers.IO) { SystemControls.takeScreenshot(mode, delaySec) }
                        statusBanner = msg
                    }
                },
                onDismiss = { showSpectacleDialog = false },
            )
        }
        if (showPowerDialog) {
            PowerMenuDialog(
                accentSoft = accentSoft,
                onExitSession = onExitSession,
                onDismiss = { showPowerDialog = false },
            )
        }
        if (showFilesDialog) {
            TelosFilesDialog(
                config = config,
                accentSoft = accentSoft,
                onUpdateConfig = { updateConfig(it) },
                onDismiss = { showFilesDialog = false },
            )
        }
        if (showSystemDialog) {
            TelosSystemDialog(
                accentSoft = accentSoft,
                onStatus = { statusBanner = it },
                onDismiss = { showSystemDialog = false },
            )
        }
        if (showNetworkDialog) {
            TelosNetworkDialog(
                accentSoft = accentSoft,
                onStatus = { statusBanner = it },
                onDismiss = { showNetworkDialog = false },
            )
        }
        if (showUltraCenter) {
            UltraControlCenterDialog(
                accentSoft = accentSoft,
                onStatus = { statusBanner = it },
                onDismiss = { showUltraCenter = false },
            )
        }
        if (showOsk) {
            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                TelosOskPanel(
                    enabledLayouts = config.keyboardLayouts,
                    uiLang = uiLang,
                    accentSoft = accentSoft,
                    onInsertText = { txt -> searchQuery += txt },
                    onBackspace = { if (searchQuery.isNotEmpty()) searchQuery = searchQuery.dropLast(1) },
                    onEnter = {
                        when {
                            mathPreview.isNotEmpty() -> {
                                ClipboardHistory.copyToClipboard(mathPreview)
                                statusBanner = "Copied result: $mathPreview"
                            }
                            isShellQuery && searchQuery.trim().length > 1 -> {
                                val cmd = searchQuery.trim().removePrefix(">").trim()
                                val ok = SystemControls.runShellCommand(cmd)
                                statusBanner = if (ok) "Executed: $cmd" else "Failed: $cmd"
                            }
                            isUrlQuery -> {
                                val url = searchQuery.trim()
                                SystemControls.openUrl(url)
                                statusBanner = "Opened $url"
                            }
                            filteredApps.isNotEmpty() -> launchApp(filteredApps.first())
                        }
                    },
                    onClose = {
                        showOsk = false
                        updateConfig(config.copy(oskEnabled = false))
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.5.sp, color = TelosMuted)
    }
}

@Composable
private fun FilterChipItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) TelosIndigo else TelosCard,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .border(1.dp, if (selected) TelosIndigoSoft else TelosBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else TelosMuted,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun AppCard(
    app: DesktopApp,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    onClick: () -> Unit,
) {
    val accent = when (app.source) {
        AppSource.VIRTUAL -> TelosIndigoSoft
        AppSource.ANDROID -> TelosEmerald
        AppSource.FLATPAK -> Color(0xFF38BDF8)
        AppSource.SNAP -> TelosAmber
        AppSource.LINUX -> Color(0xFFA78BFA)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TelosCard)
            .border(1.dp, if (pinned) TelosIndigoSoft.copy(alpha = 0.55f) else TelosBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(app = app, size = 44.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.source.label, fontSize = 10.sp, color = accent, fontWeight = FontWeight.SemiBold)
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = if (pinned) "Unpin" else "Pin",
                    tint = if (pinned) TelosIndigoSoft else TelosMuted.copy(alpha = 0.5f),
                    modifier = Modifier.size(15.dp).clickable(onClick = onTogglePin),
                )
            }
        }
        Text(
            text = app.name,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = TelosText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = app.comment.ifBlank { app.source.label },
            fontSize = 11.sp,
            color = TelosMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AndroidRuntimePickerDialog(
    pending: PendingAndroidLaunch?,
    env: RuntimeEnvironmentStatus,
    config: TelosDesktopConfig,
    isInstalling: Boolean,
    logs: List<String>,
    onDismiss: () -> Unit,
    onSaveDefault: (AndroidRuntime) -> Unit,
    onInstall: (AndroidRuntime, RuntimeInstallSource) -> Unit,
    onLaunchWith: (AndroidRuntime, Boolean) -> Unit,
) {
    var rememberChoice by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = { if (!isInstalling) onDismiss() }) {
        Surface(
            color = TelosSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .width(640.dp)
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = if (pending != null) "Choose Android Runtime for ${pending.label}" else "Android Apps Runtime Hub",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TelosText,
                        )
                        Text(
                            text = "No VM required · Distro: ${env.distroLabel} (${env.packageManager}) · Binder: ${if (env.binderSupported) "OK" else "Check kernel"}",
                            fontSize = 11.5.sp,
                            color = TelosMuted,
                        )
                    }
                    IconButton(onClick = { if (!isInstalling) onDismiss() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TelosMuted)
                    }
                }

                // Option 1: Waydroid
                RuntimeOptionCard(
                    title = "Waydroid (LXC Container)",
                    subtitle = "Full Android compatibility with near-native CPU/GPU speed. Runs directly on your Linux kernel (no VM).",
                    accent = TelosEmerald,
                    icon = Icons.Rounded.Layers,
                    installed = env.waydroidInstalled,
                    isDefault = config.defaultAndroidRuntime == AndroidRuntime.WAYDROID,
                    canLaunchNow = env.waydroidInstalled && pending != null,
                    busy = isInstalling,
                    pkgMgr = env.packageManager,
                    onInstallDistro = { onInstall(AndroidRuntime.WAYDROID, RuntimeInstallSource.DISTRO) },
                    onInstallBuiltin = { onInstall(AndroidRuntime.WAYDROID, RuntimeInstallSource.BUILTIN) },
                    onLaunch = { onLaunchWith(AndroidRuntime.WAYDROID, rememberChoice) },
                    onSetDefault = { onSaveDefault(AndroidRuntime.WAYDROID) },
                )

                // Option 2: ATL
                RuntimeOptionCard(
                    title = "ATL (android_translation_layer)",
                    subtitle = "Lightweight experimental translator — runs simple FOSS APKs with no container and no VM.",
                    accent = TelosIndigoSoft,
                    icon = Icons.Rounded.Bolt,
                    installed = env.atlInstalled,
                    isDefault = config.defaultAndroidRuntime == AndroidRuntime.ATL,
                    canLaunchNow = env.atlInstalled && pending != null,
                    busy = isInstalling,
                    pkgMgr = env.packageManager,
                    onInstallDistro = { onInstall(AndroidRuntime.ATL, RuntimeInstallSource.DISTRO) },
                    onInstallBuiltin = { onInstall(AndroidRuntime.ATL, RuntimeInstallSource.BUILTIN) },
                    onLaunch = { onLaunchWith(AndroidRuntime.ATL, rememberChoice) },
                    onSetDefault = { onSaveDefault(AndroidRuntime.ATL) },
                )

                if (logs.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF050810))
                            .border(1.dp, TelosBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        LazyColumn {
                            items(logs) { line ->
                                Text(line, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFFCBD5E1))
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                        Text("Remember my runtime choice", fontSize = 12.sp, color = TelosText)
                    }
                    TextButton(onClick = { onSaveDefault(AndroidRuntime.ASK) }) {
                        Text("Always Ask", fontSize = 12.sp, color = TelosMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun RuntimeOptionCard(
    title: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    installed: Boolean,
    isDefault: Boolean,
    canLaunchNow: Boolean,
    busy: Boolean,
    pkgMgr: String,
    onInstallDistro: () -> Unit,
    onInstallBuiltin: () -> Unit,
    onLaunch: () -> Unit,
    onSetDefault: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TelosCard)
            .border(1.dp, if (isDefault) accent else TelosBorder, RoundedCornerShape(14.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Column {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TelosText)
                    Text(if (installed) "Installed" else "Not installed", fontSize = 11.sp, color = if (installed) TelosEmerald else TelosAmber)
                }
            }
            if (isDefault) {
                Text("Default", fontSize = 11.sp, color = accent, fontWeight = FontWeight.SemiBold)
            } else if (installed) {
                TextButton(onClick = onSetDefault) { Text("Set Default", fontSize = 11.sp) }
            }
        }
        Text(subtitle, fontSize = 12.sp, color = TelosMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canLaunchNow) {
                Button(onClick = onLaunch, enabled = !busy, shape = RoundedCornerShape(8.dp)) {
                    Text("Launch App", fontSize = 12.sp)
                }
            }
            OutlinedButton(onClick = onInstallDistro, enabled = !busy, shape = RoundedCornerShape(8.dp)) {
                Text("Distro Repo ($pkgMgr)", fontSize = 11.5.sp)
            }
            OutlinedButton(onClick = onInstallBuiltin, enabled = !busy, shape = RoundedCornerShape(8.dp)) {
                Text("Built-in Installer", fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
private fun QuickCalculatorDialog(onDismiss: () -> Unit) {
    var expr by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = TelosSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(380.dp).border(1.dp, TelosBorder, RoundedCornerShape(16.dp))) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Telos Calculator (Native)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(
                    value = expr,
                    onValueChange = {
                        expr = it
                        answer = evalSimpleMath(it)
                    },
                    placeholder = { Text("e.g. (128 * 4) + 32") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(if (answer.isEmpty()) "Result appears as you type" else "= $answer", fontSize = 18.sp, color = TelosEmerald)
                Button(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Close") }
            }
        }
    }
}

private fun evalSimpleMath(raw: String): String = evaluateMathExpression(raw)

@Composable
private fun QuickNotesDialog(onDismiss: () -> Unit) {
    val notesFile = remember {
        val dir = File(System.getProperty("user.home"), ".config/telos-desktop")
        dir.mkdirs()
        File(dir, "notes.txt")
    }
    var text by remember { mutableStateOf(if (notesFile.exists()) notesFile.readText() else "") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = TelosSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.width(500.dp).border(1.dp, TelosBorder, RoundedCornerShape(16.dp))) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Telos Notes (Native)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        notesFile.writeText(text)
                        onDismiss()
                    }) { Text("Save") }
                }
            }
        }
    }
}
