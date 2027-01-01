package de.mm20.launcher2.data.store.security

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class ApkSecurityReport(
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val sha256: String,
    val permissions: List<String>,
    val dangerousPermissions: List<String>,
    val riskLevel: RiskLevel,
    val warnings: List<String>,
) {
    enum class RiskLevel {
        CLEAN,
        LOW,
        MODERATE,
        HIGH,
    }
}

/** Read-only evidence for a specific local APK file. Null means unavailable, never clean. */
data class ApkFileInspection(
    val sha256: String?,
    val manifest: ApkSecurityReport?,
    val currentSignerSha256: List<String>,
    val signerComparison: ApkSignerComparison,
)

object ApkSecurityScanner {

    /**
     * Inspect actual local bytes. Android may reject archive parsing for individual split
     * APKs; the file hash is still useful, but unavailable metadata stays explicitly unknown.
     */
    suspend fun inspectApk(context: Context, apkFile: File): ApkFileInspection = withContext(Dispatchers.IO) {
        val coroutine = currentCoroutineContext()
        val pm = context.packageManager
        val path = apkFile.path
        val hash = sha256File(apkFile) { coroutine.ensureActive() }
        val manifest = runCatching {
            pm.getPackageArchiveInfo(path, PackageManager.GET_PERMISSIONS)
        }.getOrNull()?.let { report(it, hash.orEmpty()) }
        coroutine.ensureActive()

        val flags = signingFlags()
        val archiveInfo = runCatching { pm.getPackageArchiveInfo(path, flags) }.getOrNull()
        val archive = archiveInfo?.let(::signerIdentity)
        // Missing or invisible packages are not proof that this is a fresh install.
        var installedNotVisible = false
        val installed = archiveInfo?.packageName?.let { name ->
            try {
                signerIdentity(pm.getPackageInfo(name, flags))
            } catch (_: PackageManager.NameNotFoundException) {
                installedNotVisible = true
                null
            } catch (_: SecurityException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        }
        coroutine.ensureActive()
        ApkFileInspection(
            sha256 = hash,
            manifest = manifest,
            currentSignerSha256 = archive?.current?.sorted().orEmpty(),
            signerComparison = compareApkSigners(archive, installed, installedNotVisible),
        )
    }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun signerIdentity(info: PackageInfo): ApkSignerIdentity? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return@runCatching null
            val multiple = signing.hasMultipleSigners()
            val current = signing.apkContentsSigners.orEmpty().map { sha256Hex(it.toByteArray()) }.toSet()
            val history = if (multiple) emptySet()
            else signing.signingCertificateHistory.orEmpty().map { sha256Hex(it.toByteArray()) }.toSet()
            ApkSignerIdentity(current, history, multiple).takeIf { it.current.isNotEmpty() }
        } else {
            val current = info.signatures.orEmpty().map { sha256Hex(it.toByteArray()) }.toSet()
            ApkSignerIdentity(current, emptySet(), current.size > 1).takeIf { it.current.isNotEmpty() }
        }
    }.getOrNull()

    private val DANGEROUS_PERMISSIONS = setOf(
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_PHONE_STATE",
        "android.permission.CALL_PHONE",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.GET_TASKS",
    )

    fun scanApk(context: Context, apkFile: File): ApkSecurityReport? {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES
        val info = pm.getPackageArchiveInfo(apkFile.path, flags) ?: return null

        return report(info, sha256File(apkFile).orEmpty())
    }

    private fun report(info: PackageInfo, sha256: String): ApkSecurityReport {
        val packageName = info.packageName ?: "unknown.package"
        val versionName = info.versionName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

        val requestedPermissions = info.requestedPermissions?.toList().orEmpty().distinct().sorted()
        val dangerous = requestedPermissions.filter { it in DANGEROUS_PERMISSIONS }

        val warnings = mutableListOf<String>()
        if (dangerous.contains("android.permission.BIND_DEVICE_ADMIN")) {
            warnings.add("Requests Device Administrator privileges")
        }
        if (dangerous.contains("android.permission.SYSTEM_ALERT_WINDOW")) {
            warnings.add("Can draw over other apps (Overlay permission)")
        }
        if (dangerous.contains("android.permission.RECORD_AUDIO") || dangerous.contains("android.permission.CAMERA")) {
            warnings.add("Requests access to Microphone and/or Camera")
        }
        if (dangerous.contains("android.permission.ACCESS_FINE_LOCATION")) {
            warnings.add("Requests precise location access")
        }

        val riskLevel = when {
            dangerous.size > 8 || warnings.size >= 3 -> ApkSecurityReport.RiskLevel.HIGH
            dangerous.size > 4 -> ApkSecurityReport.RiskLevel.MODERATE
            dangerous.isNotEmpty() -> ApkSecurityReport.RiskLevel.LOW
            else -> ApkSecurityReport.RiskLevel.CLEAN
        }

        return ApkSecurityReport(
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            sha256 = sha256,
            permissions = requestedPermissions,
            dangerousPermissions = dangerous,
            riskLevel = riskLevel,
            warnings = warnings,
        )
    }

    fun verifyInstalledSignatureMatch(context: Context, apkFile: File): Boolean {
        val pm = context.packageManager
        val flags = if (android.os.Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.path, flags) ?: return true
        val packageName = archiveInfo.packageName ?: return true

        val installedInfo = runCatching {
            pm.getPackageInfo(packageName, flags)
        }.getOrNull() ?: return true // Clean install, app not present yet

        val archiveSigs = getSignatures(archiveInfo)
        val installedSigs = getSignatures(installedInfo)

        if (archiveSigs.isEmpty() || installedSigs.isEmpty()) return true
        return archiveSigs.intersect(installedSigs).isNotEmpty()
    }

    @Suppress("DEPRECATION")
    private fun getSignatures(info: android.content.pm.PackageInfo): Set<String> {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                val sigs = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                return sigs?.map { it.toCharsString() }?.toSet().orEmpty()
            }
        }
        return info.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
    }
}
