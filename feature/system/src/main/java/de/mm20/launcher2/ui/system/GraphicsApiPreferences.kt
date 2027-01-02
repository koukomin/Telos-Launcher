package de.mm20.launcher2.ui.system

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.comms.graphics.HwuiRenderer
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.component.PrivilegedConnectionEffect
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
fun GraphicsApiPreferenceCategory() {
    val context = LocalContext.current
    val comms: CommsSettings = koinInject()
    val scope = rememberCoroutineScope()
    val saved by comms.hwuiRenderer.collectAsStateWithLifecycle(HwuiRenderer.MODE_DEFAULT)
    val restore by comms.hwuiRestoreOnBoot.collectAsStateWithLifecycle(true)
    val restartNotice by comms.hwuiShowRestartNotice.collectAsStateWithLifecycle(true)
    var showRestart by remember { mutableStateOf(false) }
    var pendingMode by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<HwuiRenderer.State?>(null) }
    var revision by remember { mutableIntStateOf(0) }

    PrivilegedConnectionEffect { revision++ }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    LaunchedEffect(revision, busy) {
        if (!busy) state = HwuiRenderer.state(context)
    }

    fun apply(mode: String) {
        if (busy) return
        pendingMode = mode
        busy = true
        scope.launch {
            try {
                val result = HwuiRenderer.applyAndSave(context, comms, mode)
                when (result) {
                    HwuiRenderer.Result.Applied -> {
                        pendingMode = null
                        if (restartNotice) showRestart = true
                        else Toast.makeText(context, I18nR.string.hc_done, Toast.LENGTH_SHORT).show()
                    }
                    HwuiRenderer.Result.NoAccess -> Toast.makeText(
                        context,
                        I18nR.string.hc_graphics_priv_missing,
                        Toast.LENGTH_LONG,
                    ).show()
                    HwuiRenderer.Result.Unsupported -> Toast.makeText(
                        context,
                        I18nR.string.virtual_telemetry_unavailable,
                        Toast.LENGTH_LONG,
                    ).show()
                    HwuiRenderer.Result.Unverified -> Toast.makeText(
                        context,
                        I18nR.string.hc_failed_try_again,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    val defaultLabel = stringResource(I18nR.string.hc_graphics_default)
    val vulkanLabel = stringResource(I18nR.string.hc_graphics_vulkan)
    val openGlLabel = stringResource(I18nR.string.hc_graphics_opengl)
    val options = buildList {
        add(defaultLabel to HwuiRenderer.MODE_DEFAULT)
        if (state?.supportsVulkan == true) add(vulkanLabel to HwuiRenderer.MODE_VULKAN)
        add(openGlLabel to HwuiRenderer.MODE_OPENGL)
    }
    val selected = (pendingMode ?: saved).takeIf { mode -> options.any { it.second == mode } }
        ?: HwuiRenderer.MODE_DEFAULT
    val selectedLabel = options.first { it.second == selected }.first
    val command = HwuiRenderer.adbCommand(selected)
    PreferenceCategory(title = stringResource(I18nR.string.hc_graphics_api)) {
        Preference(
            title = stringResource(I18nR.string.hc_graphics_api_about),
            summary = stringResource(I18nR.string.app_polish_renderer_restart),
        )
        ListPreference(
            title = stringResource(I18nR.string.hc_graphics_renderer),
            summary = selectedLabel,
            items = options,
            value = selected,
            onValueChanged = ::apply,
            enabled = !busy && state != null,
        )
        Preference(
            title = HwuiRenderer.PROPERTY,
            summary = when (val value = state?.overrideValue) {
                "" -> defaultLabel
                null -> stringResource(I18nR.string.hc_graphics_unknown)
                else -> value
            },
            onClick = { revision++ },
            enabled = !busy,
        )
        Preference(
            title = stringResource(I18nR.string.hc_apply_and_check),
            summary = when (state?.privileged) {
                true -> stringResource(I18nR.string.hc_graphics_priv_ok)
                false -> stringResource(I18nR.string.hc_graphics_priv_missing)
                null -> null
            },
            onClick = { apply(selected) },
            enabled = !busy && state != null,
        )
        SwitchPreference(
            title = stringResource(I18nR.string.hc_graphics_restore_boot),
            summary = stringResource(I18nR.string.hc_graphics_restore_boot_summary),
            value = restore,
            onValueChanged = comms::setHwuiRestoreOnBoot,
        )
        SwitchPreference(
            title = stringResource(I18nR.string.app_polish_restart_notice),
            summary = stringResource(I18nR.string.app_polish_renderer_restart),
            value = restartNotice,
            onValueChanged = comms::setHwuiShowRestartNotice,
        )
        Preference(
            title = stringResource(I18nR.string.hc_graphics_copy_adb),
            summary = command,
            onClick = {
                val clip = ClipData.newPlainText("adb", command)
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                Toast.makeText(context, I18nR.string.hc_graphics_adb_copied, Toast.LENGTH_SHORT).show()
            },
        )
    }
    if (showRestart) {
        TelosDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { showRestart = false },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.hc_graphics_api)) } },
            text = { Text(stringResource(I18nR.string.app_polish_renderer_restart)) },
            confirmButton = {
                TextButton(onClick = { showRestart = false }) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
}
