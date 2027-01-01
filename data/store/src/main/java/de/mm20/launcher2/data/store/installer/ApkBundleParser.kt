package de.mm20.launcher2.data.store.installer

import android.content.Context
import de.mm20.launcher2.i18n.R
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

enum class BundleFormat(val label: String) {
    APK("APK"),
    APKS("APKS"),
    APKM("APKM"),
    XAPK("XAPK"),
    ZIP("ZIP"),
}

enum class SplitKind {
    Base,
    Abi,
    Dpi,
    Locale,
    Feature,
    Unknown,
}

data class SplitApkEntry(
    val file: File,
    val entryName: String,
    val splitName: String?,
    val kind: SplitKind,
    val qualifier: String?,
    val sizeBytes: Long,
    val compatible: Boolean,
    val recommended: Boolean,
)

data class ObbEntry(
    val file: File,
    val relativePath: String,
    val sizeBytes: Long,
)

data class ParsedApkBundle(
    val format: BundleFormat,
    val displayFileName: String,
    val workDir: File,
    val packageName: String,
    val appLabel: String,
    val versionName: String?,
    val versionCode: Long,
    val minSdk: Int?,
    val splits: List<SplitApkEntry>,
    val obbFiles: List<ObbEntry>,
    val totalSizeBytes: Long,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
) {
    val baseApk: SplitApkEntry? get() = splits.firstOrNull { it.kind == SplitKind.Base } ?: splits.firstOrNull()
    val isUpgrade: Boolean get() = installedVersionCode != null && versionCode > installedVersionCode
    val isDowngrade: Boolean get() = installedVersionCode != null && versionCode < installedVersionCode
    val isReinstall: Boolean get() = installedVersionCode != null && versionCode == installedVersionCode
}

sealed interface BundleParseResult {
    data class Success(val bundle: ParsedApkBundle) : BundleParseResult
    data class EncryptedApkm(val fileName: String) : BundleParseResult
    data class Invalid(val reason: String) : BundleParseResult
}

object ApkBundleParser {

    private val ABI_TOKENS = setOf(
        "arm64_v8a", "arm64-v8a",
        "armeabi_v7a", "armeabi-v7a",
        "armeabi", "x86_64", "x86", "mips", "mips64", "riscv64",
    )

    private val DPI_TOKENS = setOf(
        "ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi", "nodpi", "anydpi",
    )

    private val LOCALE_REGEX = Regex("^[a-z]{2}(?:_[a-z]{2}|_r[a-z]{2})?$")

    fun detectBundleFormat(fileName: String, entryNames: Collection<String> = emptyList()): BundleFormat {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".apkm") -> BundleFormat.APKM
            lower.endsWith(".xapk") -> BundleFormat.XAPK
            lower.endsWith(".apks") -> BundleFormat.APKS
            lower.endsWith(".apk") -> BundleFormat.APK
            entryNames.any { it.equals("info.json", ignoreCase = true) } -> BundleFormat.APKM
            entryNames.any { it.equals("manifest.json", ignoreCase = true) } -> BundleFormat.XAPK
            entryNames.any { it.lowercase(Locale.ROOT).endsWith(".apk") } -> BundleFormat.APKS
            else -> BundleFormat.ZIP
        }
    }

    fun classifySplit(entryName: String, splitName: String? = null): Pair<SplitKind, String?> {
        val base = entryName.substringAfterLast('/').lowercase(Locale.ROOT)
        val rawName = (splitName?.takeIf { it.isNotBlank() } ?: base.removeSuffix(".apk")).lowercase(Locale.ROOT)

        if (base == "base.apk" || base == "base-master.apk" || (splitName != null && splitName.isBlank())) {
            return SplitKind.Base to null
        }

        val configToken = when {
            rawName.contains("config.") -> rawName.substringAfterLast("config.")
            rawName.startsWith("split_") -> rawName.removePrefix("split_")
            rawName.startsWith("base-") -> rawName.removePrefix("base-")
            else -> rawName
        }

        if (configToken in ABI_TOKENS) {
            return SplitKind.Abi to configToken.replace('_', '-')
        }
        if (configToken in DPI_TOKENS) {
            return SplitKind.Dpi to configToken
        }
        if (LOCALE_REGEX.matches(configToken)) {
            return SplitKind.Locale to configToken.substringBefore('_')
        }
        if (rawName.startsWith("split_") || rawName.contains("feature") || splitName != null) {
            return SplitKind.Feature to rawName
        }
        return SplitKind.Unknown to rawName
    }

    fun densityToDpiBucket(densityDpi: Int): String = when {
        densityDpi <= 120 -> "ldpi"
        densityDpi <= 160 -> "mdpi"
        densityDpi <= 213 -> "tvdpi"
        densityDpi <= 240 -> "hdpi"
        densityDpi <= 320 -> "xhdpi"
        densityDpi <= 480 -> "xxhdpi"
        else -> "xxxhdpi"
    }

    fun isSplitCompatible(
        kind: SplitKind,
        qualifier: String?,
        supportedAbis: List<String>,
        deviceDpiBucket: String,
        deviceLocales: Set<String>,
    ): Boolean = when (kind) {
        SplitKind.Base, SplitKind.Feature, SplitKind.Unknown -> true
        SplitKind.Abi -> {
            val q = qualifier?.replace('_', '-')?.lowercase(Locale.ROOT) ?: return true
            supportedAbis.any { it.lowercase(Locale.ROOT) == q }
        }
        SplitKind.Dpi -> {
            val q = qualifier?.lowercase(Locale.ROOT) ?: return true
            q == deviceDpiBucket || q == "nodpi" || q == "anydpi"
        }
        SplitKind.Locale -> {
            val q = qualifier?.lowercase(Locale.ROOT) ?: return true
            q in deviceLocales || q == "en"
        }
    }

    fun selectCompatibleSplits(
        splits: List<SplitApkEntry>,
        supportedAbis: List<String>,
        deviceDpiBucket: String,
        deviceLocales: Set<String>,
    ): Set<String> {
        val selected = mutableSetOf<String>()
        // Always include Base & Feature splits
        splits.filter { it.kind == SplitKind.Base || it.kind == SplitKind.Feature || it.kind == SplitKind.Unknown }
            .forEach { selected.add(it.entryName) }

        // Best matching ABI (prefer highest-priority ABI in supportedAbis)
        val abiSplits = splits.filter { it.kind == SplitKind.Abi }
        if (abiSplits.isNotEmpty()) {
            val bestAbi = supportedAbis.firstNotNullOfOrNull { abi ->
                abiSplits.firstOrNull { it.qualifier.equals(abi, ignoreCase = true) }
            } ?: abiSplits.firstOrNull()
            bestAbi?.let { selected.add(it.entryName) }
        }

        // Best matching DPI
        val dpiSplits = splits.filter { it.kind == SplitKind.Dpi }
        if (dpiSplits.isNotEmpty()) {
            val exactDpi = dpiSplits.firstOrNull { it.qualifier.equals(deviceDpiBucket, ignoreCase = true) }
                ?: dpiSplits.firstOrNull { it.qualifier == "nodpi" || it.qualifier == "anydpi" }
                ?: dpiSplits.firstOrNull()
            exactDpi?.let { selected.add(it.entryName) }
        }

        // Matching device locales
        val localeSplits = splits.filter { it.kind == SplitKind.Locale }
        val matchingLocales = localeSplits.filter { it.qualifier?.lowercase(Locale.ROOT) in deviceLocales }
        if (matchingLocales.isNotEmpty()) {
            matchingLocales.forEach { selected.add(it.entryName) }
        } else {
            localeSplits.firstOrNull { it.qualifier == "en" }?.let { selected.add(it.entryName) }
        }

        return selected
    }

    fun parseBundleMetadataJson(jsonText: String): BundleMeta? = runCatching {
        val obj = JSONObject(jsonText)
        BundleMeta(
            packageName = obj.optString("pname").ifBlank { obj.optString("package_name") }.ifBlank { null },
            appLabel = obj.optString("app_name").ifBlank { obj.optString("name") }.ifBlank { null },
            versionName = obj.optString("release_version").ifBlank { obj.optString("version_name") }.ifBlank { null },
            versionCode = obj.optLong("versioncode", obj.optLong("version_code", -1L)).takeIf { it > 0L },
            minSdk = obj.optInt("min_api", obj.optInt("min_sdk_version", -1)).takeIf { it > 0 },
        )
    }.getOrNull()

    data class BundleMeta(
        val packageName: String?,
        val appLabel: String?,
        val versionName: String?,
        val versionCode: Long?,
        val minSdk: Int?,
    )

    suspend fun parseUri(context: Context, uri: Uri): BundleParseResult {
        // Keep ownership across the dispatcher boundary even on prompt cancellation.
        val workDir = File(context.cacheDir, "apk-bundles/bundle_" + UUID.randomUUID())
        var delivered = false
        StoreApkCleanup.markBundleActive(workDir)
        try {
            val result = try {
                parseUriInWorkDir(context, uri, workDir)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: BundleArchiveException) {
                BundleParseResult.Invalid(context.getString(when (error.failure) {
                    BundleArchiveFailure.Limit -> R.string.store_apk_bundle_limit
                    BundleArchiveFailure.Unsafe -> R.string.store_apk_bundle_unsafe
                    BundleArchiveFailure.Invalid, BundleArchiveFailure.Encrypted -> R.string.store_apk_bundle_invalid
                }))
            } catch (_: Exception) {
                BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_invalid))
            }
            delivered = result is BundleParseResult.Success
            return result
        } finally {
            if (!delivered) withContext(NonCancellable + Dispatchers.IO) { StoreApkCleanup.releaseBundle(workDir, retain = false) }
        }
    }

    private data class ExtractedSplit(val entry: SplitApkEntry, val info: PackageInfo?)

    @Suppress("DEPRECATION")
    private fun archiveFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun currentSignerSet(info: PackageInfo): Set<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            info.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()
        else info.signatures.orEmpty().map { it.toCharsString() }.toSet()

    @Suppress("DEPRECATION")
    private fun actualVersionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    private suspend fun parseUriInWorkDir(
        context: Context,
        uri: Uri,
        workDir: File,
    ): BundleParseResult = withContext(Dispatchers.IO) {
        StoreApkCleanup.sweepBundles(context)
        val coroutine = currentCoroutineContext()
        val checkCancelled = { coroutine.ensureActive() }
        val displayName = resolveDisplayName(context, uri) ?: "package.apk"
        if (!workDir.mkdirs()) return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_invalid))
        // Never use the provider's display name as a filesystem path.
        val sourceFile = File(workDir, "source.apk")
        val lowerName = displayName.lowercase(Locale.ROOT)
        val sourceLimit = if (lowerName.endsWith(".apk")) SAFE_BUNDLE_LIMITS.maxFileBytes else SAFE_BUNDLE_LIMITS.maxSourceBytes
        context.contentResolver.openInputStream(uri)?.use { input ->
            java.nio.file.Files.newOutputStream(sourceFile.toPath(), java.nio.file.StandardOpenOption.CREATE_NEW,
                java.nio.file.StandardOpenOption.WRITE).use { output ->
                copyBundleBytes(input, output, sourceLimit, checkCancelled)
            }
        } ?: return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_invalid))
        if (sourceFile.length() == 0L)
            return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_invalid))
        if (lowerName.endsWith(".apk")) return@withContext parseSingleApk(context, sourceFile, displayName, workDir)

        val archive = try {
            BoundedBundleArchive.open(sourceFile, checkCancelled = checkCancelled)
        } catch (error: BundleArchiveException) {
            if (error.failure == BundleArchiveFailure.Encrypted && lowerName.endsWith(".apkm"))
                return@withContext BundleParseResult.EncryptedApkm(displayName)
            throw error
        }

        archive.use { zip ->
            val entries = zip.entries
            val entryNames = entries.map { it.name }
            val format = detectBundleFormat(displayName, entryNames)
            val nestedApks = entries.filter { !it.isDirectory && it.name.lowercase(Locale.ROOT).endsWith(".apk") }
            if (nestedApks.size > 512) throw BundleArchiveException(BundleArchiveFailure.Limit)
            if (nestedApks.isEmpty()) {
                if (entryNames.any { it == "AndroidManifest.xml" } && sourceFile.length() <= SAFE_BUNDLE_LIMITS.maxFileBytes)
                    return@withContext parseSingleApk(context, sourceFile, displayName, workDir)
                throw BundleArchiveException(BundleArchiveFailure.Invalid)
            }

            // Metadata can never substitute for the APK's actual package/version/signers.
            // Bound it even when the file is a small compressed ZIP entry.
            val metadata = entries.firstOrNull { !it.isDirectory && it.name in setOf("info.json", "manifest.json") }
                ?.let { parseBundleMetadataJson(zip.metadata(it, checkCancelled)) }
            val extractDir = File(workDir, "extracted")
            if (!extractDir.mkdir()) throw BundleArchiveException(BundleArchiveFailure.Invalid)
            val supportedAbis = Build.SUPPORTED_ABIS.toList()
            val deviceDpi = densityToDpiBucket(context.resources.displayMetrics.densityDpi)
            val deviceLocales = buildSet {
                add(Locale.getDefault().language.lowercase(Locale.ROOT))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val list = context.resources.configuration.locales
                    for (i in 0 until list.size()) add(list[i].language.lowercase(Locale.ROOT))
                }
            }

            val extracted = nestedApks.mapIndexed { index, entry ->
                checkCancelled()
                val outFile = zip.extract(entry, extractDir, "split_" + index + ".apk", checkCancelled)
                val info = runCatching { context.packageManager.getPackageArchiveInfo(outFile.path, archiveFlags()) }.getOrNull()
                val splitName = info?.splitNames?.firstOrNull()
                val (kind, qualifier) = classifySplit(entry.name, splitName)
                ExtractedSplit(
                    SplitApkEntry(outFile, entry.name, splitName, kind, qualifier, outFile.length(),
                        isSplitCompatible(kind, qualifier, supportedAbis, deviceDpi, deviceLocales), false),
                    info,
                )
            }

            val namedBases = extracted.filter { it.entry.kind == SplitKind.Base }
            val actualPackageNamedBases = extracted.filter {
                it.info != null && it.entry.splitName == null &&
                    it.entry.entryName.substringAfterLast('/') == it.info.packageName + ".apk"
            }
            val unknownBases = extracted.filter {
                it.info != null && it.entry.kind == SplitKind.Unknown && it.entry.splitName == null
            }
            val base = when {
                namedBases.size == 1 -> namedBases.single()
                namedBases.size > 1 -> null
                extracted.size == 1 -> extracted.single()
                actualPackageNamedBases.size == 1 -> actualPackageNamedBases.single()
                unknownBases.size == 1 -> unknownBases.single()
                else -> null
            } ?: return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_split_mismatch))
            val pkgInfo = base.info
                ?: return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_split_mismatch))
            val packageName = pkgInfo.packageName
            if (!safeBundlePackageName(packageName) || (metadata?.packageName != null && metadata.packageName != packageName))
                return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_split_mismatch))
            val versionCode = actualVersionCode(pkgInfo)
            val signers = currentSignerSet(pkgInfo)
            if (signers.isEmpty())
                return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_split_mismatch))

            // Android may not expose package metadata/signers for stand-alone split APKs.
            // The inspection UI already marks such files unavailable/unverifiable; Android
            // still verifies every selected APK on install. Reject any observed mismatch.
            val baseIdentity = BundleApkIdentity(packageName, versionCode, signers)
            for (split in extracted) {
                checkCancelled()
                val identity = split.info?.let { BundleApkIdentity(it.packageName, actualVersionCode(it), currentSignerSet(it)) }
                if (compareBundleSplit(baseIdentity, identity) == BundleSplitEvidence.Mismatch)
                    return@withContext BundleParseResult.Invalid(context.getString(R.string.store_apk_bundle_split_mismatch))
            }

            val obbFiles = mutableListOf<ObbEntry>()
            val obbNames = mutableSetOf<String>()
            val obbTypes = mutableSetOf<String>()
            for ((index, entry) in entries.filter { !it.isDirectory && it.name.lowercase(Locale.ROOT).endsWith(".obb") }.withIndex()) {
                checkCancelled()
                val name = safeObbName(entry.name, packageName)
                    ?: throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                if (!obbNames.add(name) || !obbTypes.add(name.substringBefore('.'))) throw BundleArchiveException(BundleArchiveFailure.Unsafe)
                val file = zip.extract(entry, extractDir, "obb_" + index + ".obb", checkCancelled)
                obbFiles.add(ObbEntry(file, entry.name, file.length()))
            }

            val sortedSplits = listOf(base.entry.copy(kind = SplitKind.Base, qualifier = null, compatible = true)) +
                extracted.filterNot { it === base }.map { it.entry }.sortedWith(compareBy<SplitApkEntry> { it.kind.ordinal }.thenBy { it.entryName })
            val recommendedNames = selectCompatibleSplits(sortedSplits, supportedAbis, deviceDpi, deviceLocales)
            val finalSplits = sortedSplits.map { it.copy(recommended = it.entryName in recommendedNames) }
            val appLabel = pkgInfo.applicationInfo?.let { ai ->
                ai.sourceDir = base.entry.file.path
                ai.publicSourceDir = base.entry.file.path
                runCatching { ai.loadLabel(context.packageManager).toString() }.getOrNull()
            } ?: packageName
            val installed = runCatching { context.packageManager.getPackageInfo(packageName, 0) }.getOrNull()
            BundleParseResult.Success(
                ParsedApkBundle(format, displayName, workDir, packageName, appLabel, pkgInfo.versionName, versionCode,
                    pkgInfo.applicationInfo?.minSdkVersion?.takeIf { it > 0 }, finalSplits, obbFiles,
                    finalSplits.sumOf { it.sizeBytes } + obbFiles.sumOf { it.sizeBytes },
                    installed?.versionName, installed?.let(::actualVersionCode)),
            )
        }
    }

    private fun parseSingleApk(
        context: Context,
        apkFile: File,
        displayName: String,
        workDir: File,
    ): BundleParseResult {
        val pkgInfo = context.packageManager.getPackageArchiveInfo(apkFile.path, 0)
            ?: return BundleParseResult.Invalid("Invalid APK file")
        val packageName = pkgInfo.packageName ?: return BundleParseResult.Invalid("Missing package name")
        val appLabel = pkgInfo.applicationInfo?.let { ai ->
            ai.sourceDir = apkFile.path
            ai.publicSourceDir = apkFile.path
            runCatching { ai.loadLabel(context.packageManager).toString() }.getOrNull()
        } ?: packageName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        }
        val minSdk = pkgInfo.applicationInfo?.minSdkVersion?.takeIf { it > 0 }
        val installed = runCatching { context.packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        val installedCode = installed?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
        }
        val baseSplit = SplitApkEntry(
            file = apkFile,
            entryName = displayName,
            splitName = null,
            kind = SplitKind.Base,
            qualifier = null,
            sizeBytes = apkFile.length(),
            compatible = true,
            recommended = true,
        )
        return BundleParseResult.Success(
            ParsedApkBundle(
                format = BundleFormat.APK,
                displayFileName = displayName,
                workDir = workDir,
                packageName = packageName,
                appLabel = appLabel,
                versionName = pkgInfo.versionName,
                versionCode = versionCode,
                minSdk = minSdk,
                splits = listOf(baseSplit),
                obbFiles = emptyList(),
                totalSizeBytes = apkFile.length(),
                installedVersionName = installed?.versionName,
                installedVersionCode = installedCode,
            ),
        )
    }

    /** Copies only matching expansion files into the requested package's exact OBB directory.
     * Atomic new temporary files avoid following or overwriting untrusted extraction paths. */
    /** Root is an explicit Store installer choice, never an automatic OBB fallback. */
    fun mayUseRootForObb(selectedAtRequest: String, selectedNow: String): Boolean =
        selectedAtRequest == "root" && selectedNow == "root"

    suspend fun installObbFiles(
        context: Context,
        obbFiles: List<ObbEntry>,
        packageName: String,
        allowRoot: Boolean = false,
    ): Int = withContext(Dispatchers.IO) {
        if (obbFiles.isEmpty() || !safeBundlePackageName(packageName)) return@withContext 0
        val coroutine = currentCoroutineContext()
        val checkCancelled = { coroutine.ensureActive() }
        val cacheRoot = File(context.cacheDir, "apk-bundles").canonicalFile
        var copied = 0
        val seen = mutableSetOf<String>()
        for (obb in obbFiles) {
            checkCancelled()
            val name = safeObbName(obb.relativePath, packageName) ?: continue
            if (!seen.add(name)) continue
            val source = runCatching { obb.file.canonicalFile }.getOrNull() ?: continue
            val extracted = source.parentFile ?: continue
            val bundle = extracted.parentFile ?: continue
            if (extracted.name != "extracted" || !bundle.name.startsWith("bundle_") || bundle.parentFile != cacheRoot ||
                !source.isFile || java.nio.file.Files.isSymbolicLink(obb.file.toPath()) ||
                source.length() != obb.sizeBytes || source.length() > SAFE_BUNDLE_LIMITS.maxFileBytes) continue

            val directOk = try {
                copyObbDirect(source, name, packageName, checkCancelled)
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { false }
            if (directOk) {
                copied++
                continue
            }
            checkCancelled()
            if (!allowRoot) continue
            // Use this app user's actual storage root, not root's /sdcard alias (which
            // can refer to a different Android user). Refuse if the same canonical root
            // cannot be confirmed by the privileged shell.
            val storageRoot = runCatching { Environment.getExternalStorageDirectory().canonicalPath }.getOrNull() ?: continue
            // Explicitly selected Root may use the existing scoped-storage fallback. Revalidate each
            // actual directory under the canonical external root in that shell, and use
            // an exclusive temporary file + no-target-directory rename. Fail closed if
            // any platform command or directory validation is unsupported.
            val command = listOf(
                "base=\$(realpath " + shellQuote(storageRoot) + ") || exit 1",
                "[ \"\$base\" = " + shellQuote(storageRoot) + " ] && [ -d \"\$base\" ] || exit 1",
                "for part in Android Android/obb Android/obb/" + packageName + "; do " +
                    "dir=\"\$base/\$part\"; [ ! -L \"\$dir\" ] || exit 1; " +
                    "[ -d \"\$dir\" ] || mkdir -- \"\$dir\" || exit 1; " +
                    "[ \"\$(realpath \"\$dir\")\" = \"\$dir\" ] || exit 1; done",
                "dir=\"\$base/Android/obb/" + packageName + "\"",
                "cd \"\$dir\" || exit 1",
                "[ \"\$(pwd -P)\" = \"\$dir\" ] || exit 1",
                "name=" + shellQuote(name),
                "[ ! -L \"\$name\" ] && [ ! -d \"\$name\" ] || exit 1",
                "tmp=\$(mktemp .telos-obb.XXXXXX) || exit 1",
                "trap 'rm -f -- \"\$tmp\"' EXIT",
                "cp -- " + shellQuote(source.path) + " \"\$tmp\" || exit 1",
                "[ \"\$(wc -c < \"\$tmp\")\" -eq " + obb.sizeBytes + " ] || exit 1",
                "[ ! -L \"\$name\" ] && [ ! -d \"\$name\" ] || exit 1",
                "mv -fT -- \"\$tmp\" \"\$name\"",
            ).joinToString("; ")
            checkCancelled()
            val rootOk = try {
                TelosShellEngine.execRootResult(command, timeoutMs = 30_000L).isSuccess
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { false }
            if (rootOk) copied++
        }
        copied
    }

    private fun copyObbDirect(source: File, name: String, packageName: String, checkCancelled: () -> Unit): Boolean {
        var dir = Environment.getExternalStorageDirectory().canonicalFile
        if (!dir.isDirectory) return false
        for (part in listOf("Android", "obb", packageName)) {
            val child = File(dir, part)
            if (java.nio.file.Files.isSymbolicLink(child.toPath())) return false
            if (!child.isDirectory && !child.mkdir()) return false
            if (child.canonicalFile != child.absoluteFile) return false
            dir = child
        }
        val destination = File(dir, name)
        if (java.nio.file.Files.isSymbolicLink(destination.toPath()) || destination.isDirectory ||
            destination.canonicalFile.parentFile != dir) return false
        val temporary = java.nio.file.Files.createTempFile(dir.toPath(), ".telos-obb-", ".tmp")
        try {
            source.inputStream().use { input ->
                java.nio.file.Files.newOutputStream(temporary).use { output ->
                    if (copyBundleBytes(input, output, SAFE_BUNDLE_LIMITS.maxFileBytes, checkCancelled) != source.length())
                        return false
                }
            }
            checkCancelled()
            if (java.nio.file.Files.isSymbolicLink(destination.toPath()) || destination.isDirectory) return false
            java.nio.file.Files.move(temporary, destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            return true
        } finally { java.nio.file.Files.deleteIfExists(temporary) }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
