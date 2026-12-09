package de.mm20.launcher2.backup

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import de.mm20.launcher2.coroutines.TelosDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.coroutines.CoroutineContext

class AutoSnapshotManager(
    private val context: Context,
    private val backupManager: BackupManager,
) {
    companion object {
        private const val TAG = "AutoSnapshotManager"
        private const val PREFS_NAME = "auto_snapshot_prefs"
        private const val PRIMARY_SNAPSHOT = "telos_auto_snapshot.tlbk"
        private const val PREV_SNAPSHOT = "telos_auto_snapshot_prev.tlbk"
        private const val TMP_SNAPSHOT = "telos_auto_snapshot.tmp"

        private const val KEY_ENABLED = "auto_backup_enabled"
        private const val KEY_TREE_URI = "auto_backup_tree_uri"
        private const val KEY_DISABLED = "auto_backup_explicitly_disabled"
        private const val KEY_SETUP_DONE = "auto_backup_setup_completed"
        private const val KEY_RESTORE_EVALUATED = "auto_restore_evaluated"
        private const val KEY_LAST_TIME = "auto_backup_last_time"
        private const val KEY_ENCRYPTED = "auto_backup_has_password"
        private const val KEY_STORED_PASS = "auto_backup_stored_pass"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() as kotlin.coroutines.CoroutineContext)

    val autoBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)

    val setupCompleted: Boolean
        get() = prefs.getBoolean(KEY_SETUP_DONE, false)

    val explicitlyDisabled: Boolean
        get() = prefs.getBoolean(KEY_DISABLED, false)

    val restoreEvaluated: Boolean
        get() = prefs.getBoolean(KEY_RESTORE_EVALUATED, false)

    val lastBackupTime: Long
        get() = prefs.getLong(KEY_LAST_TIME, 0L)

    val treeUri: Uri?
        get() {
            val str = prefs.getString(KEY_TREE_URI, null)
            return if (!str.isNullOrBlank()) Uri.parse(str) else null
        }

    fun setExplicitlyDisabled(disabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_DISABLED, disabled)
            .putBoolean(KEY_SETUP_DONE, true)
            .apply()
    }

    fun configureAutoBackup(treeUri: Uri?, password: String? = null) {
        if (treeUri != null) {
            kotlin.runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        val isPass = !password.isNullOrBlank()
        prefs.edit()
            .putString(KEY_TREE_URI, treeUri?.toString())
            .putBoolean(KEY_ENABLED, treeUri != null)
            .putBoolean(KEY_SETUP_DONE, true)
            .putBoolean(KEY_DISABLED, treeUri == null)
            .putBoolean(KEY_ENCRYPTED, isPass)
            .putString(KEY_STORED_PASS, if (isPass) password else null)
            .apply()

        if (treeUri != null) {
            triggerImmediateBackup()
        }
    }

    fun triggerImmediateBackup() {
        scope.launch {
            performAutoBackup()
        }
    }

    suspend fun performAutoBackup(): Boolean = mutex.withLock {
        if (!restoreEvaluated) {
            Log.w(TAG, "Guard active: Skipping auto-backup write before restore evaluation finishes.")
            return false
        }
        if (!autoBackupEnabled) return false

        return withContext(TelosDispatchers.Disk) {
            try {
                val password = prefs.getString(KEY_STORED_PASS, null)
                val cacheDir = context.cacheDir
                val tmpFile = File(cacheDir, TMP_SNAPSHOT)
                if (tmpFile.exists()) tmpFile.delete()

                val tmpUri = Uri.fromFile(tmpFile)
                backupManager.backup(tmpUri, password = password)

                if (!tmpFile.exists() || tmpFile.length() <= 0L) {
                    Log.e(TAG, "Tmp snapshot generation failed or empty")
                    return@withContext false
                }

                // 1. Local mirror update in noBackupFilesDir
                val mirrorDir = File(context.noBackupFilesDir, "auto_snapshots")
                if (!mirrorDir.exists()) mirrorDir.mkdirs()

                val primaryLocal = File(mirrorDir, PRIMARY_SNAPSHOT)
                val prevLocal = File(mirrorDir, PREV_SNAPSHOT)

                if (primaryLocal.exists()) {
                    primaryLocal.copyTo(prevLocal, overwrite = true)
                }
                tmpFile.copyTo(primaryLocal, overwrite = true)

                // 2. Public SAF Storage folder update
                val safTree = treeUri
                if (safTree != null) {
                    kotlin.runCatching {
                        val folder = SnapshotDocumentFolder(context, safTree)
                        folder.publish(primaryLocal, PRIMARY_SNAPSHOT)
                    }.onFailure { e ->
                        Log.e(TAG, "Failed to publish snapshot to SAF folder", e)
                    }
                }

                tmpFile.delete()
                prefs.edit().putLong(KEY_LAST_TIME, System.currentTimeMillis()).apply()
                Log.i(TAG, "Auto-snapshot successfully created and synced.")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to perform auto-backup", e)
                false
            }
        }
    }

    /**
     * Smart One-Time Auto-Restore on fresh install / unconfigured state.
     */
    suspend fun evaluateAndAutoRestore(
        isFreshInstall: Boolean,
        onPasswordRequired: suspend () -> String?
    ): Boolean = mutex.withLock {
        if (restoreEvaluated) return false

        return withContext(TelosDispatchers.Disk) {
            if (!isFreshInstall) {
                // Not a fresh install - user already has configured state
                prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                return@withContext false
            }

            // Fresh install: look for existing snapshots in local mirror or default public folder
            val mirrorDir = File(context.noBackupFilesDir, "auto_snapshots")
            val pLocal = File(mirrorDir, PRIMARY_SNAPSHOT)
            val prevLocalFile = File(mirrorDir, PREV_SNAPSHOT)

            var targetFile: File? = if (pLocal.exists() && pLocal.length() > 0) pLocal else null
            if (targetFile == null) {
                targetFile = if (prevLocalFile.exists() && prevLocalFile.length() > 0) prevLocalFile else null
            }

            // Also check default public folder if accessible
            if (targetFile == null) {
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "TelosLauncher")
                val pubPrimary = File(publicDir, PRIMARY_SNAPSHOT)
                val pubPrev = File(publicDir, PREV_SNAPSHOT)
                targetFile = if (pubPrimary.exists() && pubPrimary.length() > 0) pubPrimary else if (pubPrev.exists() && pubPrev.length() > 0) pubPrev else null
            }

            if (targetFile == null || !targetFile.exists()) {
                Log.i(TAG, "No auto-snapshot found for auto-restore.")
                prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                return@withContext false
            }

            // Check if encrypted
            val isEncrypted = isSnapshotEncrypted(targetFile)
            var password: String? = null
            if (isEncrypted) {
                password = onPasswordRequired()
                if (password.isNullOrBlank()) {
                    Log.w(TAG, "Auto-restore cancelled by user during password entry.")
                    prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                    return@withContext false
                }
            }

            try {
                val restoredFailures = backupManager.restore(Uri.fromFile(targetFile), password = password)
                if (restoredFailures == 0) {
                    Log.i(TAG, "Auto-snapshot successfully restored!")
                    prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                    return@withContext true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Auto-restore failed", e)
            }

            prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
            false
        }
    }

    private fun isSnapshotEncrypted(file: File): Boolean {
        return kotlin.runCatching {
            val stream = FileInputStream(file)
            try {
                val magic = ByteArray(4)
                if (stream.read(magic) == 4) {
                    java.lang.String(magic, Charsets.UTF_8).toString() == "TLBQ"
                } else false
            } finally {
                stream.close()
            }
        }.getOrDefault(false)
    }
}
