package de.mm20.launcher2.ui.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import de.mm20.launcher2.ui.agents.AgentCatalog

enum class AssistantLaunchMode(val id: String) {
    Voice("voice"), Assist("assist"), App("app");

    companion object {
        fun fromId(id: String?): AssistantLaunchMode = entries.firstOrNull { it.id == id } ?: Assist
    }
}

data class AssistantEntry(
    val packageName: String,
    val label: String,
    /** True when the package declares a VoiceInteractionService or handles ACTION_ASSIST. */
    val assistantCapable: Boolean,
    /** Frozen/disabled/hidden state name (AppFreezeState), or "Normal". */
    val freezeState: String = "Normal",
) {
    val frozen: Boolean get() = freezeState != "Normal"
}

/** Pure ranking/dedupe/fallback logic, unit-tested without Android. */
object AssistantRanking {
    /**
     * Dedupe by package (assistant-capable wins over catalog-only), drop Telos itself and
     * hidden entries, then order: pinned first (user order), last-used next, then user order,
     * then label. Last-used-first is the default gesture ergonomics; pins always beat it.
     */
    fun rank(
        entries: List<AssistantEntry>,
        ownPackage: String,
        lastPackage: String,
        pinned: Set<String>,
        hidden: Set<String>,
        order: List<String>,
    ): List<AssistantEntry> {
        val byPackage = linkedMapOf<String, AssistantEntry>()
        for (entry in entries) {
            if (entry.packageName == ownPackage || entry.packageName in hidden) continue
            val existing = byPackage[entry.packageName]
            if (existing == null || (entry.assistantCapable && !existing.assistantCapable)) {
                byPackage[entry.packageName] = entry
            }
        }
        val orderIndex = order.withIndex().associate { it.value to it.index }
        return byPackage.values.sortedWith(
            compareBy<AssistantEntry>(
                { if (it.packageName in pinned) 0 else 1 },
                { if (it.packageName == lastPackage) 0 else 1 },
                { orderIndex[it.packageName] ?: Int.MAX_VALUE },
                { it.label.lowercase() },
            ),
        )
    }

    /** Move [packageName] one step in the visible order; returns the new persisted order. */
    fun movedOrder(visible: List<String>, packageName: String, delta: Int): List<String> {
        val index = visible.indexOf(packageName)
        if (index < 0) return visible
        val target = (index + delta).coerceIn(0, visible.lastIndex)
        if (target == index) return visible
        val result = visible.toMutableList()
        result.removeAt(index)
        result.add(target, packageName)
        return result
    }

    /** Intent fallback chain for a launch mode: preferred first, app launch always last. */
    fun fallbackChain(mode: AssistantLaunchMode): List<AssistantLaunchMode> = when (mode) {
        AssistantLaunchMode.Voice ->
            listOf(AssistantLaunchMode.Voice, AssistantLaunchMode.Assist, AssistantLaunchMode.App)
        AssistantLaunchMode.Assist -> listOf(AssistantLaunchMode.Assist, AssistantLaunchMode.App)
        AssistantLaunchMode.App -> listOf(AssistantLaunchMode.App)
    }

    /** Direct-launch-last only on a repeat gesture inside the window, and only if opted in. */
    fun shouldDirectLaunch(
        enabled: Boolean,
        lastPackage: String,
        lastLaunchAtEpochMs: Long,
        nowEpochMs: Long,
        windowMs: Long = DIRECT_LAUNCH_WINDOW_MS,
    ): Boolean = enabled && lastPackage.isNotBlank() &&
        nowEpochMs - lastLaunchAtEpochMs in 0..windowMs

    const val DIRECT_LAUNCH_WINDOW_MS = 10L * 60L * 1000L
}

/**
 * Detect installed assistant-capable apps, including frozen/disabled/hidden ones, supplemented
 * by the known AI-agent catalog (ChatGPT/Claude/Gemini/…) whose apps may not declare an
 * assistant service. Package visibility: manifest <queries> covers ACTION_ASSIST,
 * VoiceInteractionService and the catalog packages.
 */
object AssistantDetection {
    private const val FLAGS =
        PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES

    fun detect(context: Context, custom: Set<String> = emptySet(), freezeStateOf: (String) -> String): List<AssistantEntry> {
        val pm = context.packageManager
        val capable = linkedSetOf<String>()
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_ASSIST), FLAGS)
                .forEach { capable += it.activityInfo.packageName }
        }
        runCatching {
            pm.queryIntentServices(
                Intent("android.service.voice.VoiceInteractionService"), FLAGS,
            ).forEach { capable += it.serviceInfo.packageName }
        }
        val catalog = AgentCatalog.all.flatMap { it.packages }
        val packages = (capable + catalog + custom).distinct()
        return packages.mapNotNull { pkg ->
            val info = runCatching { pm.getApplicationInfo(pkg, FLAGS) }.getOrNull() ?: return@mapNotNull null
            if (info.flags and ApplicationInfo.FLAG_INSTALLED == 0) return@mapNotNull null
            AssistantEntry(
                packageName = pkg,
                label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg),
                assistantCapable = pkg in capable,
                freezeState = freezeStateOf(pkg),
            )
        }
    }

    /** Launchable installed apps, for adding any app as a custom assistant entry. */
    fun launchableApps(context: Context): List<AssistantEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { pm.queryIntentActivities(intent, FLAGS) }.getOrDefault(emptyList())
            .map { it.activityInfo.packageName }.distinct()
            .filter { it != context.packageName }
            .mapNotNull { pkg ->
                val info = runCatching { pm.getApplicationInfo(pkg, FLAGS) }.getOrNull()
                    ?: return@mapNotNull null
                AssistantEntry(
                    packageName = pkg,
                    label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg),
                    assistantCapable = false,
                )
            }.sortedBy { it.label.lowercase() }
    }

    fun icon(context: Context, packageName: String): Drawable? = runCatching {
        context.packageManager.getApplicationInfo(packageName, FLAGS)
            .loadIcon(context.packageManager)
    }.getOrNull()
}
