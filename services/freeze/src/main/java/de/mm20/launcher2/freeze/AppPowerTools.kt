package de.mm20.launcher2.freeze

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Android App Standby Buckets for lightweight "soft freeze" without disabling packages. */
enum class AppStandbyBucket(val code: Int, val cliName: String) {
    Active(10, "active"),
    WorkingSet(20, "working_set"),
    Frequent(30, "frequent"),
    Rare(40, "rare"),
    Restricted(45, "restricted"),
}

/** Component category for structured per-app component blocking. */
enum class ComponentKind {
    Activity,
    Service,
    Receiver,
    Provider,
}

/** Where an installed package originated, used for provenance badges in Telos Apps. */
enum class InstallerProvenance {
    PlayStore,
    FDroid,
    TelosStore,
    AuroraStore,
    Obtainium,
    System,
    Sideloaded,
}

data class ApkExportResult(
    val ok: Boolean,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val isSplitArchive: Boolean = false,
)

data class PrivacyAuditEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val mode: String,
)

/**
 * Power-user control engines for Telos Apps:
 * - App Standby Buckets (soft freeze)
 * - Tracker & Autostart (BOOT_COMPLETED) component classification
 * - Installer provenance & ABI detection
 * - Single & Split-APK (.apks) export
 * - Fast Privacy Audit Matrix scanning (`cmd appops query-op`)
 */
object AppPowerTools {
    private val SAFE_PACKAGE = Regex("""^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*$""")
    private val SAFE_COMPONENT = Regex("""^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*/[A-Za-z0-9_.$]+$""")

    /** Known tracker / ad / analytics SDK class prefixes used to highlight tracker components. */
    private val TRACKER_PREFIXES = listOf(
        "com.google.firebase.analytics",
        "com.google.firebase.crashlytics",
        "com.google.android.gms.measurement",
        "com.google.android.gms.ads",
        "com.google.android.gms.analytics",
        "com.facebook.appevents",
        "com.facebook.ads",
        "com.appsflyer",
        "com.adjust.sdk",
        "io.branch",
        "com.mixpanel",
        "com.amplitude",
        "com.flurry",
        "com.onesignal",
        "com.braze",
        "com.appboy",
        "com.clevertap",
        "com.moengage",
        "com.bugsnag",
        "io.sentry",
        "com.crashlytics",
        "com.unity3d.ads",
        "com.applovin",
        "com.ironsource",
        "com.vungle",
        "com.chartboost",
        "com.inmobi",
        "com.bytedance.sdk",
        "com.pangle",
        "com.yandex.metrica",
        "com.huawei.hms.analytics",
        "com.segment.analytics",
        "com.kochava",
        "com.singular.sdk",
        "com.urbanairship",
        "com.leanplum",
        "com.localytics",
        "com.swrve",
        "com.datadog",
        "com.newrelic",
        "com.instabug",
        "com.embrace",
        "com.tapjoy",
        "com.startapp",
        "com.mbridge",
    )

    /** Parses `am get-standby-bucket` stdout (numeric code or bucket name). */
    fun parseStandbyBucket(raw: String): AppStandbyBucket? {
        val token = raw.trim().lowercase(Locale.ROOT)
        if (token.isEmpty()) return null
        token.toIntOrNull()?.let { code ->
            return when {
                code <= 10 -> AppStandbyBucket.Active
                code <= 20 -> AppStandbyBucket.WorkingSet
                code <= 30 -> AppStandbyBucket.Frequent
                code <= 40 -> AppStandbyBucket.Rare
                else -> AppStandbyBucket.Restricted
            }
        }
        return when {
            "working" in token -> AppStandbyBucket.WorkingSet
            "frequent" in token -> AppStandbyBucket.Frequent
            "rare" in token -> AppStandbyBucket.Rare
            "restricted" in token -> AppStandbyBucket.Restricted
            "active" in token -> AppStandbyBucket.Active
            else -> null
        }
    }

    suspend fun getStandbyBucket(
        packageName: String,
        userId: Int = Process.myUid() / 100000,
    ): AppStandbyBucket? = withContext(Dispatchers.IO) {
        if (!SAFE_PACKAGE.matches(packageName)) return@withContext null
        val res = TelosShellEngine.execResult(
            "am get-standby-bucket --user $userId $packageName",
            timeoutMs = 5_000L,
        )
        if (!res.isSuccess) return@withContext null
        parseStandbyBucket(res.stdout)
    }

    suspend fun setStandbyBucket(
        packageName: String,
        bucket: AppStandbyBucket,
        userId: Int = Process.myUid() / 100000,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_PACKAGE.matches(packageName)) return@withContext false
        TelosShellEngine.execResult(
            "am set-standby-bucket --user $userId $packageName ${bucket.cliName}",
            timeoutMs = 5_000L,
        ).isSuccess
    }

    /** Enables or disables a single flattened component (`pkg/cls`) via `pm`. */
    suspend fun setComponentEnabled(
        componentFlatName: String,
        enable: Boolean,
        userId: Int = Process.myUid() / 100000,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_COMPONENT.matches(componentFlatName)) return@withContext false
        val verb = if (enable) "enable" else "disable"
        TelosShellEngine.execResult(
            "pm $verb --user $userId $componentFlatName",
            timeoutMs = 5_000L,
        ).isSuccess
    }

    /** Pure check whether [className] belongs to a known tracker/ad/analytics SDK. */
    fun isTrackerComponent(className: String, detectedTrackers: List<String> = emptyList()): Boolean {
        val lower = className.lowercase(Locale.ROOT)
        if (TRACKER_PREFIXES.any { lower.startsWith(it) || lower.contains(".$it") }) return true
        for (tracker in detectedTrackers) {
            val cleaned = tracker.trim().lowercase(Locale.ROOT)
            if (cleaned.length >= 4 && cleaned.all { it.isLetterOrDigit() || it == '.' || it == '_' }) {
                if (lower.contains(cleaned)) return true
            }
        }
        return false
    }

    /** Returns broadcast receiver class names registered for boot/package-replace autostart intents. */
    fun findAutostartReceivers(context: Context, packageName: String): Set<String> {
        val pm = context.packageManager
        val actions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val out = LinkedHashSet<String>()
        for (action in actions) {
            val intent = Intent(action).setPackage(packageName)
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryBroadcastReceivers(intent, flags)
                }
            }.getOrDefault(emptyList())
            resolved.forEach { ri ->
                ri.activityInfo?.name?.let { out.add(it) }
            }
        }
        return out
    }

    /** Classifies the installing package into a user-friendly [InstallerProvenance]. */
    fun classifyInstaller(installerPackage: String?, isSystem: Boolean, selfPackage: String): InstallerProvenance {
        val pkg = installerPackage?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            pkg == "com.android.vending" -> InstallerProvenance.PlayStore
            pkg == "org.fdroid.fdroid" || pkg == "org.fdroid.basic" || pkg == "com.machiav3lli.fdroid" || pkg == "com.looker.droidify" -> InstallerProvenance.FDroid
            pkg == selfPackage.lowercase(Locale.ROOT) -> InstallerProvenance.TelosStore
            pkg == "com.aurora.store" -> InstallerProvenance.AuroraStore
            pkg == "dev.imranr.obtainium" || pkg == "dev.imranr.obtainium.fdroid" -> InstallerProvenance.Obtainium
            pkg.isEmpty() && isSystem -> InstallerProvenance.System
            else -> InstallerProvenance.Sideloaded
        }
    }

    fun detectInstallerProvenance(context: Context, packageName: String, isSystem: Boolean): InstallerProvenance {
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(packageName)
            }
        }.getOrNull()
        return classifyInstaller(installer, isSystem, context.packageName)
    }

    /** Extracts a compact native ABI label (e.g. `arm64-v8a`, `armeabi-v7a`, `noarch`) from [appInfo]. */
    fun detectAbiLabel(appInfo: ApplicationInfo): String {
        val libDir = appInfo.nativeLibraryDir.orEmpty().lowercase(Locale.ROOT)
        return when {
            libDir.endsWith("/arm64") || "arm64" in libDir -> "arm64-v8a"
            libDir.endsWith("/arm") || "armeabi" in libDir -> "armeabi-v7a"
            "x86_64" in libDir -> "x86_64"
            "x86" in libDir -> "x86"
            else -> "noarch"
        }
    }

    fun suggestedApkFileName(label: String, packageName: String, hasSplits: Boolean): String {
        val slug = label.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { packageName.replace('.', '_') }
            .take(40)
        return if (hasSplits) "$slug.apks" else "$slug.apk"
    }

    fun hasSplitApks(context: Context, packageName: String): Boolean {
        val info = runCatching { context.packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
            ?: return false
        return !info.splitSourceDirs.isNullOrEmpty()
    }

    /**
     * Exports [packageName] to [out]: writes a single `.apk` when monolithic, or a `.apks` ZIP
     * containing `base.apk` + every split APK when split.
     */
    suspend fun exportAppApks(
        context: Context,
        packageName: String,
        out: OutputStream,
    ): ApkExportResult = withContext(Dispatchers.IO) {
        val info = runCatching { context.packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
            ?: return@withContext ApkExportResult(ok = false)
        val baseFile = info.sourceDir?.let(::File)?.takeIf { it.exists() && it.canRead() }
            ?: return@withContext ApkExportResult(ok = false)
        val splitFiles = info.splitSourceDirs.orEmpty()
            .map(::File)
            .filter { it.exists() && it.canRead() }

        return@withContext runCatching {
            if (splitFiles.isEmpty()) {
                var bytes = 0L
                FileInputStream(baseFile).use { input ->
                    bytes = input.copyTo(out)
                }
                ApkExportResult(ok = true, fileCount = 1, totalBytes = bytes, isSplitArchive = false)
            } else {
                var bytes = 0L
                ZipOutputStream(out).use { zos ->
                    val all = listOf(baseFile to "base.apk") + splitFiles.map { it to it.name }
                    for ((file, entryName) in all) {
                        zos.putNextEntry(ZipEntry(entryName))
                        FileInputStream(file).use { input ->
                            bytes += input.copyTo(zos)
                        }
                        zos.closeEntry()
                    }
                }
                ApkExportResult(ok = true, fileCount = 1 + splitFiles.size, totalBytes = bytes, isSplitArchive = true)
            }
        }.getOrDefault(ApkExportResult(ok = false))
    }

    /** Exports multiple packages into a single ZIP bundle (`<pkg>/base.apk`, `<pkg>/split_*.apk`). */
    suspend fun exportBatchApks(
        context: Context,
        packages: List<String>,
        out: OutputStream,
    ): Int = withContext(Dispatchers.IO) {
        var exportedApps = 0
        runCatching {
            ZipOutputStream(out).use { zos ->
                for (pkg in packages.distinct()) {
                    val info = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
                    val base = info.sourceDir?.let(::File)?.takeIf { it.exists() && it.canRead() } ?: continue
                    val splits = info.splitSourceDirs.orEmpty().map(::File).filter { it.exists() && it.canRead() }
                    val files = listOf(base to "$pkg/base.apk") + splits.map { it to "$pkg/${it.name}" }
                    for ((file, entryName) in files) {
                        zos.putNextEntry(ZipEntry(entryName))
                        FileInputStream(file).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    exportedApps++
                }
            }
        }
        exportedApps
    }

    /** Parses `cmd appops query-op --user <uid> <OP> allow` output (one package per line). */
    fun parseQueryOpPackages(stdout: String): Set<String> = stdout
        .lineSequence()
        .map { it.trim() }
        .filter { SAFE_PACKAGE.matches(it) }
        .toCollection(LinkedHashSet())

    /**
     * Fast Privacy Audit query: returns installed packages currently granted `allow` or `foreground`
     * for [op] via `cmd appops query-op` (one shell call per mode instead of N per-app calls).
     */
    suspend fun queryAllowedPackagesForOp(
        context: Context,
        op: String,
        userId: Int = Process.myUid() / 100000,
    ): List<PrivacyAuditEntry>? = withContext(Dispatchers.IO) {
        if (op !in AppHardeningPresets.AUDIT_APP_OPS) return@withContext null
        val allowRes = TelosShellEngine.execResult(
            "cmd appops query-op --user $userId $op allow",
            timeoutMs = 8_000L,
        )
        if (!allowRes.isSuccess) return@withContext null
        val fgRes = TelosShellEngine.execResult(
            "cmd appops query-op --user $userId $op foreground",
            timeoutMs = 6_000L,
        )
        val allowPkgs = parseQueryOpPackages(allowRes.stdout)
        val fgPkgs = if (fgRes.isSuccess) parseQueryOpPackages(fgRes.stdout) else emptySet()
        val pm = context.packageManager
        val combined = LinkedHashMap<String, String>()
        allowPkgs.forEach { combined[it] = "allow" }
        fgPkgs.forEach { combined.putIfAbsent(it, "foreground") }

        combined.entries.mapNotNull { (pkg, mode) ->
            if (pkg == context.packageName) return@mapNotNull null
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg)
            PrivacyAuditEntry(
                packageName = pkg,
                label = label,
                isSystem = isSystem,
                mode = mode,
            )
        }.sortedWith(compareBy<PrivacyAuditEntry> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
    }

    /**
     * Uninstalls [packageName] for [userId] via Shizuku/Root (`pm uninstall --user`), falling back
     * to Android's standard `ACTION_DELETE` dialog for user apps when no privileged shell is active.
     */
    suspend fun uninstallPackage(
        context: Context,
        packageName: String,
        userId: Int = Process.myUid() / 100000,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!SAFE_PACKAGE.matches(packageName) || userId < 0) return@withContext false
        val privileged = TelosShellEngine.execResult(
            "pm uninstall --user $userId $packageName",
            timeoutMs = 15_000L,
        )
        if (privileged.isSuccess && privileged.stdout.contains("Success", ignoreCase = true)) {
            return@withContext true
        }
        withContext(kotlinx.coroutines.Dispatchers.Main) {
            runCatching {
                val intent = android.content.Intent(
                    android.content.Intent.ACTION_DELETE,
                    android.net.Uri.parse("package:$packageName"),
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
