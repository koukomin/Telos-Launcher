package de.mm20.launcher2.data.store.installer

import android.content.Context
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
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile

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
        // Keep ownership across the dispatcher boundary: even prompt cancellation while
        // returning a successful parse must not strand the new private cache directory.
        val workDir = File(context.cacheDir, "apk-bundles/bundle_${UUID.randomUUID()}")
        var delivered = false
        StoreApkCleanup.markBundleActive(workDir)
        try {
            val result = parseUriInWorkDir(context, uri, workDir)
            delivered = result is BundleParseResult.Success
            return result
        } finally {
            if (!delivered) withContext(NonCancellable + Dispatchers.IO) { StoreApkCleanup.releaseBundle(workDir, retain = false) }
        }
    }

    private suspend fun parseUriInWorkDir(
        context: Context,
        uri: Uri,
        workDir: File,
    ): BundleParseResult = withContext(Dispatchers.IO) {
        StoreApkCleanup.sweepBundles(context)
        val displayName = resolveDisplayName(context, uri) ?: "package.apk"
        if (!workDir.mkdirs()) return@withContext BundleParseResult.Invalid("Could not create APK cache directory")
        val sourceFile = File(workDir, sanitizeFileName(displayName))
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(sourceFile).use { output -> copyCancellable(input, output) }
            } ?: return@withContext BundleParseResult.Invalid("Could not open file")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            return@withContext BundleParseResult.Invalid("Could not read file: ${e.message}")
        }

        if (sourceFile.length() == 0L) {
            return@withContext BundleParseResult.Invalid("File is empty")
        }

        val lowerName = displayName.lowercase(Locale.ROOT)
        // Check if it's a single APK directly
        if (lowerName.endsWith(".apk")) {
            return@withContext parseSingleApk(context, sourceFile, displayName, workDir)
        }

        // Try opening as ZIP (APKS / APKM / XAPK / ZIP)
        val zip = try {
            ZipFile(sourceFile)
        } catch (e: Exception) {
            // Encrypted APKM files have non-standard header or encrypted entries
            if (lowerName.endsWith(".apkm")) {
                return@withContext BundleParseResult.EncryptedApkm(displayName)
            }
            // Maybe it's actually an APK with a generic filename
            return@withContext parseSingleApk(context, sourceFile, displayName, workDir)
        }

        zip.use { zf ->
            val entries = zf.entries().toList()
            val entryNames = entries.map { it.name }
            val format = detectBundleFormat(displayName, entryNames)

            // If this ZIP is actually a single APK (has AndroidManifest.xml + classes.dex/resources.arsc and no nested .apk)
            val nestedApks = entries.filter { !it.isDirectory && it.name.lowercase(Locale.ROOT).endsWith(".apk") }
            if (nestedApks.isEmpty()) {
                if (entryNames.any { it == "AndroidManifest.xml" }) {
                    return@withContext parseSingleApk(context, sourceFile, displayName, workDir)
                }
                return@withContext BundleParseResult.Invalid("No APK files found in archive")
            }

            var meta: BundleMeta? = null
            val metaEntry = entries.firstOrNull {
                it.name.equals("info.json", ignoreCase = true) || it.name.equals("manifest.json", ignoreCase = true)
            }
            if (metaEntry != null) {
                runCatching {
                    zf.getInputStream(metaEntry).bufferedReader().use { it.readText() }
                }.getOrNull()?.let { meta = parseBundleMetadataJson(it) }
            }

            val extractDir = File(workDir, "extracted").apply { mkdirs() }
            val extractDirCanonical = extractDir.canonicalPath + File.separator
            val supportedAbis = Build.SUPPORTED_ABIS.toList()
            val deviceDpi = densityToDpiBucket(context.resources.displayMetrics.densityDpi)
            val deviceLocales = buildSet {
                add(Locale.getDefault().language.lowercase(Locale.ROOT))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val list = context.resources.configuration.locales
                    for (i in 0 until list.size()) {
                        add(list[i].language.lowercase(Locale.ROOT))
                    }
                }
            }

            val splitEntries = mutableListOf<SplitApkEntry>()
            val obbEntries = mutableListOf<ObbEntry>()
            var basePkgInfo: PackageInfo? = null

            for (entry in entries) {
                currentCoroutineContext().ensureActive()
                if (entry.isDirectory) continue
                val safeRel = entry.name.replace('\\', '/').trimStart('/')
                if (safeRel.contains("..")) continue
                val lowerEntry = safeRel.lowercase(Locale.ROOT)
                when {
                    lowerEntry.endsWith(".apk") -> {
                        val outFile = File(extractDir, sanitizeFileName(safeRel.replace('/', '_')))
                        if (!outFile.canonicalPath.startsWith(extractDirCanonical)) continue
                        try {
                            zf.getInputStream(entry).use { input ->
                                FileOutputStream(outFile).use { output -> copyCancellable(input, output) }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            if (format == BundleFormat.APKM) {
                                return@withContext BundleParseResult.EncryptedApkm(displayName)
                            }
                            return@withContext BundleParseResult.Invalid("Failed to extract ${entry.name}: ${e.message}")
                        }
                        val info = runCatching { context.packageManager.getPackageArchiveInfo(outFile.path, 0) }.getOrNull()
                        val splitName = info?.splitNames?.firstOrNull()
                        val (rawKind, qualifier) = classifySplit(safeRel, splitName)
                        val kind = if (info != null && splitName == null && rawKind != SplitKind.Abi && rawKind != SplitKind.Dpi && rawKind != SplitKind.Locale) {
                            SplitKind.Base
                        } else {
                            rawKind
                        }
                        if (kind == SplitKind.Base && info != null && basePkgInfo == null) {
                            basePkgInfo = info
                        }
                        val compatible = isSplitCompatible(kind, qualifier, supportedAbis, deviceDpi, deviceLocales)
                        splitEntries.add(
                            SplitApkEntry(
                                file = outFile,
                                entryName = safeRel,
                                splitName = splitName,
                                kind = kind,
                                qualifier = qualifier,
                                sizeBytes = outFile.length(),
                                compatible = compatible,
                                recommended = compatible,
                            ),
                        )
                    }
                    lowerEntry.endsWith(".obb") -> {
                        val outFile = File(extractDir, "obb_" + sanitizeFileName(safeRel.substringAfterLast('/')))
                        if (!outFile.canonicalPath.startsWith(extractDirCanonical)) continue
                        runCatching {
                            zf.getInputStream(entry).use { input ->
                                FileOutputStream(outFile).use { output -> copyCancellable(input, output) }
                            }
                            obbEntries.add(ObbEntry(outFile, safeRel, outFile.length()))
                        }.onFailure { if (it is CancellationException) throw it }
                    }
                }
            }

            // Ensure there is a Base split first
            val sortedSplits = splitEntries.sortedWith(
                compareBy<SplitApkEntry> { if (it.kind == SplitKind.Base) 0 else 1 }
                    .thenBy { it.kind.ordinal }
                    .thenBy { it.entryName },
            )
            val recommendedNames = selectCompatibleSplits(sortedSplits, supportedAbis, deviceDpi, deviceLocales)
            val finalSplits = sortedSplits.map { it.copy(recommended = it.entryName in recommendedNames) }

            val baseEntry = finalSplits.firstOrNull() ?: return@withContext BundleParseResult.Invalid("No valid APK found")
            val pkgInfo = basePkgInfo ?: context.packageManager.getPackageArchiveInfo(baseEntry.file.path, 0)
            val packageName = pkgInfo?.packageName ?: meta?.packageName
                ?: return@withContext BundleParseResult.Invalid("Could not determine package name")
            val appLabel = pkgInfo?.applicationInfo?.let { ai ->
                ai.sourceDir = baseEntry.file.path
                ai.publicSourceDir = baseEntry.file.path
                runCatching { ai.loadLabel(context.packageManager).toString() }.getOrNull()
            } ?: meta?.appLabel ?: packageName
            val versionName = pkgInfo?.versionName ?: meta?.versionName
            val versionCode = pkgInfo?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
            } ?: meta?.versionCode ?: 0L
            val minSdk = pkgInfo?.applicationInfo?.minSdkVersion?.takeIf { it > 0 } ?: meta?.minSdk

            val installed = runCatching { context.packageManager.getPackageInfo(packageName, 0) }.getOrNull()
            val installedCode = installed?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
            }

            BundleParseResult.Success(
                ParsedApkBundle(
                    format = format,
                    displayFileName = displayName,
                    workDir = workDir,
                    packageName = packageName,
                    appLabel = appLabel,
                    versionName = versionName,
                    versionCode = versionCode,
                    minSdk = minSdk,
                    splits = finalSplits,
                    obbFiles = obbEntries,
                    totalSizeBytes = finalSplits.sumOf { it.sizeBytes } + obbEntries.sumOf { it.sizeBytes },
                    installedVersionName = installed?.versionName,
                    installedVersionCode = installedCode,
                ),
            )
        }
    }

    private suspend fun copyCancellable(input: InputStream, output: OutputStream) {
        val coroutine = currentCoroutineContext()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            coroutine.ensureActive()
            val read = input.read(buffer)
            if (read == -1) return
            output.write(buffer, 0, read)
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

    /** Copies OBB files into `/sdcard/Android/obb/<packageName>/` (best-effort, with root shell fallback). */
    suspend fun installObbFiles(obbFiles: List<ObbEntry>, packageName: String): Int = withContext(Dispatchers.IO) {
        if (obbFiles.isEmpty()) return@withContext 0
        var copied = 0
        val targetDir = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
        for (obb in obbFiles) {
            val fileName = obb.relativePath.substringAfterLast('/')
            val dest = File(targetDir, fileName)
            val directOk = runCatching {
                targetDir.mkdirs()
                obb.file.inputStream().use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output, 64 * 1024) }
                }
                true
            }.getOrDefault(false)
            if (directOk) {
                copied++
            } else {
                val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
                val safeFile = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "")
                val cmd = "mkdir -p /sdcard/Android/obb/$safePkg && cp '${obb.file.absolutePath}' '/sdcard/Android/obb/$safePkg/$safeFile'"
                if (runCatching { TelosShellEngine.execRootResult(cmd, timeoutMs = 30_000L).isSuccess }.getOrDefault(false)) {
                    copied++
                }
            }
        }
        copied
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120).ifBlank { "entry.apk" }
}
