package de.mm20.launcher2.freeze

import android.os.Process
import de.mm20.launcher2.ktx.TelosShellEngine
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.AppRule
import de.mm20.launcher2.network.api.FirewallController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 1-tap cross-subsystem hardening presets combining Freeze, Firewall, and AppOps rules
 * (inspired by App Manager profiles, Rikka App Ops templates, and RethinkDNS presets).
 */
enum class AppHardeningPreset {
    /** Freeze app, block background/screen-off network, and deny background execution & wake locks. */
    DeepSleep,
    /** Cut all Wi-Fi, mobile, roaming, and background network access + deny background run. */
    OfflineOnly,
    /** Restrict sensitive privacy AppOps (clipboard, location, camera, mic, usage stats). */
    PrivacyShield,
    /** Restore app to unfrozen, default network rule, and default AppOps modes. */
    ResetDefault,
}

/** Normalized UAD-NG debloat safety tier for color-coded UI guardrails. */
enum class UadSafetyTier {
    Recommended,
    Advanced,
    Expert,
    Unsafe,
    Unknown,
}

data class KeyAppOpState(
    val op: String,
    val mode: String,
) {
    val isRestricted: Boolean
        get() = mode.equals("ignore", ignoreCase = true) || mode.equals("deny", ignoreCase = true)
}

object AppHardeningPresets {
    /** High-impact privacy & battery AppOps exposed directly in the Unified App Control Center. */
    val KEY_APP_OPS: List<String> = listOf(
        "RUN_IN_BACKGROUND",
        "RUN_ANY_IN_BACKGROUND",
        "WAKE_LOCK",
        "READ_CLIPBOARD",
        "COARSE_LOCATION",
        "FINE_LOCATION",
        "CAMERA",
        "RECORD_AUDIO",
        "GET_USAGE_STATS",
    )

    private val APP_OP_LINE = Regex("""^([A-Z0-9_]+):\s+([a-zA-Z_]+)""")
    private val SAFE_PACKAGE = Regex("""^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*$""")

    /** Classifies a UAD-NG recommendation string into a structured safety tier. */
    fun safetyTier(recommendation: String?): UadSafetyTier = when (recommendation?.trim()?.lowercase(Locale.ROOT)) {
        "recommended" -> UadSafetyTier.Recommended
        "advanced" -> UadSafetyTier.Advanced
        "expert" -> UadSafetyTier.Expert
        "unsafe" -> UadSafetyTier.Unsafe
        else -> UadSafetyTier.Unknown
    }

    /** Pure rule transformation for a given [preset] on an app's [AppRule]. */
    fun firewallRuleFor(current: AppRule, preset: AppHardeningPreset): AppRule = when (preset) {
        AppHardeningPreset.DeepSleep -> current.copy(
            blockBackground = true,
            blockScreenOff = true,
        )
        AppHardeningPreset.OfflineOnly -> current.copy(
            blockWifi = true,
            blockMobile = true,
            blockRoaming = true,
            blockBackground = true,
        )
        AppHardeningPreset.PrivacyShield -> current
        AppHardeningPreset.ResetDefault -> AppRule(current.appId)
    }

    /** Pure AppOps map (`op -> mode`) applied by [preset]. */
    fun appOpsFor(preset: AppHardeningPreset): Map<String, String> = when (preset) {
        AppHardeningPreset.DeepSleep -> mapOf(
            "RUN_IN_BACKGROUND" to "ignore",
            "RUN_ANY_IN_BACKGROUND" to "ignore",
            "WAKE_LOCK" to "ignore",
        )
        AppHardeningPreset.OfflineOnly -> mapOf(
            "RUN_IN_BACKGROUND" to "ignore",
            "RUN_ANY_IN_BACKGROUND" to "ignore",
        )
        AppHardeningPreset.PrivacyShield -> mapOf(
            "READ_CLIPBOARD" to "ignore",
            "COARSE_LOCATION" to "ignore",
            "FINE_LOCATION" to "ignore",
            "CAMERA" to "ignore",
            "RECORD_AUDIO" to "ignore",
            "GET_USAGE_STATS" to "ignore",
        )
        AppHardeningPreset.ResetDefault -> KEY_APP_OPS.associateWith { "default" }
    }

    /** Parses `cmd appops get <pkg>` output into a map of `OP_NAME -> mode`. */
    fun parseAppOpsDump(dump: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (raw in dump.lineSequence()) {
            val match = APP_OP_LINE.find(raw.trim()) ?: continue
            val op = match.groupValues[1]
            val mode = match.groupValues[2].lowercase(Locale.ROOT)
            if (op.equals("UID", ignoreCase = true)) continue
            result[op] = mode
        }
        return result
    }

    /** Reads the current modes for [KEY_APP_OPS] off the main thread via Shizuku/root shell. */
    suspend fun readKeyAppOps(
        packageName: String,
        userId: Int = Process.myUid() / 100000,
    ): List<KeyAppOpState>? = withContext(Dispatchers.IO) {
        if (!SAFE_PACKAGE.matches(packageName)) return@withContext null
        val res = TelosShellEngine.execResult(
            "cmd appops get --user $userId $packageName",
            timeoutMs = 6_000L,
        )
        if (!res.isSuccess || res.stdout.isBlank()) return@withContext null
        val parsed = parseAppOpsDump(res.stdout)
        KEY_APP_OPS.map { op -> KeyAppOpState(op = op, mode = parsed[op] ?: "allow") }
    }

    /** Extended privacy & power ops supported by both per-app control and the Privacy Audit Matrix. */
    val AUDIT_APP_OPS: List<String> = KEY_APP_OPS + listOf(
        "SYSTEM_ALERT_WINDOW",
        "WRITE_SETTINGS",
    )

    /** Sets a single AppOp mode (`allow`, `ignore`, `default`, `foreground`) via shell. */
    suspend fun setAppOp(
        packageName: String,
        op: String,
        mode: String,
        userId: Int = Process.myUid() / 100000,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_PACKAGE.matches(packageName)) return@withContext false
        if (op !in AUDIT_APP_OPS) return@withContext false
        if (mode !in setOf("allow", "ignore", "deny", "default", "foreground")) return@withContext false
        TelosShellEngine.execResult(
            "cmd appops set --user $userId $packageName $op $mode",
            timeoutMs = 5_000L,
        ).isSuccess
    }

    /** Triggers ART speed-profile compilation for a single package via Shizuku/root shell. */
    suspend fun compileArtProfile(
        packageName: String,
        userId: Int = Process.myUid() / 100000,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_PACKAGE.matches(packageName)) return@withContext false
        TelosShellEngine.execResult(
            "cmd package compile -f -m speed-profile --user $userId $packageName",
            timeoutMs = 20_000L,
        ).isSuccess
    }

    data class ApplyOutcome(
        val freezeApplied: Boolean = false,
        val firewallApplied: Boolean = false,
        val appOpsApplied: Int = 0,
    ) {
        val anyApplied: Boolean get() = freezeApplied || firewallApplied || appOpsApplied > 0
    }

    /**
     * Applies [preset] across Freeze, Firewall, and AppOps for [packageName] and records the
     * action in [history] when provided.
     */
    suspend fun apply(
        preset: AppHardeningPreset,
        packageName: String,
        label: String,
        userId: Int = Process.myUid() / 100000,
        freezeManager: FreezeManager,
        firewall: FirewallController,
        directory: AppDirectory,
        history: AppControlHistory? = null,
    ): ApplyOutcome = withContext(Dispatchers.IO) {
        val wasFrozen = freezeManager.isFrozen(packageName, userId)
        val freezeApplied = when (preset) {
            AppHardeningPreset.DeepSleep -> packageName in freezeManager.freeze(packageName, userId)
            AppHardeningPreset.ResetDefault -> if (wasFrozen) packageName in freezeManager.unfreeze(packageName, userId) else false
            else -> false
        }

        var firewallApplied = false
        val appEntry = directory.byPackage(packageName)
        val previousRule = appEntry?.let { firewall.appRules.value[it.appId] ?: AppRule(it.appId) }
        if (appEntry != null && previousRule != null) {
            val nextRule = firewallRuleFor(previousRule, preset)
            if (nextRule != previousRule) {
                runCatching {
                    firewall.setAppRule(nextRule)
                    firewallApplied = true
                }
            }
        }

        var opsApplied = 0
        for ((op, mode) in appOpsFor(preset)) {
            if (setAppOp(packageName, op, mode, userId)) opsApplied++
        }

        val outcome = ApplyOutcome(
            freezeApplied = freezeApplied,
            firewallApplied = firewallApplied,
            appOpsApplied = opsApplied,
        )
        if (outcome.anyApplied && history != null) {
            history.recordPreset(
                packageName = packageName,
                appLabel = label,
                userId = userId,
                preset = preset,
                wasFrozen = wasFrozen,
                previousRule = previousRule,
            )
        }
        outcome
    }
}
