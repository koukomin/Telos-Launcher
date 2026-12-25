package de.mm20.launcher2.freeze

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.AppRule
import de.mm20.launcher2.network.api.FirewallController
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koin.core.context.GlobalContext
import java.util.UUID

/** User-defined hardening preset combining Freeze, Standby Bucket, Firewall, and AppOps. */
@Serializable
data class CustomHardeningPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val freeze: Boolean = false,
    val standbyBucket: String? = null,
    val blockWifi: Boolean = false,
    val blockMobile: Boolean = false,
    val blockRoaming: Boolean = false,
    val blockBackground: Boolean = false,
    val blockScreenOff: Boolean = false,
    val deniedAppOps: List<String> = emptyList(),
)

/** Portable JSON snapshot of Telos Apps hardening state for backup & device migration. */
@Serializable
data class AppPolicySnapshot(
    val version: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val frozenPackages: List<String> = emptyList(),
    val autoFreezeCandidates: List<String> = emptyList(),
    val autoFreezeExcluded: List<String> = emptyList(),
    val customPresets: List<CustomHardeningPreset> = emptyList(),
)

data class PolicyImportResult(
    val presetsImported: Int,
    val frozenRestored: Int,
    val excludedRestored: Int,
)

/**
 * Persisted store for user-defined hardening presets, portable policy snapshots,
 * and the opt-in "Prompt to harden newly installed apps" preference.
 */
class CustomHardeningPresetsStore(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _presets = MutableStateFlow(loadPresets())
    val presets: StateFlow<List<CustomHardeningPreset>> = _presets.asStateFlow()

    private val _newAppPromptEnabled = MutableStateFlow(prefs.getBoolean(KEY_NEW_APP_PROMPT, false))
    val newAppPromptEnabled: StateFlow<Boolean> = _newAppPromptEnabled.asStateFlow()

    fun setNewAppPromptEnabled(enabled: Boolean) {
        synchronized(lock) {
            _newAppPromptEnabled.value = enabled
            prefs.edit().putBoolean(KEY_NEW_APP_PROMPT, enabled).apply()
        }
    }

    fun save(preset: CustomHardeningPreset) {
        val trimmed = preset.copy(name = preset.name.trim().ifBlank { "Custom Preset" })
        synchronized(lock) {
            val current = _presets.value.filterNot { it.id == trimmed.id }
            val next = (listOf(trimmed) + current).take(MAX_PRESETS)
            _presets.value = next
            persistPresetsLocked(next)
        }
    }

    fun delete(id: String) {
        synchronized(lock) {
            val next = _presets.value.filterNot { it.id == id }
            _presets.value = next
            persistPresetsLocked(next)
        }
    }

    /** Applies a [CustomHardeningPreset] across Freeze, Standby Bucket, Firewall, and AppOps. */
    suspend fun apply(
        preset: CustomHardeningPreset,
        packageName: String,
        label: String,
        userId: Int = Process.myUid() / 100000,
        freezeManager: FreezeManager,
        firewall: FirewallController,
        directory: AppDirectory,
        history: AppControlHistory? = null,
    ): AppHardeningPresets.ApplyOutcome = withContext(Dispatchers.IO) {
        val wasFrozen = freezeManager.isFrozen(packageName, userId)
        val freezeApplied = if (preset.freeze && !wasFrozen) {
            packageName in freezeManager.freeze(packageName, userId)
        } else {
            false
        }

        val targetBucket = preset.standbyBucket?.let { AppPowerTools.parseStandbyBucket(it) }
        val bucketApplied = if (targetBucket != null) {
            AppPowerTools.setStandbyBucket(packageName, targetBucket, userId)
        } else {
            false
        }

        var firewallApplied = false
        val appEntry = directory.byPackage(packageName)
        val previousRule = appEntry?.let { firewall.appRules.value[it.appId] ?: AppRule(it.appId) }
        if (appEntry != null && previousRule != null) {
            val nextRule = previousRule.copy(
                blockWifi = previousRule.blockWifi || preset.blockWifi,
                blockMobile = previousRule.blockMobile || preset.blockMobile,
                blockRoaming = previousRule.blockRoaming || preset.blockRoaming,
                blockBackground = previousRule.blockBackground || preset.blockBackground,
                blockScreenOff = previousRule.blockScreenOff || preset.blockScreenOff,
            )
            if (nextRule != previousRule) {
                runCatching {
                    firewall.setAppRule(nextRule)
                    firewallApplied = true
                }
            }
        }

        var opsApplied = 0
        for (op in preset.deniedAppOps) {
            if (AppHardeningPresets.setAppOp(packageName, op, "ignore", userId)) opsApplied++
        }

        val outcome = AppHardeningPresets.ApplyOutcome(
            freezeApplied = freezeApplied || bucketApplied,
            firewallApplied = firewallApplied,
            appOpsApplied = opsApplied,
        )
        if (outcome.anyApplied && history != null) {
            history.recordNamedPreset(
                packageName = packageName,
                appLabel = label,
                userId = userId,
                presetName = preset.name,
                wasFrozen = wasFrozen,
                previousRule = previousRule,
            )
        }
        outcome
    }

    /** Exports frozen apps, auto-freeze candidates/exclusions, and custom presets as pretty JSON. */
    suspend fun exportPolicySnapshotJson(
        freezeManager: FreezeManager,
        settings: FreezeSettings,
    ): String = withContext(Dispatchers.IO) {
        val installed = runCatching {
            context.packageManager.getInstalledPackages(android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS or android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES)
                .map { it.packageName }
        }.getOrDefault(emptyList())
        val frozen = installed.filter { freezeManager.isFrozen(it) }.sorted()
        val candidates = runCatching { settings.candidates.first().sorted() }.getOrDefault(emptyList())
        val excluded = runCatching { settings.neverFreezeApps.first().sorted() }.getOrDefault(emptyList())
        val snapshot = AppPolicySnapshot(
            frozenPackages = frozen,
            autoFreezeCandidates = candidates,
            autoFreezeExcluded = excluded,
            customPresets = _presets.value,
        )
        encodeSnapshot(snapshot)
    }

    /** Imports a JSON policy snapshot, merging custom presets and restoring candidates/exclusions & frozen apps. */
    suspend fun importPolicySnapshotJson(
        rawJson: String,
        freezeManager: FreezeManager,
        settings: FreezeSettings,
    ): PolicyImportResult? = withContext(Dispatchers.IO) {
        val snapshot = decodeSnapshot(rawJson) ?: return@withContext null
        var presetsCount = 0
        for (preset in snapshot.customPresets) {
            save(preset)
            presetsCount++
        }
        val installed = runCatching {
            context.packageManager.getInstalledPackages(android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS or android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES)
                .map { it.packageName }.toSet()
        }.getOrDefault(emptySet())

        val validCandidates = snapshot.autoFreezeCandidates.filter { it in installed }.toSet()
        if (validCandidates.isNotEmpty()) {
            runCatching { settings.setCandidates(validCandidates, true) }
        }
        var excludedCount = 0
        for (pkg in snapshot.autoFreezeExcluded) {
            if (pkg in installed) {
                runCatching {
                    settings.setNeverFreeze(pkg, true)
                    excludedCount++
                }
            }
        }
        val toFreeze = snapshot.frozenPackages.filter { it in installed && it != context.packageName }
        val frozenRestored = if (toFreeze.isNotEmpty()) {
            runCatching { freezeManager.freeze(toFreeze).size }.getOrDefault(0)
        } else {
            0
        }
        PolicyImportResult(
            presetsImported = presetsCount,
            frozenRestored = frozenRestored,
            excludedRestored = excludedCount,
        )
    }

    private fun loadPresets(): List<CustomHardeningPreset> {
        val raw = prefs.getString(KEY_PRESETS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CustomHardeningPreset>>(raw) }
            .getOrDefault(emptyList())
            .take(MAX_PRESETS)
    }

    private fun persistPresetsLocked(list: List<CustomHardeningPreset>) {
        runCatching {
            prefs.edit().putString(KEY_PRESETS, json.encodeToString(list)).apply()
        }
    }

    companion object {
        const val MAX_PRESETS = 24
        private const val PREFS_NAME = "telos_custom_hardening_presets"
        private const val KEY_PRESETS = "presets"
        private const val KEY_NEW_APP_PROMPT = "new_app_harden_prompt"

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

        fun encodeSnapshot(snapshot: AppPolicySnapshot): String = json.encodeToString(snapshot)

        fun decodeSnapshot(raw: String): AppPolicySnapshot? =
            runCatching { json.decodeFromString<AppPolicySnapshot>(raw) }.getOrNull()
    }
}

/**
 * Posts an opt-in quick-hardening notification whenever a brand new app is installed,
 * letting the user apply Deep Sleep, Offline Only, or Privacy Shield in 1 tap.
 */
object NewAppHardeningNotifier {
    const val CHANNEL_ID = "telos_new_app_harden"
    const val ACTION_APPLY_PRESET = "de.mm20.launcher2.freeze.ACTION_NEW_APP_HARDEN_PRESET"
    const val EXTRA_PACKAGE = "package_name"
    const val EXTRA_LABEL = "app_label"
    const val EXTRA_PRESET = "preset_name"
    const val EXTRA_NOTIFICATION_ID = "notification_id"

    fun showPrompt(context: Context, packageName: String) {
        if (packageName == context.packageName) return
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "New app hardening",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(channel)
        }
        val label = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)

        val notifId = 0x7E100000 or (packageName.hashCode() and 0xFFFF)

        fun actionIntent(preset: AppHardeningPreset, reqOffset: Int): PendingIntent {
            val intent = Intent(context, NewAppHardeningReceiver::class.java).apply {
                action = ACTION_APPLY_PRESET
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_PRESET, preset.name)
                putExtra(EXTRA_NOTIFICATION_ID, notifId)
            }
            return PendingIntent.getBroadcast(
                context,
                notifId + reqOffset,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(de.mm20.launcher2.base.R.drawable.lock_24px)
            .setContentTitle(label)
            .setContentText(packageName)
            .setAutoCancel(true)
            .addAction(0, "Deep Sleep", actionIntent(AppHardeningPreset.DeepSleep, 1))
            .addAction(0, "Offline", actionIntent(AppHardeningPreset.OfflineOnly, 2))
            .addAction(0, "Privacy", actionIntent(AppHardeningPreset.PrivacyShield, 3))
            .build()

        runCatching { nm.notify(notifId, notification) }
    }
}

class NewAppHardeningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NewAppHardeningNotifier.ACTION_APPLY_PRESET) return
        val pkg = intent.getStringExtra(NewAppHardeningNotifier.EXTRA_PACKAGE) ?: return
        val label = intent.getStringExtra(NewAppHardeningNotifier.EXTRA_LABEL) ?: pkg
        val presetName = intent.getStringExtra(NewAppHardeningNotifier.EXTRA_PRESET) ?: return
        val preset = runCatching { AppHardeningPreset.valueOf(presetName) }.getOrNull() ?: return
        val notifId = intent.getIntExtra(NewAppHardeningNotifier.EXTRA_NOTIFICATION_ID, 0)
        if (notifId != 0) {
            context.getSystemService<NotificationManager>()?.cancel(notifId)
        }

        val koin = GlobalContext.getOrNull() ?: return
        val freezeManager = runCatching { koin.get<FreezeManager>() }.getOrNull() ?: return
        val firewall = runCatching { koin.get<FirewallController>() }.getOrNull() ?: return
        val directory = runCatching { koin.get<AppDirectory>() }.getOrNull() ?: return
        val history = runCatching { koin.get<AppControlHistory>() }.getOrNull()

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AppHardeningPresets.apply(
                    preset = preset,
                    packageName = pkg,
                    label = label,
                    freezeManager = freezeManager,
                    firewall = firewall,
                    directory = directory,
                    history = history,
                )
            } finally {
                pending.finish()
            }
        }
    }
}
