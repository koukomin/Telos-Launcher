package de.mm20.launcher2.ui.help

import android.Manifest
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.preferences.ui.theme.TelosThemeSettingsProvider
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * First-launch setup wizard. Simple features only (no root/Shizuku): curated
 * preset with live mock-home preview, optional default-role requests,
 * permission rationale before any system dialog, basics, accessibility,
 * restore, and a finish summary. Skippable and resumable; steps already
 * satisfied on the device are detected and skipped.
 */
@Composable
fun HelpIntroHost() {
    val uiSettings = koinInject<UiSettings>()
    val state by uiSettings.onboardingState.collectAsStateWithLifecycle(OnboardingLogic.IN_PROGRESS)
    val helpShown by uiSettings.helpIntroShown.collectAsStateWithLifecycle(true)
    val savedStep by uiSettings.onboardingStep.collectAsStateWithLifecycle(0)
    val savedSkipped by uiSettings.onboardingSkippedSteps.collectAsStateWithLifecycle(emptyList())
    if (!OnboardingLogic.shouldShow(state, helpShown)) return
    OnboardingWizard(uiSettings, savedStep, savedSkipped)
}

@Composable
private fun OnboardingWizard(uiSettings: UiSettings, savedStep: Int, savedSkipped: List<String>) {
    val context = LocalContext.current
    val done = remember { detectDoneSteps(context) }
    val steps = remember(done) { OnboardingLogic.visibleSteps(done) }
    var index by remember { mutableIntStateOf(savedStep.coerceIn(0, steps.lastIndex)) }
    var skipped by remember { mutableStateOf(savedSkipped) }
    var presetId by remember { mutableStateOf("calm") }
    var keepWallpaper by remember { mutableStateOf(true) }
    var applied by remember { mutableStateOf(false) }
    val step = steps[index]

    fun persist(newIndex: Int, newState: String = OnboardingLogic.IN_PROGRESS) {
        uiSettings.setOnboarding(newState, newIndex, presetId, skipped)
    }
    fun advance(skip: Boolean = false) {
        if (skip && step.optional && step.id !in skipped) skipped = skipped + step.id
        if (index >= steps.lastIndex) {
            uiSettings.setOnboarding(OnboardingLogic.COMPLETED, index, presetId, skipped)
        } else {
            index += 1
            persist(index)
        }
    }

    Dialog(
        onDismissRequest = { persist(index); uiSettings.setOnboarding(OnboardingLogic.SKIPPED, index, presetId, skipped) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = virtualAppPopup(),
        ) {
            Column(
                Modifier.fillMaxSize().widthIn(max = 720.dp).padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(I18nR.string.onb_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        uiSettings.setOnboarding(OnboardingLogic.SKIPPED, index, presetId, skipped)
                    }) { Text(stringResource(I18nR.string.onb_skip_all)) }
                }
                LinearProgressIndicator(
                    progress = { OnboardingLogic.progress(index, done) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(I18nR.string.onb_step_of, index + 1, steps.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (step) {
                    OnboardingStep.Welcome -> StepText(
                        I18nR.string.onb_welcome_title, I18nR.string.onb_welcome_body)
                    OnboardingStep.Preset -> PresetStep(
                        selected = presetId,
                        keepWallpaper = keepWallpaper,
                        applied = applied,
                        onSelect = { presetId = it; applied = false },
                        onKeepWallpaper = { keepWallpaper = it },
                        onApply = {
                            applyPreset(context, uiSettings, TelosPresets.byId(presetId), keepWallpaper)
                            applied = true
                        },
                        onUndo = {
                            undoPreset(context, uiSettings)
                            applied = false
                        },
                    )
                    OnboardingStep.Defaults -> DefaultsStep(context)
                    OnboardingStep.Permissions -> PermissionsStep(context)
                    OnboardingStep.Basics -> StepText(
                        I18nR.string.onb_basics_title, I18nR.string.onb_basics_body)
                    OnboardingStep.Accessibility -> AccessibilityStep(uiSettings)
                    OnboardingStep.Restore -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StepText(I18nR.string.onb_restore_title, I18nR.string.onb_restore_body)
                        OutlinedButton(onClick = {
                            openHelpRoute(context, SettingsDeepLinkContract.ROUTE_BACKUP)
                        }) { Text(stringResource(I18nR.string.onb_restore_open)) }
                    }
                    OnboardingStep.Finish -> FinishStep(context, skipped, done)
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (index > 0) {
                        OutlinedButton(onClick = { index -= 1; persist(index) }) {
                            Text(stringResource(I18nR.string.onb_back))
                        }
                    }
                    if (step.optional) {
                        TextButton(onClick = { advance(skip = true) }) {
                            Text(stringResource(I18nR.string.onb_skip_step))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { advance() }) {
                        Text(stringResource(
                            if (index >= steps.lastIndex) I18nR.string.onb_finish
                            else I18nR.string.onb_next))
                    }
                }
            }
        }
    }
}

@Composable
private fun StepText(titleRes: Int, bodyRes: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PresetStep(
    selected: String,
    keepWallpaper: Boolean,
    applied: Boolean,
    onSelect: (String) -> Unit,
    onKeepWallpaper: (Boolean) -> Unit,
    onApply: () -> Unit,
    onUndo: () -> Unit,
) {
    val preset = TelosPresets.byId(selected) ?: TelosPresets.all.first()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepText(I18nR.string.onb_preset_title, I18nR.string.onb_preset_body)
        MockHomePreview(preset)
        TelosPresets.all.forEach { p ->
            val isSel = p.id == selected
            Row(
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(if (isSel) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.dp, if (isSel) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
                    .clickable { onSelect(p.id) }
                    .semantics { role = Role.RadioButton }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(
                        Brush.verticalGradient(p.wallpaperStops.map { Color(it) }))
                )
                Column(Modifier.weight(1f)) {
                    Text(stringResource(p.nameRes), fontWeight = FontWeight.Bold)
                    Text(stringResource(p.descRes), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isSel) Text("●", color = MaterialTheme.colorScheme.primary)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.Switch(checked = keepWallpaper, onCheckedChange = onKeepWallpaper)
            Text(stringResource(I18nR.string.onb_keep_wallpaper),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onApply) {
                Text(stringResource(if (applied) I18nR.string.onb_preset_applied
                    else I18nR.string.onb_preset_apply))
            }
            if (applied) OutlinedButton(onClick = onUndo) {
                Text(stringResource(I18nR.string.onb_preset_undo))
            }
        }
    }
}

/** Illustrative mock home screen: gradient wallpaper, clock, icon grid, search, dock. */
@Composable
private fun MockHomePreview(preset: TelosPreset) {
    val accent = Color(preset.theme.accentSeedArgb)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 300.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.verticalGradient(preset.wallpaperStops.map { Color(it) }))
            .padding(20.dp)
            .semantics { contentDescription = preset.id },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text("09:41", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold)
            Text(stringResource(I18nR.string.onb_preview_date), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
        }
        repeat(2) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                repeat(preset.gridColumns) { col ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(preset.iconSize.dp)
                                .clip(if (preset.iconShape.name == "Circle") CircleShape
                                    else MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.22f))
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    if (preset.iconShape.name == "Circle") CircleShape
                                    else MaterialTheme.shapes.medium),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(16.dp).clip(CircleShape).background(accent))
                        }
                        if (preset.showLabels) {
                            Text(stringResource(I18nR.string.onb_preview_app),
                                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)).padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(stringResource(I18nR.string.onb_preview_search), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (preset.dock) {
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.18f)).padding(10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                repeat(preset.dockColumns) {
                    Box(Modifier.size(44.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.28f)))
                }
            }
        }
    }
}

@Composable
private fun DefaultsStep(context: Context) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StepText(I18nR.string.onb_defaults_title, I18nR.string.onb_defaults_body)
        RoleButton(context, RoleManager.ROLE_HOME, I18nR.string.onb_role_home)
        RoleButton(context, RoleManager.ROLE_ASSISTANT, I18nR.string.onb_role_assistant)
        if (Build.VERSION.SDK_INT >= 29) {
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text(stringResource(I18nR.string.onb_role_keyboard)) }
        }
        RoleButton(context, RoleManager.ROLE_DIALER, I18nR.string.onb_role_dialer)
        RoleButton(context, RoleManager.ROLE_SMS, I18nR.string.onb_role_sms)
    }
}

@Composable
private fun RoleButton(context: Context, role: String, labelRes: Int) {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()) { }
    var held by remember { mutableStateOf(isRoleHeld(context, role)) }
    LaunchedEffect(Unit) { held = isRoleHeld(context, role) }
    OutlinedButton(
        onClick = {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(role) && !rm.isRoleHeld(role)) {
                runCatching { launcher.launch(rm.createRequestRoleIntent(role)) }
            }
        },
        enabled = !held,
    ) {
        Text(stringResource(labelRes) + if (held) " ✓" else "")
    }
}

private fun isRoleHeld(context: Context, role: String): Boolean = runCatching {
    val rm = context.getSystemService(RoleManager::class.java)
    rm != null && rm.isRoleAvailable(role) && rm.isRoleHeld(role)
}.getOrDefault(false)

@Composable
private fun PermissionsStep(context: Context) {
    var rationaleFor by remember { mutableStateOf<String?>(null) }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StepText(I18nR.string.onb_perm_title, I18nR.string.onb_perm_body)
        // Rationale is shown first; the system dialog only opens on explicit tap.
        OutlinedButton(onClick = { rationaleFor = "notifications" }) {
            Text(stringResource(I18nR.string.onb_perm_notifications))
        }
        if (rationaleFor == "notifications") {
            Text(stringResource(I18nR.string.onb_perm_notifications_why),
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }) { Text(stringResource(I18nR.string.onb_perm_allow)) }
        }
        OutlinedButton(onClick = { rationaleFor = "listener" }) {
            Text(stringResource(I18nR.string.onb_perm_listener))
        }
        if (rationaleFor == "listener") {
            Text(stringResource(I18nR.string.onb_perm_listener_why),
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text(stringResource(I18nR.string.onb_perm_open_settings)) }
        }
        OutlinedButton(onClick = { rationaleFor = "usage" }) {
            Text(stringResource(I18nR.string.onb_perm_usage))
        }
        if (rationaleFor == "usage") {
            Text(stringResource(I18nR.string.onb_perm_usage_why),
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text(stringResource(I18nR.string.onb_perm_open_settings)) }
        }
    }
}

@Composable
private fun AccessibilityStep(uiSettings: UiSettings) {
    var scale by remember { mutableStateOf(1f) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StepText(I18nR.string.onb_a11y_title, I18nR.string.onb_a11y_body)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1f, 1.15f, 1.3f).forEach { s ->
                OutlinedButton(onClick = { scale = s; uiSettings.setFontScale(s) }) {
                    Text("${(s * 100).toInt()}%" + if (scale == s) " ✓" else "")
                }
            }
        }
        Text(stringResource(I18nR.string.onb_a11y_preview),
            style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun FinishStep(context: Context, skipped: List<String>, done: Set<String>) {
    val incomplete = OnboardingLogic.incomplete(skipped, done)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StepText(I18nR.string.onb_finish_title, I18nR.string.onb_finish_body)
        if (incomplete.isEmpty()) {
            Text("✓ " + stringResource(I18nR.string.onb_finish_all_done))
        } else {
            Text(stringResource(I18nR.string.onb_finish_incomplete),
                fontWeight = FontWeight.Bold)
            incomplete.forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("○ " + stringResource(stepTitleRes(step)), Modifier.weight(1f))
                    TextButton(onClick = {
                        openHelpRoute(context, SettingsDeepLinkContract.ROUTE_TELOS_PAGE)
                    }) { Text(stringResource(I18nR.string.onb_finish_open_help)) }
                }
            }
        }
        OutlinedButton(onClick = {
            openHelpRoute(context, SettingsDeepLinkContract.ROUTE_TELOS_PAGE)
        }) { Text(stringResource(I18nR.string.onb_finish_advanced)) }
    }
}

private fun stepTitleRes(step: OnboardingStep): Int = when (step) {
    OnboardingStep.Defaults -> I18nR.string.onb_defaults_title
    OnboardingStep.Permissions -> I18nR.string.onb_perm_title
    OnboardingStep.Basics -> I18nR.string.onb_basics_title
    OnboardingStep.Accessibility -> I18nR.string.onb_a11y_title
    OnboardingStep.Restore -> I18nR.string.onb_restore_title
    else -> I18nR.string.onb_title
}

private fun detectDoneSteps(context: Context): Set<String> {
    val done = mutableSetOf<String>()
    if (isRoleHeld(context, RoleManager.ROLE_HOME)) done += OnboardingStep.Defaults.id
    val notifGranted = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    if (notifGranted) done += OnboardingStep.Permissions.id
    return done
}

private fun applyPreset(
    context: Context,
    uiSettings: UiSettings,
    preset: TelosPreset?,
    keepWallpaper: Boolean,
) {
    if (preset == null) return
    val themeSettings = TelosThemeSettingsProvider.get(context)
    // Snapshot current look first so Undo can restore it exactly.
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        runCatching {
            uiSettings.setOnboardingPreviousLook(
                OnboardingLogic.encodeLook(themeSettings.prefs.first()))
        }
    }
    themeSettings.update { preset.theme }
    uiSettings.setIconShape(preset.iconShape)
    uiSettings.setGridColumnCount(preset.gridColumns)
    uiSettings.setGridIconSize(preset.iconSize)
    uiSettings.setGridShowLabels(preset.showLabels)
    uiSettings.setDock(preset.dock)
    uiSettings.setDockColumns(preset.dockColumns)
    uiSettings.setFontScale(preset.fontScale)
    if (!keepWallpaper) setGradientWallpaper(context, preset.wallpaperStops)
    // keepWallpaper: Dynamic accent derives from the user's wallpaper, and the
    // theme contrast policy keeps text readable over it.
}

private fun undoPreset(context: Context, uiSettings: UiSettings) {
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        runCatching {
            val encoded = uiSettings.onboardingPreviousLook.first()
            val previous = OnboardingLogic.decodeLook(encoded) ?: return@runCatching
            TelosThemeSettingsProvider.get(context).updateAndWait { previous }
        }
    }
}

private fun setGradientWallpaper(context: Context, stops: List<Long>) {
    runCatching {
        val width = 1080
        val height = 2400
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                stops.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        WallpaperManager.getInstance(context).setBitmap(bitmap)
        bitmap.recycle()
    }
}
