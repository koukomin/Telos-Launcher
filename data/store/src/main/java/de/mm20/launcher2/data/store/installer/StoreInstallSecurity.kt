package de.mm20.launcher2.data.store.installer

import android.content.Context
import de.mm20.launcher2.data.store.security.ApkSecurityReport
import de.mm20.launcher2.data.store.security.ApkSecurityScanner
import java.io.File

/** APK scan, signature match, and pre-update backup. Freeze leases stay on [TelosPackageInstaller]. */
internal object StoreInstallSecurity {
    fun scanAndLog(context: Context, apk: File, packageName: String) {
        StoreTerminalLogs.log("SECURITY", "Scanning APK $packageName...")
        val securityReport = ApkSecurityScanner.scanApk(context, apk)
        if (securityReport != null) {
            val result = if (securityReport.riskLevel == ApkSecurityReport.RiskLevel.CLEAN) {
                "no listed permission flags"
            } else securityReport.riskLevel.name
            StoreTerminalLogs.log("SECURITY", "Permission heuristic: $result (not a safety verdict)")
        } else {
            StoreTerminalLogs.log("SECURITY", "APK permission metadata unavailable")
        }
    }

    fun signatureMatchesInstalled(context: Context, apk: File, packageName: String, requireInstalled: Boolean = false): Boolean {
        StoreTerminalLogs.log("SIGNATURE", "Verifying certificate signature match for $packageName...")
        val signatureMatch = ApkSecurityScanner.verifyInstalledSignatureMatch(context, apk, requireInstalled)
        if (!signatureMatch) {
            StoreTerminalLogs.log("ERROR", "Signer continuity unavailable or incompatible for $packageName. Install blocked.")
        }
        return signatureMatch
    }

    fun backupInstalledApk(context: Context, packageName: String) {
        runCatching {
            val pm = context.packageManager
            val flags = android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS or
                android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES
            val info = pm.getApplicationInfo(packageName, flags)
            val installedApk = File(info.sourceDir)
            if (installedApk.exists()) {
                val backupDir = File(context.cacheDir, "apk-backups").apply { mkdirs() }
                val backupFile = File(backupDir, "$packageName-backup.apk")
                installedApk.copyTo(backupFile, overwrite = true)
                StoreTerminalLogs.log("BACKUP", "Created pre-update rollback backup for $packageName")
            }
        }
    }
}
