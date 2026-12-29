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
    var installLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var isInstalling by remember { mutableStateOf(false) }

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
        while (true) {
            now = LocalDateTime.now()
            delay(15_000)
        }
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
                "files" -> {
                    val home = System.getProperty("user.home")
                    ProcessBuilder("xdg-open", home).start()
                }
                "calculator" -> showCalcDialog = true
                "notes" -> showNotesDialog = true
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
                val ok = DesktopAppScanner.launchLinuxApp(app)
                statusBanner = if (ok) "Launched ${app.name}" else "Failed to launch ${app.name}"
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
                        Text("Run .APK", fontSize = 12.sp)
                    }

                    IconButton(onClick = { refreshAppsAndStatus() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh apps", tint = TelosMuted)
                    }

                    IconButton(onClick = onExitSession) {
                        Icon(Icons.Rounded.Logout, contentDescription = "Exit session", tint = TelosMuted)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Telos Clock + Search Bar (matching Kvaesitso/Telos home aesthetic)
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("HH:mm")),
                    fontSize = 52.sp,
                    fontWeight = FontWeight.Light,
                    color = TelosText,
                )
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
                    fontSize = 13.sp,
                    color = TelosMuted,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search Linux apps, Flatpak, Android apps, Telos Virtual…", color = TelosMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TelosIndigoSoft) },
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
                        focusedBorderColor = TelosIndigo,
                        unfocusedBorderColor = TelosBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(0.72f),
                )
            }

            Spacer(Modifier.height(14.dp))

            // Category Filters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChipItem("All (${allApps.size})", activeFilter == null) { activeFilter = null }
                Spacer(Modifier.width(8.dp))
                FilterChipItem("Telos Virtual", activeFilter == AppSource.VIRTUAL) { activeFilter = AppSource.VIRTUAL }
                Spacer(Modifier.width(8.dp))
                FilterChipItem("Linux", activeFilter == AppSource.LINUX) { activeFilter = AppSource.LINUX }
                Spacer(Modifier.width(8.dp))
                FilterChipItem("Flatpak", activeFilter == AppSource.FLATPAK) { activeFilter = AppSource.FLATPAK }
                Spacer(Modifier.width(8.dp))
                FilterChipItem("Android", activeFilter == AppSource.ANDROID) { activeFilter = AppSource.ANDROID }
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

            Spacer(Modifier.height(14.dp))

            // Unified Apps Grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 164.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(filteredApps, key = { it.id }) { app ->
                    AppCard(app = app, onClick = { launchApp(app) })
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
private fun AppCard(app: DesktopApp, onClick: () -> Unit) {
    val (accent, icon) = when (app.source) {
        AppSource.VIRTUAL -> TelosIndigo to Icons.Rounded.AutoAwesome
        AppSource.ANDROID -> TelosEmerald to Icons.Rounded.Android
        AppSource.FLATPAK -> Color(0xFF38BDF8) to Icons.Rounded.Inventory2
        AppSource.SNAP -> TelosAmber to Icons.Rounded.Extension
        AppSource.LINUX -> Color(0xFFA78BFA) to Icons.Rounded.Apps
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TelosCard)
            .border(1.dp, TelosBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Text(app.source.label, fontSize = 10.sp, color = accent, fontWeight = FontWeight.SemiBold)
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

private fun evalSimpleMath(raw: String): String {
    val cleaned = raw.trim().replace(" ", "")
    if (cleaned.isEmpty() || !Regex("^[0-9+\\-*/.]+$").matches(cleaned)) return ""
    return try {
        val parts = Regex("(?<=[+\\-*/])|(?=[+\\-*/])").split(cleaned).filter { it.isNotEmpty() }
        var acc = parts[0].toDouble()
        var i = 1
        while (i + 1 < parts.size) {
            val op = parts[i]
            val rhs = parts[i + 1].toDouble()
            acc = when (op) {
                "+" -> acc + rhs
                "-" -> acc - rhs
                "*" -> acc * rhs
                "/" -> if (rhs == 0.0) return "∞" else acc / rhs
                else -> return ""
            }
            i += 2
        }
        if (acc % 1.0 == 0.0) acc.toLong().toString() else "%.4f".format(acc).trimEnd('0').trimEnd('.')
    } catch (_: Exception) {
        ""
    }
}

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
