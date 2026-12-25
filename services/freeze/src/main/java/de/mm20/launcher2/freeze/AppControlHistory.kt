package de.mm20.launcher2.freeze

import android.content.Context
import android.os.Process
import de.mm20.launcher2.network.api.AppRule
import de.mm20.launcher2.network.api.FirewallController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class AppControlActionKind {
    Freeze,
    Unfreeze,
    FirewallRule,
    AppOp,
    Preset,
    ArtOptimize,
    StandbyBucket,
    ComponentToggle,
}

@Serializable
data class AppControlAction(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val packageName: String,
    val appLabel: String,
    val userId: Int = 0,
    val kind: AppControlActionKind,
    val detail: String = "",
    /** Previous freeze state for Freeze/Unfreeze/Preset undo. */
    val previousFrozen: Boolean? = null,
    /** Serialized previous [AppRule] for FirewallRule/Preset undo. */
    val previousRuleJson: String? = null,
    /** AppOp name and prior mode for AppOp undo. */
    val opName: String? = null,
    val previousOpMode: String? = null,
    /** Prior standby bucket CLI token for StandbyBucket undo. */
    val previousBucket: String? = null,
    /** Flattened ComponentName (`pkg/cls`) and prior enabled boolean for ComponentToggle undo. */
    val componentFlatName: String? = null,
    val previousComponentEnabled: Boolean? = null,
) {
    val canUndo: Boolean
        get() = when (kind) {
            AppControlActionKind.Freeze, AppControlActionKind.Unfreeze -> previousFrozen != null
            AppControlActionKind.FirewallRule -> previousRuleJson != null
            AppControlActionKind.AppOp -> !opName.isNullOrBlank() && !previousOpMode.isNullOrBlank()
            AppControlActionKind.Preset -> previousFrozen != null || previousRuleJson != null
            AppControlActionKind.ArtOptimize -> false
            AppControlActionKind.StandbyBucket -> !previousBucket.isNullOrBlank()
            AppControlActionKind.ComponentToggle -> !componentFlatName.isNullOrBlank() && previousComponentEnabled != null
        }
}

/**
 * Persisted ring buffer of recent Freeze, Firewall, AppOps, Preset, Standby Bucket, Component,
 * and ART actions with 1-tap undo support (inspired by App Manager v4 Operations History).
 */
class AppControlHistory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _entries = MutableStateFlow(loadInitial())
    val entries: StateFlow<List<AppControlAction>> = _entries.asStateFlow()

    fun recordFreeze(packageName: String, appLabel: String, userId: Int, frozenNow: Boolean) {
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = userId,
                kind = if (frozenNow) AppControlActionKind.Freeze else AppControlActionKind.Unfreeze,
                previousFrozen = !frozenNow,
            )
        )
    }

    fun recordFirewallRule(
        packageName: String,
        appLabel: String,
        previousRule: AppRule,
        summaryDetail: String,
    ) {
        val serialized = runCatching { json.encodeToString(previousRule) }.getOrNull()
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = Process.myUid() / 100000,
                kind = AppControlActionKind.FirewallRule,
                detail = summaryDetail,
                previousRuleJson = serialized,
            )
        )
    }

    fun recordAppOp(
        packageName: String,
        appLabel: String,
        userId: Int,
        opName: String,
        previousMode: String,
        newMode: String,
    ) {
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = userId,
                kind = AppControlActionKind.AppOp,
                detail = "$opName → $newMode",
                opName = opName,
                previousOpMode = previousMode,
            )
        )
    }

    fun recordPreset(
        packageName: String,
        appLabel: String,
        userId: Int,
        preset: AppHardeningPreset,
        wasFrozen: Boolean,
        previousRule: AppRule?,
    ) {
        recordNamedPreset(
            packageName = packageName,
            appLabel = appLabel,
            userId = userId,
            presetName = preset.name,
            wasFrozen = wasFrozen,
            previousRule = previousRule,
        )
    }

    fun recordNamedPreset(
        packageName: String,
        appLabel: String,
        userId: Int,
        presetName: String,
        wasFrozen: Boolean,
        previousRule: AppRule?,
    ) {
        val serializedRule = previousRule?.let { runCatching { json.encodeToString(it) }.getOrNull() }
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = userId,
                kind = AppControlActionKind.Preset,
                detail = presetName,
                previousFrozen = wasFrozen,
                previousRuleJson = serializedRule,
            )
        )
    }

    fun recordArtOptimize(packageName: String, appLabel: String, userId: Int) {
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = userId,
                kind = AppControlActionKind.ArtOptimize,
                detail = "speed-profile",
            )
        )
    }

    fun recordStandbyBucket(
        packageName: String,
        appLabel: String,
        userId: Int,
        previousBucket: AppStandbyBucket?,
        newBucket: AppStandbyBucket,
    ) {
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = userId,
                kind = AppControlActionKind.StandbyBucket,
                detail = "${previousBucket?.cliName ?: "?"} → ${newBucket.cliName}",
                previousBucket = previousBucket?.cliName,
            )
        )
    }

    fun recordComponentToggle(
        packageName: String,
        appLabel: String,
        userId: Int,
        componentFlatName: String,
        previouslyEnabled: Boolean,
    ) {
        val shortClass = componentFlatName.substringAfterLast('.')
        append(
            AppControlAction(
                packageName = packageName,
                appLabel = appLabel,
                userId = userId,
                kind = AppControlActionKind.ComponentToggle,
                detail = "$shortClass → ${if (previouslyEnabled) "disabled" else "enabled"}",
                componentFlatName = componentFlatName,
                previousComponentEnabled = previouslyEnabled,
            )
        )
    }

    /** Reverts [action] and removes it from the history list when successful. */
    suspend fun undo(
        action: AppControlAction,
        freezeManager: FreezeManager,
        firewall: FirewallController,
    ): Boolean = withContext(Dispatchers.IO) {
        val ok = when (action.kind) {
            AppControlActionKind.Freeze, AppControlActionKind.Unfreeze -> {
                val wantFrozen = action.previousFrozen ?: return@withContext false
                if (wantFrozen) {
                    action.packageName in freezeManager.freeze(action.packageName, action.userId)
                } else {
                    action.packageName in freezeManager.unfreeze(action.packageName, action.userId)
                }
            }
            AppControlActionKind.FirewallRule -> {
                val prev = decodeRule(action.previousRuleJson) ?: return@withContext false
                runCatching { firewall.setAppRule(prev); true }.getOrDefault(false)
            }
            AppControlActionKind.AppOp -> {
                val op = action.opName ?: return@withContext false
                val mode = action.previousOpMode ?: return@withContext false
                AppHardeningPresets.setAppOp(action.packageName, op, mode, action.userId)
            }
            AppControlActionKind.Preset -> {
                var any = false
                action.previousFrozen?.let { wantFrozen ->
                    val frozenNow = freezeManager.isFrozen(action.packageName, action.userId)
                    if (wantFrozen != frozenNow) {
                        val changed = if (wantFrozen) {
                            action.packageName in freezeManager.freeze(action.packageName, action.userId)
                        } else {
                            action.packageName in freezeManager.unfreeze(action.packageName, action.userId)
                        }
                        if (changed) any = true
                    }
                }
                decodeRule(action.previousRuleJson)?.let { prev ->
                    if (runCatching { firewall.setAppRule(prev); true }.getOrDefault(false)) any = true
                }
                val preset = runCatching { AppHardeningPreset.valueOf(action.detail) }.getOrNull()
                if (preset != null) {
                    for (op in AppHardeningPresets.appOpsFor(preset).keys) {
                        if (AppHardeningPresets.setAppOp(action.packageName, op, "default", action.userId)) {
                            any = true
                        }
                    }
                }
                any
            }
            AppControlActionKind.ArtOptimize -> false
            AppControlActionKind.StandbyBucket -> {
                val prev = AppPowerTools.parseStandbyBucket(action.previousBucket.orEmpty())
                    ?: return@withContext false
                AppPowerTools.setStandbyBucket(action.packageName, prev, action.userId)
            }
            AppControlActionKind.ComponentToggle -> {
                val flat = action.componentFlatName ?: return@withContext false
                val wantEnabled = action.previousComponentEnabled ?: return@withContext false
                AppPowerTools.setComponentEnabled(flat, wantEnabled, action.userId)
            }
        }
        if (ok) removeById(action.id)
        ok
    }

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
            prefs.edit().remove(KEY_ENTRIES).apply()
        }
    }

    private fun append(action: AppControlAction) {
        synchronized(lock) {
            val next = capEntries(listOf(action) + _entries.value)
            _entries.value = next
            persistLocked(next)
        }
    }

    private fun removeById(id: String) {
        synchronized(lock) {
            val next = _entries.value.filterNot { it.id == id }
            _entries.value = next
            persistLocked(next)
        }
    }

    private fun loadInitial(): List<AppControlAction> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<AppControlAction>>(raw) }
            .getOrDefault(emptyList())
            .take(MAX_ENTRIES)
    }

    private fun persistLocked(list: List<AppControlAction>) {
        runCatching {
            prefs.edit().putString(KEY_ENTRIES, json.encodeToString(list)).apply()
        }
    }

    companion object {
        const val MAX_ENTRIES = 50
        private const val PREFS_NAME = "telos_app_control_history"
        private const val KEY_ENTRIES = "entries"

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        internal fun capEntries(list: List<AppControlAction>): List<AppControlAction> = list.take(MAX_ENTRIES)

        internal fun decodeRule(raw: String?): AppRule? {
            if (raw.isNullOrBlank()) return null
            return runCatching { json.decodeFromString<AppRule>(raw) }.getOrNull()
        }
    }
}
